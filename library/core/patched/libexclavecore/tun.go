/*
Copyright (C) 2021 by nekohasekai <contact-sagernet@sekai.icu>

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

package libexclavecore

import (
        "container/list"
        "context"
        "io"
        "net"
        "net/netip"
        "os"
        "path/filepath"
        "strconv"
        "sync"
        "sync/atomic"
        "syscall"
        "time"

        "github.com/exclavenetwork/exclave-core/v5/app/proxyman/inbound"
        "github.com/exclavenetwork/exclave-core/v5/common/buf"
        v2log "github.com/exclavenetwork/exclave-core/v5/common/log"
        v2rayNet "github.com/exclavenetwork/exclave-core/v5/common/net"
        "github.com/exclavenetwork/exclave-core/v5/common/session"
        "github.com/exclavenetwork/exclave-core/v5/common/task"
        "github.com/exclavenetwork/exclave-core/v5/transport/internet"
        "github.com/exclavenetwork/libexclavecore/errors"
        "github.com/exclavenetwork/libexclavecore/gvisor"
        "github.com/exclavenetwork/libexclavecore/nat"
        "github.com/exclavenetwork/libexclavecore/tun"
)

const (
        tunImplementationGVisor = iota
        tunImplementationSystem
)

// NextClave mem (fix25): counter behind the rate-limited "dispatch queue full"
// log line, see NewPacket.
var udpQueueDrops uint64

// NextClave mem (fix26): 1024 UDP flows x (8 x 16 KiB dispatcher cache
// + 8 x ~1.5 KiB TUN queue + 1.5 KiB read buffer) is ~150-300 MiB of LIVE
// memory when the table is full. A phone VPN with background QUIC/HTTP3
// from many apps fills 1024 slots and stays there for hours (no TTL
// sweeper; only inactivity 300 s per flow). 192 flows x 4-deep queues is
// still 4x a typical phone's concurrent UDP and caps the working set
// at ~15 MiB.
const (
        udpQueueLen     = 4
        maxUDPTableSize = 192
        maxTunMTU       = 1500
        udpIdleTimeout  = 90 * time.Second
        udpSweepEvery   = 15 * time.Second
)

// NextClave mem (fix29): mobile VPN idle TCP reaper. Upstream leaves every
// TCP connection to live until the app sends FIN. Dead/idle app sockets
// then pin gVisor endpoints, anytls sessions and HTTP/2 splithttp
// connections for days (heap profile: 193 anytls Process + 238 http2
// persistConn, 1.2k goroutines, 245 MiB live heap). 5 minutes without I/O
// is the phone-appropriate idle; active downloads keep resetting the
// timer on every Read/Write.
const (
        tcpIdleTimeout = 5 * time.Minute
        tcpSweepEvery  = 60 * time.Second
)

// NextClave mem (fix29)
type tcpFlow struct {
        lastActive int64 // atomic unix nano
        closer     io.Closer
        cancel     context.CancelFunc
}

// activityConn обновляет lastActive на каждом Read/Write, чтобы свипер
// не убил активное соединение.
type activityConn struct {
        net.Conn
        last *int64
}

func (c *activityConn) Read(p []byte) (int, error) {
        atomic.StoreInt64(c.last, time.Now().UnixNano())
        return c.Conn.Read(p)
}

func (c *activityConn) Write(p []byte) (int, error) {
        atomic.StoreInt64(c.last, time.Now().UnixNano())
        return c.Conn.Write(p)
}

func minInt(a, b int32) int32 {
        if a < b {
                return a
        }
        return b
}

var _ tun.Handler = (*Tun2ray)(nil)

type Tun2ray struct {
        dev                 tun.Tun
        mtu                 int32
        addr4               netip.Addr
        addr6               netip.Addr
        dns4                netip.Addr
        dns6                netip.Addr
        v2ray               *V2RayInstance
        fakedns             bool
        sniffing            bool
        overrideDestination bool

        dumpUID      bool
        trafficStats bool
        uidDumper    inbound.UidDumper
        selfUID      int32

        pcap bool

        udpTableMu sync.Mutex
        udpTable   map[string]*writeQueue
        // NextClave mem (fix26): TTL sweeper control.
        udpSweepStop     chan struct{}
        udpSweepStopOnce sync.Once

        // NextClave mem (fix27): plain mutex instead of the upstream condition-var
        // dance (lost wakeup = goroutine parked forever, pinning the TUN
        // endpoint). Creating appStats is not a hot path.
        appStatsMu sync.Mutex
        appStats   sync.Map

        connectionsLock sync.Mutex
        connections     list.List

        protectServer io.Closer

        blockedUIDs map[int32]struct{}

        // NextClave mem (fix29): live TCP flows for the idle reaper.
        tcpTableMu       sync.Mutex
        tcpTable         map[string]*tcpFlow
        tcpSweepStop     chan struct{}
        tcpSweepStopOnce sync.Once
}

type TunConfig struct {
        FileDescriptor      int32
        Protect             bool
        Protector           Protector
        MTU                 int32
        V2Ray               *V2RayInstance
        Addr4               string
        Addr6               string
        Dns4                string
        Dns6                string
        EnableIPv6          bool
        Implementation      int32
        FakeDNS             bool
        Sniffing            bool
        OverrideDestination bool
        Debug               bool
        DumpUID             bool
        TrafficStats        bool
        PCap                bool
        ProtectPath         string
        DiscardICMP         bool

        DiscardIPv6BasedOnNetwork bool

        BlockedUIDs *BlockedUIDList
}

type BlockedUIDList struct {
        blockUIDs map[int32]struct{}
}

func NewBlockedUIDList() *BlockedUIDList {
        return &BlockedUIDList{
                blockUIDs: map[int32]struct{}{},
        }
}

func (l *BlockedUIDList) Add(uid int32) {
        l.blockUIDs[uid] = struct{}{}
}

func NewTun2ray(config *TunConfig) (*Tun2ray, error) {
        if config.V2Ray.resolver == nil {
                panic("localResolver not set")
        }

        // NextClave mem (fix23): clamp the MTU - an oversized MTU makes every
        // per-flow read buffer (buf.NewWithSize(t.mtu)) needlessly large.
        t := &Tun2ray{
                mtu:                 minInt(config.MTU, maxTunMTU),
                addr4:               netip.MustParseAddr(config.Addr4),
                addr6:               netip.MustParseAddr(config.Addr6),
                dns4:                netip.MustParseAddr(config.Dns4),
                v2ray:               config.V2Ray,
                sniffing:            config.Sniffing,
                overrideDestination: config.OverrideDestination,
                fakedns:             config.FakeDNS,
                dumpUID:             config.DumpUID,
                trafficStats:        config.TrafficStats,
                udpTable:            make(map[string]*writeQueue),
                udpSweepStop: make(chan struct{}),
                tcpTable:     make(map[string]*tcpFlow),
                tcpSweepStop: make(chan struct{}),
        }
        if len(config.Dns6) > 0 {
                t.dns6 = netip.MustParseAddr(config.Dns6)
        }

        discardIPv6Func := (func() bool)(nil)
        if config.DiscardIPv6BasedOnNetwork {
                discardIPv6Func = func() bool {
                        return discardIPv6
                }
        }

        var err error
        switch config.Implementation {
        case tunImplementationGVisor:
                var pcapFile *os.File
                if config.PCap {
                        timestamp := time.Now().Unix()
                        path := externalAssetsPath + "pcap/" + strconv.FormatInt(timestamp, 10) + ".pcap"
                        err = os.MkdirAll(filepath.Dir(path), 0o755)
                        if err != nil {
                                return nil, err
                        }
                        pcapFile, err = os.Create(path)
                        if err != nil {
                                return nil, err
                        }
                }
                // NextClave mem (fix23): use the clamped MTU for the endpoint too, so
                // tun-side read buffers match the device MTU.
                t.dev, err = gvisor.New(config.FileDescriptor, t.mtu, t, pcapFile, config.EnableIPv6, config.DiscardICMP, discardIPv6Func)
        case tunImplementationSystem:
                // NextClave mem (fix23): same clamped MTU as the gvisor implementation.
                t.dev, err = nat.New(config.FileDescriptor, t.mtu, t, t.addr4, t.addr6, config.EnableIPv6, config.DiscardICMP, discardIPv6Func)
        }
        if err != nil {
                return nil, err
        }

        if config.DumpUID || config.TrafficStats || config.BlockedUIDs != nil {
                t.uidDumper, err = inbound.GetUidDumper()
                if err != nil {
                        t.Close()
                        return nil, err
                }
                t.selfUID = int32(os.Getuid())
        }

        if config.BlockedUIDs != nil {
                t.blockedUIDs = config.BlockedUIDs.blockUIDs
        }

        if !config.Protect {
                config.Protector = &noopProtector{}
        }

        if len(config.ProtectPath) > 0 {
                t.protectServer = protectServer(config.ProtectPath, config.Protector)
        }

        internet.UseAlternativeSystemDialer(&protectedDialer{
                protector: config.Protector,
                resolver:  config.V2Ray.resolver,
        })

        // NextClave mem (fix26): start the UDP flow TTL sweeper.
        go t.udpSweeper()
        // NextClave mem (fix29): start the TCP idle reaper.
        go t.tcpSweeper()
        return t, nil
}

// NextClave mem (fix29): close TCP flows with no I/O for tcpIdleTimeout.
// Closing the TUN-side conn wakes buf.Copy in NewConnection, which then
// closes proxyConn and tears down the anytls / splithttp / h2 chain.
func (t *Tun2ray) tcpSweeper() {
        ticker := time.NewTicker(tcpSweepEvery)
        defer ticker.Stop()
        for {
                select {
                case <-t.tcpSweepStop:
                        return
                case <-ticker.C:
                }
                now := time.Now().UnixNano()
                var expired []*tcpFlow
                t.tcpTableMu.Lock()
                for key, flow := range t.tcpTable {
                        last := atomic.LoadInt64(&flow.lastActive)
                        if now-last < int64(tcpIdleTimeout) {
                                continue
                        }
                        delete(t.tcpTable, key)
                        expired = append(expired, flow)
                }
                t.tcpTableMu.Unlock()
                for _, flow := range expired {
                        if flow.closer != nil {
                                _ = flow.closer.Close()
                        }
                        if flow.cancel != nil {
                                flow.cancel()
                        }
                }
                if len(expired) > 0 {
                        newError("nc mem (fix29): reaped idle TCP connections: ", len(expired)).AtInfo().WriteToLog()
                }
        }
}

func (t *Tun2ray) Close() error {
        internet.UseAlternativeSystemDialer(nil)
        _ = t.dev.Close()
        // NextClave mem (fix23): drop the whole UDP flow table under the mutex so
        // the queued buffers are released when the tunnel goes down. The closed
        // channels are intentionally NOT closed here: NewPacket may still be
        // pushing into them, and closing them would panic (send on closed chan).
        t.udpTableMu.Lock()
        stale := t.udpTable
        t.udpTable = make(map[string]*writeQueue)
        t.udpTableMu.Unlock()
        for _, queue := range stale {
                queue.drain()
                if queue.closer != nil {
                        _ = queue.closer.Close()
                }
        }
        // NextClave mem (fix26): stop the UDP flow TTL sweeper.
        t.udpSweepStopOnce.Do(func() { close(t.udpSweepStop) })
        // NextClave mem (fix29): stop the TCP reaper and drop remaining flows.
        t.tcpSweepStopOnce.Do(func() { close(t.tcpSweepStop) })
        t.tcpTableMu.Lock()
        staleTcp := t.tcpTable
        t.tcpTable = make(map[string]*tcpFlow)
        t.tcpTableMu.Unlock()
        for _, flow := range staleTcp {
                if flow.closer != nil {
                        _ = flow.closer.Close()
                }
                if flow.cancel != nil {
                        flow.cancel()
                }
        }
        t.connectionsLock.Lock()
        for item := t.connections.Front(); item != nil; item = item.Next() {
                cancel := item.Value.(context.CancelFunc)
                cancel()
        }
        t.connectionsLock.Unlock()
        if t.protectServer != nil {
                _ = t.protectServer.Close()
        }
        return nil
}

func (t *Tun2ray) NewConnection(source v2rayNet.Destination, destination v2rayNet.Destination, conn net.Conn) {
        ib := &session.Inbound{
                Source:      source,
                Tag:         "tun",
                NetworkType: inbound.GetNetworkType(),
                SSID:        inbound.GetSSID(),
        }

        isDns := false
        if addr, err := netip.ParseAddr(destination.Address.String()); err == nil {
                isDns = addr == t.dns4 || (t.dns6.IsValid() && addr == t.dns6)
        }

        if isDns {
                if destination.Port != 53 {
                        conn.Close()
                        return
                }
                ib.Tag = "dns-in"
        }

        ctx := toContext(context.Background(), t.v2ray.core)
        ctx = session.ContextWithInbound(ctx, ib)
        ctx = session.ContextWithID(ctx, session.NewID())

        var uid int32
        if t.dumpUID || t.trafficStats || t.blockedUIDs != nil {
                u, err := t.uidDumper.DumpUid(syscall.IPPROTO_TCP, source.Address.IP().String(), int32(source.Port), destination.Address.IP().String(), int32(destination.Port))
                if err != nil {
                        u = -1
                }
                ib.UID = &u
                uid = u
                packageName, _ := t.uidDumper.GetPackageName(u)
                if t.blockedUIDs != nil {
                        if _, ok := t.blockedUIDs[u]; ok {
                                conn.Close()
                                if len(packageName) == 0 {
                                        newError("blocked TCP from ", source.NetAddr(), " to ", destination.NetAddr(), " by ", u).AtInfo().WriteToLog()
                                } else {
                                        newError("blocked TCP from ", source.NetAddr(), " to ", destination.NetAddr(), " by ", packageName, " (", u, ")").AtInfo().WriteToLog()
                                }
                                return
                        }
                }
                if u != t.selfUID {
                        if len(packageName) == 0 {
                                newError("[TCP (", u, ")] ", source.NetAddr(), " ==> ", destination.NetAddr()).AtInfo().WriteToLog(errors.ExportIDToError(ctx))
                        } else {
                                newError("[TCP (", u, "/", packageName, ")] ", source.NetAddr(), " ==> ", destination.NetAddr()).AtInfo().WriteToLog(errors.ExportIDToError(ctx))
                        }
                }
        }

        if !isDns && (t.sniffing || t.fakedns) {
                req := session.SniffingRequest{
                        Enabled:      true,
                        MetadataOnly: t.fakedns && !t.sniffing,
                        RouteOnly:    !t.overrideDestination,
                }
                if t.fakedns {
                        req.OverrideDestinationForProtocol = append(req.OverrideDestinationForProtocol, "fakedns")
                }
                if t.sniffing {
                        req.OverrideDestinationForProtocol = append(req.OverrideDestinationForProtocol, "http", "tls")
                }
                ctx = session.ContextWithContent(ctx, &session.Content{
                        SniffingRequest: req,
                })
        }

        if t.trafficStats && uid != t.selfUID {
                var stats *appStats
                if iStats, exists := t.appStats.Load(uid); exists {
                        stats = iStats.(*appStats)
                } else {
                        // NextClave mem (fix27): upstream used a condition variable: an
                        // unpredicated Wait and a broadcast without holding the lock.
                        // A lost wakeup parked the connection goroutine forever and
                        // leaked the netstack endpoint (64-256 KiB live each).
                        t.appStatsMu.Lock()
                        if iStats, exists := t.appStats.Load(uid); exists {
                                stats = iStats.(*appStats)
                        } else {
                                stats = &appStats{}
                                t.appStats.Store(uid, stats)
                        }
                        t.appStatsMu.Unlock()
                }
                stats.tcpConn.Add(1)
                stats.tcpConnTotal.Add(1)
                stats.deactivateAt.Store(0)
                defer func() {
                        if stats.tcpConn.Add(-1)+stats.udpConn.Load() == 0 {
                                stats.deactivateAt.Store(time.Now().Unix())
                        }
                }()
                conn = &statsConn{conn, &stats.uplink, &stats.downlink}
        }

        var cancel context.CancelFunc
        ctx, cancel = context.WithCancel(ctx)
        t.connectionsLock.Lock()
        elem := t.connections.PushBack(cancel)
        t.connectionsLock.Unlock()
        // NextClave mem (fix27): failed dials leaked the list element and
        // the cancelCtx tree. Remove on every exit path.
        defer func() {
                t.connectionsLock.Lock()
                t.connections.Remove(elem)
                t.connectionsLock.Unlock()
                cancel()
        }()

        // NextClave mem (fix29): register the flow for the idle reaper and
        // count I/O so active connections are never reaped.
        flowKey := source.String() + ">" + destination.String()
        flow := &tcpFlow{cancel: cancel, closer: conn}
        atomic.StoreInt64(&flow.lastActive, time.Now().UnixNano())
        t.tcpTableMu.Lock()
        if t.tcpTable != nil {
                t.tcpTable[flowKey] = flow
        }
        t.tcpTableMu.Unlock()
        defer func() {
                t.tcpTableMu.Lock()
                delete(t.tcpTable, flowKey)
                t.tcpTableMu.Unlock()
        }()
        conn = &activityConn{Conn: conn, last: &flow.lastActive}

        ctx = v2log.ContextWithAccessMessage(ctx, &v2log.AccessMessage{
                From:   source,
                To:     destination,
                Status: v2log.AccessAccepted,
        })

        proxyConn, err := t.v2ray.dial(ctx, destination)
        if err != nil {
                newError(err).AtError().WriteToLog(errors.ExportIDToError(ctx))
                conn.Close()
                return
        }
        _ = task.Run(ctx, func() error {
                _ = buf.Copy(buf.NewReader(conn), buf.NewWriter(proxyConn))
                return io.EOF
        }, func() error {
                _ = buf.Copy(buf.NewReader(proxyConn), buf.NewWriter(conn))
                return io.EOF
        })

        conn.Close()
        proxyConn.Close()
}

type packet struct {
        data        *buf.Buffer
        destination v2rayNet.Destination
}

type writeQueue struct {
        packets chan *packet
        closed  chan struct{}
        // NextClave mem (fix26): unix-nano of the last enqueue, read by
        // the TTL sweeper; and a once so both newPacket and the sweeper can
        // signal the flow dead without a double close panic.
        lastActive int64 // atomic
        closeOnce  sync.Once
        // NextClave mem (fix27): set after dialUDP; sweeper closes it so a
        // writer stuck in WriteTo (no write deadline) can exit.
        closer io.Closer
}

// NextClave mem (fix26): idempotent close of the flow's done channel.
func (q *writeQueue) close() {
        q.closeOnce.Do(func() { close(q.closed) })
}

// NextClave mem (fix23): drop everything still queued for a flow and hand the
// buffers back to the pool. Non-blocking: it can never stall a mutex holder.
func (q *writeQueue) drain() {
        for {
                select {
                case packet := <-q.packets:
                        if packet != nil && packet.data != nil {
                                packet.data.Release()
                        }
                default:
                        return
                }
        }
}

// NextClave mem (fix26): periodically drop UDP flows idle for longer than
// udpIdleTimeout. Lock ordering: udpTableMu is held only to collect and
// delete the keys; the channel close and the drain happen after it is
// released, so a pass can never stall NewPacket.
func (t *Tun2ray) udpSweeper() {
        ticker := time.NewTicker(udpSweepEvery)
        defer ticker.Stop()
        for {
                select {
                case <-t.udpSweepStop:
                        return
                case <-ticker.C:
                }
                now := time.Now().UnixNano()
                var expired []*writeQueue
                t.udpTableMu.Lock()
                for key, queue := range t.udpTable {
                        last := atomic.LoadInt64(&queue.lastActive)
                        // NextClave mem (fix27): last==0 больше не «вечный зомби» —
                        // lastActive ставится при создании. last==0 после фикса не бывает,
                        // а старые нули (не должно быть) истекают как idle.
                        if now-last < int64(udpIdleTimeout) {
                                continue
                        }
                        delete(t.udpTable, key)
                        expired = append(expired, queue)
                }
                t.udpTableMu.Unlock()
                for _, queue := range expired {
                        queue.close()
                        queue.drain()
                        if queue.closer != nil {
                                _ = queue.closer.Close()
                        }
                }
        }
}

func (t *Tun2ray) NewPacket(source v2rayNet.Destination, destination v2rayNet.Destination, data *buf.Buffer, writeBack func([]byte, *net.UDPAddr) (int, error)) {
        natKey := source.NetAddr()

        t.udpTableMu.Lock()
        queue, loaded := t.udpTable[natKey]
        if !loaded {
                // NextClave mem (fix23): cap the flow table - every entry owns a
                // goroutine, a socket and a packet queue, so an unbounded table is an
                // unbounded amount of pinned memory. New flows are simply dropped.
                if len(t.udpTable) >= maxUDPTableSize {
                        t.udpTableMu.Unlock()
                        data.Release()
                        return
                }
                queue = &writeQueue{
                        packets: make(chan *packet, udpQueueLen),
                        closed:  make(chan struct{}),
                }
                atomic.StoreInt64(&queue.lastActive, time.Now().UnixNano())
                t.udpTable[natKey] = queue
                go t.newPacket(queue, source, destination, writeBack)
        }
        t.udpTableMu.Unlock()

        if loaded && t.blockedUIDs != nil {
                uid, err := t.uidDumper.DumpUid(syscall.IPPROTO_UDP, source.Address.IP().String(), int32(source.Port), destination.Address.IP().String(), int32(destination.Port))
                if err != nil {
                        uid = -1
                }
                if _, ok := t.blockedUIDs[uid]; ok {
                        data.Release()
                        packageName, _ := t.uidDumper.GetPackageName(uid)
                        if len(packageName) == 0 {
                                newError("blocked UDP from ", source.NetAddr(), " to ", destination.NetAddr(), " by ", uid).AtInfo().WriteToLog()
                        } else {
                                newError("blocked UDP from ", source.NetAddr(), " to ", destination.NetAddr(), " by ", packageName, " (", uid, ")").AtInfo().WriteToLog()
                        }
                        return
                }
        }

        // NextClave mem (fix25): the send below must never block. fdbased has a
        // single dispatch goroutine feeding NewPacket, and a flow queue is only
        // udpQueueLen (8) deep - one stalled flow (dead socket, slow tunnel, torrent
        // burst) used to freeze the whole TUN, TCP included. UDP is lossy by
        // contract: drop the datagram and hand the buffer back to the pool.
        select {
        case <-queue.closed:
                data.Release()
        case queue.packets <- &packet{
                data:        data,
                destination: destination,
        }:
                // NextClave mem (fix26): flow activity for the TTL sweeper.
                atomic.StoreInt64(&queue.lastActive, time.Now().UnixNano())
        default:
                data.Release()
                // Visibility without logcat spam: the first drop of a flow's burst and
                // then one line per 512 drops.
                if dropped := atomic.AddUint64(&udpQueueDrops, 1); dropped == 1 || dropped%512 == 0 {
                        newError("[UDP] dispatch queue full for ", source.NetAddr(), " ==> ", destination.NetAddr(), " (", dropped, " dropped so far)").AtInfo().WriteToLog()
                }
                return
        }
}

func (t *Tun2ray) newPacket(queue *writeQueue, source v2rayNet.Destination, destination v2rayNet.Destination, writeBack func([]byte, *net.UDPAddr) (int, error)) {
        natKey := source.NetAddr()

        ib := &session.Inbound{
                Source:      source,
                Tag:         "tun",
                NetworkType: inbound.GetNetworkType(),
                SSID:        inbound.GetSSID(),
        }

        isDns := false
        if addr, err := netip.ParseAddr(destination.Address.String()); err == nil {
                isDns = addr == t.dns4 || (t.dns6.IsValid() && addr == t.dns6)
        }

        if isDns {
                if destination.Port != 53 {
                        t.udpTableMu.Lock()
                        delete(t.udpTable, natKey)
                        t.udpTableMu.Unlock()
                        queue.close()
                        return
                }
                ib.Tag = "dns-in"
        }

        ctx := toContext(context.Background(), t.v2ray.core)
        ctx = session.ContextWithInbound(ctx, ib)
        ctx = session.ContextWithID(ctx, session.NewID())

        var uid int32
        if t.dumpUID || t.trafficStats || t.blockedUIDs != nil {
                u, err := t.uidDumper.DumpUid(syscall.IPPROTO_UDP, source.Address.IP().String(), int32(source.Port), destination.Address.IP().String(), int32(destination.Port))
                if err != nil {
                        u = -1
                }
                ib.UID = &u
                uid = u
                packageName, _ := t.uidDumper.GetPackageName(u)
                if t.blockedUIDs != nil {
                        if _, ok := t.blockedUIDs[u]; ok {
                                t.udpTableMu.Lock()
                                delete(t.udpTable, natKey)
                                t.udpTableMu.Unlock()
                                queue.close()
                                if len(packageName) == 0 {
                                        newError("blocked UDP from ", source.NetAddr(), " to ", destination.NetAddr(), " by ", u).AtInfo().WriteToLog()
                                } else {
                                        newError("blocked UDP from ", source.NetAddr(), " to ", destination.NetAddr(), " by ", packageName, " (", u, ")").AtInfo().WriteToLog()
                                }
                                return
                        }
                }
                if u != t.selfUID {
                        if len(packageName) == 0 {
                                newError("[UDP (", u, ")] ", source.NetAddr(), " ==> ", destination.NetAddr()).AtInfo().WriteToLog(errors.ExportIDToError(ctx))
                        } else {
                                newError("[UDP (", u, "/", packageName, ")] ", source.NetAddr(), " ==> ", destination.NetAddr()).AtInfo().WriteToLog(errors.ExportIDToError(ctx))
                        }
                }
        }

        if !isDns && (t.sniffing || t.fakedns) {
                req := session.SniffingRequest{
                        Enabled:      true,
                        MetadataOnly: t.fakedns && !t.sniffing,
                        RouteOnly:    !t.overrideDestination,
                }
                if t.fakedns {
                        req.OverrideDestinationForProtocol = append(req.OverrideDestinationForProtocol, "fakedns")
                }
                if t.sniffing {
                        req.OverrideDestinationForProtocol = append(req.OverrideDestinationForProtocol, "quic")
                }
                ctx = session.ContextWithContent(ctx, &session.Content{
                        SniffingRequest: req,
                })
        }

        ctx = v2log.ContextWithAccessMessage(ctx, &v2log.AccessMessage{
                From:   source,
                To:     destination,
                Status: v2log.AccessAccepted,
        })

        var cancel context.CancelFunc
        ctx, cancel = context.WithCancel(ctx)
        t.connectionsLock.Lock()
        elem := t.connections.PushBack(cancel)
        t.connectionsLock.Unlock()
        // NextClave mem (fix27): failed dials leaked the list element and
        // the cancelCtx tree. Remove on every exit path.
        defer func() {
                t.connectionsLock.Lock()
                t.connections.Remove(elem)
                t.connectionsLock.Unlock()
                cancel()
        }()

        // NextClave mem (fix26): 90 s idle (was 300 s) - matches udpIdleTimeout
        // and the sweeper, so a dead flow is reclaimed both by its own timer and
        // by the table sweep.
        conn, err := t.v2ray.dialUDP(ctx, destination, udpIdleTimeout)
        if err != nil {
                newError(err).AtError().WriteToLog(errors.ExportIDToError(ctx))
                t.udpTableMu.Lock()
                delete(t.udpTable, natKey)
                t.udpTableMu.Unlock()
                queue.close()
                return
        }
        // NextClave mem (fix27): let the sweeper interrupt a writer stuck
        // in WriteTo (SetWriteDeadline is a no-op).
        queue.closer = conn

        if t.trafficStats && uid != t.selfUID {
                var stats *appStats
                if iStats, exists := t.appStats.Load(uid); exists {
                        stats = iStats.(*appStats)
                } else {
                        // NextClave mem (fix27): upstream used a condition variable: an
                        // unpredicated Wait and a broadcast without holding the lock.
                        // A lost wakeup parked the connection goroutine forever and
                        // leaked the netstack endpoint (64-256 KiB live each).
                        t.appStatsMu.Lock()
                        if iStats, exists := t.appStats.Load(uid); exists {
                                stats = iStats.(*appStats)
                        } else {
                                stats = &appStats{}
                                t.appStats.Store(uid, stats)
                        }
                        t.appStatsMu.Unlock()
                }
                stats.udpConn.Add(1)
                stats.udpConnTotal.Add(1)
                stats.deactivateAt.Store(0)
                defer func() {
                        if stats.udpConn.Add(-1)+stats.tcpConn.Load() == 0 {
                                stats.deactivateAt.Store(time.Now().Unix())
                        }
                }()
                conn = &statsPacketConn{conn, &stats.uplink, &stats.downlink}
        }

        go func() {
                for {
                        select {
                        case <-queue.closed:
                                // NextClave mem (fix26): non-blocking drain; the range form
                                // leaked this goroutine whenever the sweeper retired a flow
                                // whose packets channel nobody closes.
                                queue.drain()
                                return
                        case packet := <-queue.packets:
                                _, err := conn.WriteTo(packet.data.Bytes(), &net.UDPAddr{
                                        IP:   packet.destination.Address.IP(),
                                        Port: int(packet.destination.Port),
                                })
                                packet.data.Release()
                                if err != nil {
                                        // NextClave mem (fix23): the flow is dead - drain the queue so
                                        // the pending buffers are released instead of piling up.
                                        queue.drain()
                                        return
                                }
                        }
                }
        }()

        buffer := buf.NewWithSize(t.mtu)
        for {
                buffer.Clear()
                buffer.Resize(0, t.mtu)
                n, addr, err := conn.ReadFrom(buffer.Bytes())
                if err != nil {
                        break
                }
                buffer.Resize(0, int32(n))
                if addr, ok := addr.(*net.UDPAddr); ok {
                        _, err = writeBack(buffer.Bytes(), addr)
                } else {
                        _, err = writeBack(buffer.Bytes(), nil)
                }
                if err != nil {
                        break
                }
        }
        buffer.Release()

        t.udpTableMu.Lock()
        delete(t.udpTable, natKey)
        t.udpTableMu.Unlock()
        queue.close()

        conn.Close()
}
