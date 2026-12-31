/******************************************************************************
 *                                                                            *
 * Copyright (C) 2021 by nekohasekai <contact-sagernet@sekai.icu>             *
 *                                                                            *
 * This program is free software: you can redistribute it and/or modify       *
 * it under the terms of the GNU General Public License as published by       *
 * the Free Software Foundation, either version 3 of the License, or          *
 *  (at your option) any later version.                                       *
 *                                                                            *
 * This program is distributed in the hope that it will be useful,            *
 * but WITHOUT ANY WARRANTY; without even the implied warranty of             *
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the              *
 * GNU General Public License for more details.                               *
 *                                                                            *
 * You should have received a copy of the GNU General Public License          *
 * along with this program. If not, see <http://www.gnu.org/licenses/>.       *
 *                                                                            *
 ******************************************************************************/

package io.nekohasekai.sagernet.fmt

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import com.github.shadowsocks.plugin.PluginConfiguration
import com.github.shadowsocks.plugin.PluginManager
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.LogLevel
import io.nekohasekai.sagernet.RouteMode
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.ACCESS_LOG_FILE
import io.nekohasekai.sagernet.ERROR_LOG_FILE
import io.nekohasekai.sagernet.TLS_FRAGMENTATION_METHOD
import io.nekohasekai.sagernet.TunImplementation
import io.nekohasekai.sagernet.bg.VpnService
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.fmt.V2rayBuildResult.IndexEntity
import io.nekohasekai.sagernet.fmt.anytls.AnyTLSBean
import io.nekohasekai.sagernet.fmt.clashr.ClashRules
import io.nekohasekai.sagernet.fmt.gson.gson
import io.nekohasekai.sagernet.fmt.http.HttpBean
import io.nekohasekai.sagernet.fmt.http3.Http3Bean
import io.nekohasekai.sagernet.fmt.hysteria2.Hysteria2Bean
import io.nekohasekai.sagernet.fmt.internal.BalancerBean
import io.nekohasekai.sagernet.fmt.internal.ConfigBean
import io.nekohasekai.sagernet.fmt.juicity.JuicityBean
import io.nekohasekai.sagernet.fmt.masque.MASQUEBean
import io.nekohasekai.sagernet.fmt.mieru.MieruBean
import io.nekohasekai.sagernet.fmt.shadowquic.ShadowQUICBean
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.fmt.shadowsocksr.ShadowsocksRBean
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import io.nekohasekai.sagernet.fmt.ssh.SSHBean
import io.nekohasekai.sagernet.fmt.trojan.TrojanBean
import io.nekohasekai.sagernet.fmt.trusttunnel.TrustTunnelBean
import io.nekohasekai.sagernet.fmt.snell.SnellBean
import io.nekohasekai.sagernet.fmt.tuic5.Tuic5Bean
import io.nekohasekai.sagernet.fmt.v2ray.StandardV2RayBean
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.BrowserDialerObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.BrowserForwarderObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.DNSOutboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.DnsObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.DokodemoDoorInboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.FakeDnsObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.FreedomOutboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.GrpcObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.HTTPInboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.HTTPOutboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.HTTPUpgradeObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.HttpObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.Hysteria2Object
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.Hysteria2OutboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.InboundObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.KcpObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.LazyInboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.LazyOutboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.LogObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.MeekObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.MekyaObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.MultiObservatoryObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.ObservatoryObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.OutboundObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.PolicyObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.QuicObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.RealityObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.RoutingObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.RoutingObject.BalancerObject.StrategyObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.SSHOutboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.ShadowsocksOutboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.SocksInboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.SocksOutboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.SplitHTTPObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.StreamSettingsObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.TLSObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.TcpObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.TrojanOutboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.VLESSOutboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.VMessOutboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.WebSocketObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.WireGuardOutboundConfigurationObject
import io.nekohasekai.sagernet.fmt.v2ray.V2RayConfig.XDriveObject
import io.nekohasekai.sagernet.fmt.v2ray.VLESSBean
import io.nekohasekai.sagernet.fmt.v2ray.VMessBean
import io.nekohasekai.sagernet.fmt.v2ray.getXrayRange
import io.nekohasekai.sagernet.fmt.wireguard.WireGuardBean
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.getArray
import io.nekohasekai.sagernet.ktx.getBoolean
import io.nekohasekai.sagernet.ktx.getLong
import io.nekohasekai.sagernet.ktx.getObject
import io.nekohasekai.sagernet.ktx.getString
import io.nekohasekai.sagernet.ktx.getStringArray
import io.nekohasekai.sagernet.ktx.isValidHysteriaMultiPort
import io.nekohasekai.sagernet.ktx.joinHostPort
import io.nekohasekai.sagernet.ktx.listByLine
import io.nekohasekai.sagernet.ktx.listByLineOrComma
import io.nekohasekai.sagernet.ktx.mkPort
import io.nekohasekai.sagernet.ktx.parseJson
import io.nekohasekai.sagernet.ktx.toHysteriaPort
import io.nekohasekai.sagernet.ktx.unescapeLineFeed
import io.nekohasekai.sagernet.utils.PackageCache
import kotlin.io.encoding.Base64
import libexclavecore.Libexclavecore
import java.io.File
import kotlin.uuid.Uuid

const val TAG_SOCKS = "socks"
const val TAG_HTTP = "http"
const val TAG_TRANS = "trans"
const val TAG_TRANS6 = "trans6"

const val TAG_AGENT = "proxy"
const val TAG_DIRECT = "direct"
const val TAG_BYPASS = "bypass"
const val TAG_BLOCK = "block"

const val TAG_DNS_IN = "dns-in"
const val TAG_DNS_OUT = "dns-out"

const val TAG_DNS_DIRECT = "dns-direct"

const val LOCALHOST = "127.0.0.1"
const val LOCALHOST6 = "::1"

class V2rayBuildResult(
    var config: String,
    var index: List<IndexEntity>,
    var requireWs: Boolean,
    var wsPort: Int,
    var requireSh: Boolean,
    var shPort: Int,
    var outboundTags: List<String>,
    var outboundTagsCurrent: List<String>,
    var outboundTagsAll: Map<String, ProxyEntity>,
    var bypassTag: String,
    var observerTag: String,
    var observatoryTags: Set<String>,
    val dumpUID: Boolean,
    val alerts: List<Pair<Int, String>>,
    val useFakeDNS: Boolean,
) {
    data class IndexEntity(var isBalancer: Boolean, var chain: LinkedHashMap<Triple<Int, String, String>, ProxyEntity>)
}

fun buildV2RayConfig(
    proxy: ProxyEntity, forTest: Boolean = false, forExport: Boolean = false
): V2rayBuildResult {
    if (proxy.type == ProxyEntity.TYPE_CONFIG && proxy.configBean!!.type == "v2ray") {
        return buildCustomConfig(proxy, forTest, forExport)
    }

    if (DataStore.disableCertVerification) {
        // NextClave: make the global bypass observable — lands in the in-app
        // logcat viewer every time a config is built with the global
        // certificate-verification bypass active. Every TLS outbound below
        // (all 8 tlsSettings blocks in buildChain) ORs this flag into
        // allowInsecure, so no protocol can escape it.
        Logs.i("NextClave: certificate verification globally disabled — allowInsecure forced on all TLS outbounds")
    }

    val outboundTags = ArrayList<String>()
    val outboundTagsCurrent = ArrayList<String>()
    val outboundTagsAll = HashMap<String, ProxyEntity>()
    val globalOutbounds = ArrayList<String>()

    fun ProxyEntity.resolveChainRecursively(): MutableList<ProxyEntity> {
        when (type) {
            ProxyEntity.TYPE_BALANCER -> error("balancer in proxy chain is not supported")
            ProxyEntity.TYPE_CHAIN -> {
                val beans = SagerDatabase.proxyDao.getEntities(chainBean!!.proxies)
                val beansMap = beans.associateBy { it.id }
                val beanList = ArrayList<ProxyEntity>()
                for ([index, proxyId] in chainBean!!.proxies.withIndex()) {
                    val item = beansMap[proxyId] ?: continue
                    if (!item.requireBean().canMapping() && index != 0) error("${item.displayName()} can be the front proxy only")
                    if (item.type == ProxyEntity.TYPE_CONFIG && item.configBean!!.type == "v2ray") error("custom config in proxy chain is not supported")
                    beanList.addAll(item.resolveChainRecursively())
                }
                return beanList
            }
            else -> return mutableListOf(this)
        }
    }

    fun ProxyEntity.resolveChain(): MutableList<ProxyEntity> {
        if (type == ProxyEntity.TYPE_BALANCER) {
            // NextClave: TYPE_GROUP balancers aggregate any number of groups
            // (subscriptions); members are resolved through the shared
            // multi-group helper (group order, then each group's userOrder,
            // both name filters applied). A single-group balancer resolves to
            // exactly the same members as before.
            val beans = if (balancerBean!!.type == BalancerBean.TYPE_LIST) {
                SagerDatabase.proxyDao.getEntities(balancerBean!!.proxies)
            } else {
                balancerBean!!.resolveBalancerMembers()
            }
            val beansMap = beans.associateBy { it.id }
            val beanList = ArrayList<ProxyEntity>()

            // For balancer, we don't add landing proxy here
            // It will be handled in buildChain() function
            for (proxyId in beansMap.keys) {
                val item = beansMap[proxyId] ?: continue
                if (item.id == id) continue
                when (item.type) {
                    ProxyEntity.TYPE_BALANCER -> error("balancer in balancer is not supported")
                    ProxyEntity.TYPE_CHAIN -> error("proxy chain in balancer is not supported")
                    ProxyEntity.TYPE_CONFIG -> if (item.configBean!!.type == "v2ray") error("custom config in balancer is not supported")
                }
                beanList.add(item)
            }
            return beanList
        }
        val list = resolveChainRecursively().asReversed()
        if (type == ProxyEntity.TYPE_CHAIN) return list
        if (type == ProxyEntity.TYPE_CONFIG && configBean!!.type == "v2ray") return list
        SagerDatabase.groupDao.getById(groupId)?.let { group ->
            group.frontProxy.takeIf { it > 0L }?.let { id ->
                SagerDatabase.proxyDao.getById(id)?.let {
                    when (it.type) {
                        ProxyEntity.TYPE_BALANCER -> error("balancer can not be the front proxy")
                        ProxyEntity.TYPE_CHAIN -> list.addAll(it.resolveChainRecursively().asReversed())
                        else -> {
                            if (it.type == ProxyEntity.TYPE_CONFIG && it.configBean!!.type == "v2ray") error("custom config can not be the front proxy")
                            list.add(it)
                        }
                    }
                } ?: error("front proxy not found for ${group.displayName()}")
            }
            group.landingProxy.takeIf { it > 0L }?.let { id ->
                SagerDatabase.proxyDao.getById(id)?.let {
                    when (it.type) {
                        ProxyEntity.TYPE_BALANCER -> error("balancer can not be the landing proxy")
                        ProxyEntity.TYPE_CHAIN -> list.addAll(0, it.resolveChainRecursively().asReversed())
                        else -> {
                            if (it.type == ProxyEntity.TYPE_CONFIG && it.configBean!!.type == "v2ray") error("custom config can not be the landing proxy")
                            if (!it.requireBean().canMapping()) error("${it.displayName()} can be the front proxy only and can not be the landing proxy")
                            list.add(0, it)
                        }
                    }
                } ?: error("landing proxy not found for ${group.displayName()}")
            }
        }

        // NextClave v32: per-profile chain entry ("via") — mirrors the group front
        // proxy mechanism, but attached to a single profile. The selected profile
        // stays the EXIT hop; the via profile (or its whole chain, if the via is
        // a TYPE_CHAIN profile) is appended at the ENTRY side of the list, making
        // it the outermost first hop when both group front and via are set.
        // Receiver-based: also applies to rule-outbound profiles resolving here.
        chainVia.takeIf { it > 0L && it != id }?.let { viaId ->
            val viaEntity = SagerDatabase.proxyDao.getById(viaId)
                ?: error("chain via profile not found (id=$viaId)")
            when (viaEntity.type) {
                ProxyEntity.TYPE_BALANCER -> error("balancer can not be the via profile")
                ProxyEntity.TYPE_CONFIG -> if (viaEntity.configBean!!.type == "v2ray") error("custom config can not be the via profile")
            }
            when (viaEntity.type) {
                ProxyEntity.TYPE_CHAIN -> list.addAll(viaEntity.resolveChainRecursively().asReversed())
                else -> list.add(viaEntity)
            }
        }
        return list
    }

    val routeMode = DataStore.routeMode
    val proxies = proxy.resolveChain()
    val extraRules = if (forTest || routeMode != RouteMode.RULE) listOf() else SagerDatabase.rulesDao.enabledRules()
    val extraProxies = if (forTest) mapOf() else SagerDatabase.proxyDao.getEntities(extraRules.mapNotNull { rule ->
        rule.outbound.takeIf { it > 0 && it != proxy.id }
    }.toHashSet().toList()).associate {
        (it.id to ((it.type == ProxyEntity.TYPE_BALANCER) to lazy {
            it.balancerBean
        })) to it.resolveChain()
    }

    val allowAccess = DataStore.allowAccess
    val bind = if (!forTest && allowAccess) "0.0.0.0" else LOCALHOST

    var directDNS = DataStore.directDns.listByLineOrComma().filter { !it.startsWith("#") }
    if (DataStore.useLocalDnsAsDirectDns) directDNS = listOf("localhost")
    val remoteDNS = if (routeMode == RouteMode.DIRECT) {
        directDNS
    } else {
        DataStore.remoteDns.listByLineOrComma().filter { !it.startsWith("#") }
    }
    var bootstrapDNS = DataStore.bootstrapDns.listByLineOrComma().filter { !it.startsWith("#") }
    if (DataStore.useLocalDnsAsBootstrapDns) bootstrapDNS = listOf("localhost")
    val useFakeDns = DataStore.enableFakeDns
    val remoteDnsQueryStrategy = DataStore.remoteDnsQueryStrategy
    val directDnsQueryStrategy = DataStore.directDnsQueryStrategy
    val trafficSniffing = DataStore.trafficSniffing
    val indexMap = ArrayList<IndexEntity>()
    var requireWs = false
    var requireSh = false
    val destinationOverride = DataStore.destinationOverride
    // NextClave: balancer sessions always need per-outbound traffic counters
    // (the stats object + policy.system below) — workingMemberId() detects
    // the member the core picked by watching which member's counters grow.
    // Without this, detection silently dies when the user turns off
    // profile traffic statistics.
    val trafficStatistics = !forTest &&
            (DataStore.profileTrafficStatistics || proxy.balancerBean != null)
    var hasTagDirect = false
    val singUotEnabled = DataStore.singuot
    val singMuxEnabled = DataStore.singmux

    // NextClave v34: per-profile fork ("Развилка") — exceptions defined in the
    // profile editor. Active only in rule-based routing (same condition as the
    // custom route rules); skipped for URL tests like the extraRules themselves.
    val ncForkEnabled = !forTest && routeMode == RouteMode.RULE && (
            proxy.forkDirectDomains.isNotBlank() || proxy.forkDirectIp.isNotBlank()
                    || proxy.forkDirectPort.isNotBlank() || proxy.forkDirectPackages.isNotBlank()
                    || (proxy.forkNodeTarget > 0L && (
                    proxy.forkNodeDomains.isNotBlank() || proxy.forkNodeIp.isNotBlank()
                            || proxy.forkNodePort.isNotBlank() || proxy.forkNodePackages.isNotBlank()))
            )

    val shouldDumpUID = extraRules.any { it.packages.isNotEmpty() || it.customPackageNames.isNotEmpty() } ||
            (ncForkEnabled && (proxy.forkDirectPackages.isNotBlank() || proxy.forkNodePackages.isNotBlank()))
    val alerts = mutableListOf<Pair<Int, String>>()

    lateinit var result: V2rayBuildResult
    V2RayConfig().apply {

        dns = DnsObject().apply {
            if (DataStore.hosts.isNotEmpty()) {
                hosts = mutableMapOf()
                for (singleLine in DataStore.hosts.listByLine()) {
                    val key = singleLine.substringBefore(" ")
                    val values = singleLine.substringAfter(" ").split("\\s+".toRegex()).toMutableList()
                    if (hosts.contains(key)) {
                        if (!hosts[key]!!.valueX.isNullOrEmpty()) {
                            values.add(hosts[key]!!.valueX)
                        } else if (!hosts[key]!!.valueY.isNullOrEmpty()) {
                            values.addAll(hosts[key]!!.valueY)
                        }
                    }
                    if (values.size > 1) {
                        hosts[key] = DnsObject.StringOrListObject().apply {
                            valueX = null
                            valueY = values
                        }
                    } else if (values.size == 1) {
                        hosts[key] = DnsObject.StringOrListObject().apply {
                            valueX = values[0]
                            valueY = null
                        }
                    }
                }
            }
            servers = mutableListOf()
            fallbackStrategy = "disabledIfAnyMatch"
        }

        // NextClave: the live connections viewer feeds on two core log files
        // (access = one line per connection; error = sniffed-domain / detour
        // enrichment lines). Both are truncated on every VPN start, so raise
        // the log level to debug while the viewer is enabled — the files are
        // the only writers and the noise stays bounded.
        val effectiveLogLevel = if (DataStore.connectionsView) {
            LogLevel.DEBUG
        } else {
            DataStore.logLevel
        }
        log = LogObject().apply {
            loglevel = when (effectiveLogLevel) {
                LogLevel.DEBUG -> "debug"
                LogLevel.INFO -> "info"
                LogLevel.WARNING -> "warning"
                LogLevel.ERROR -> "error"
                else -> "none"
            }
            // NextClave: point the core access log at a file we can tail —
            // the only dependable per-connection feed on Android 10+ (see
            // ACCESS_LOG_FILE). Tests and exported configs stay silent.
            access = if (forTest || forExport) {
                "none"
            } else {
                File(SagerNet.application.cacheDir, ACCESS_LOG_FILE).absolutePath
            }
            // NextClave: route the general/error log to a tail-able file as
            // well, but only while the viewer is on — otherwise keep the
            // stock behavior (stdout).
            if (!forTest && !forExport && DataStore.connectionsView) {
                error = File(SagerNet.application.cacheDir, ERROR_LOG_FILE).absolutePath
            }
        }

        policy = PolicyObject().apply {
            levels = mapOf(
                // dns
                "1" to PolicyObject.LevelPolicyObject().apply {
                    connIdle = 30
                })

            if (trafficStatistics) {
                system = PolicyObject.SystemPolicyObject().apply {
                    statsOutboundDownlink = true
                    statsOutboundUplink = true
                }
            }
        }
        inbounds = mutableListOf()

        if (!forTest) {
            if (!forExport) {
                inbounds.add(InboundObject().apply {
                    tag = "ipc-in"
                    protocol = "ipc"
                    val path = SagerNet.deviceStorage.noBackupFilesDir.toString() + "/ipc.sock"
                    val udsFile = File(path)
                    if (udsFile.exists()) udsFile.delete()
                    listen = path
                    if (trafficSniffing || useFakeDns) {
                        sniffing = InboundObject.SniffingObject().apply {
                            enabled = true
                            destOverride = when {
                                useFakeDns && !trafficSniffing -> listOf("fakedns")
                                useFakeDns -> listOf("fakedns", "http", "tls", "quic")
                                else -> listOf("http", "tls", "quic")
                            }
                            metadataOnly = useFakeDns && !trafficSniffing
                            routeOnly = !destinationOverride
                        }
                    }
                })
            }
            if (DataStore.requireSocks) {
                inbounds.add(InboundObject().apply {
                    tag = TAG_SOCKS
                    listen = bind
                    port = DataStore.socksPort
                    protocol = "socks"
                    settings = LazyInboundConfigurationObject(this, SocksInboundConfigurationObject().apply {
                        if (DataStore.socksUsername.isEmpty() && DataStore.socksPassword.isEmpty()) {
                            auth = "noauth"
                        } else if (DataStore.socksUsername.isEmpty() && DataStore.socksPassword.isNotEmpty()) {
                            error("username is empty but password is not empty for SOCKS5 inbound")
                        } else if (DataStore.socksUsername.isNotEmpty() && DataStore.socksPassword.isEmpty()) {
                            error("username is not empty but password is empty for SOCKS5 inbound")
                        } else {
                            auth = "password"
                            accounts = listOf(SocksInboundConfigurationObject.AccountObject().apply {
                                user = DataStore.socksUsername
                                pass = DataStore.socksPassword
                            })
                        }
                        udp = DataStore.socksUDP
                    })
                    if (trafficSniffing || useFakeDns) {
                        sniffing = InboundObject.SniffingObject().apply {
                            enabled = true
                            destOverride = when {
                                useFakeDns && !trafficSniffing -> listOf("fakedns")
                                useFakeDns -> listOf("fakedns", "http", "tls", "quic")
                                else -> listOf("http", "tls", "quic")
                            }
                            metadataOnly = useFakeDns && !trafficSniffing
                            routeOnly = !destinationOverride
                        }
                    }
                    if (shouldDumpUID) dumpUID = true
                })
            }
            if (DataStore.requireHttp) {
                inbounds.add(InboundObject().apply {
                    tag = TAG_HTTP
                    listen = bind
                    port = DataStore.httpPort
                    protocol = "http"
                    settings = LazyInboundConfigurationObject(this,
                        HTTPInboundConfigurationObject().apply {
                            allowTransparent = true
                            if (DataStore.httpUsername.isNotEmpty() || DataStore.httpPassword.isNotEmpty()) {
                                accounts = listOf(HTTPInboundConfigurationObject.AccountObject().apply {
                                    user = DataStore.httpUsername
                                    pass = DataStore.httpPassword
                                })
                            }
                        })
                    if (trafficSniffing || useFakeDns) {
                        sniffing = InboundObject.SniffingObject().apply {
                            enabled = true
                            destOverride = when {
                                useFakeDns && !trafficSniffing -> listOf("fakedns")
                                useFakeDns -> listOf("fakedns", "http", "tls")
                                else -> listOf("http", "tls")
                            }
                            metadataOnly = useFakeDns && !trafficSniffing
                            routeOnly = !destinationOverride
                        }
                    }
                    if (shouldDumpUID) dumpUID = true
                })
            }

            if (DataStore.requireTransproxy) {
                inbounds.add(InboundObject().apply {
                    tag = TAG_TRANS
                    listen = bind
                    port = DataStore.transproxyPort
                    protocol = "dokodemo-door"
                    settings = LazyInboundConfigurationObject(this,
                        DokodemoDoorInboundConfigurationObject().apply {
                            network = "tcp"
                            followRedirect = true
                        })
                    if (trafficSniffing || useFakeDns) {
                        sniffing = InboundObject.SniffingObject().apply {
                            enabled = true
                            destOverride = when {
                                useFakeDns && !trafficSniffing -> listOf("fakedns")
                                useFakeDns -> listOf("fakedns", "http", "tls")
                                else -> listOf("http", "tls")
                            }
                            metadataOnly = useFakeDns && !trafficSniffing
                            routeOnly = !destinationOverride
                        }
                    }
                    if (shouldDumpUID) dumpUID = true
                })
                if (bind == LOCALHOST) {
                    inbounds.add(InboundObject().apply {
                        tag = TAG_TRANS6
                        listen = LOCALHOST6
                        port = DataStore.transproxyPort
                        protocol = "dokodemo-door"
                        settings = LazyInboundConfigurationObject(this,
                            DokodemoDoorInboundConfigurationObject().apply {
                                network = "tcp"
                                followRedirect = true
                            })
                        if (trafficSniffing || useFakeDns) {
                            sniffing = InboundObject.SniffingObject().apply {
                                enabled = true
                                destOverride = when {
                                    useFakeDns && !trafficSniffing -> listOf("fakedns")
                                    useFakeDns -> listOf("fakedns", "http", "tls")
                                    else -> listOf("http", "tls")
                                }
                                metadataOnly = useFakeDns && !trafficSniffing
                                routeOnly = !destinationOverride
                            }
                        }
                        if (shouldDumpUID) dumpUID = true
                    })
                }
            }
        }

        outbounds = mutableListOf()

        routing = RoutingObject().apply {
            // NextClave: URL test measures the same way as v2rayNG/NekoBox do:
            // the test URL's domain is passed through the proxy and resolved
            // SERVER-side. Resolving it locally first (IPIfNonMatch etc. with
            // remote DoH servers through the tunnel) adds seconds and wildly
            // inflates the reported latency.
            domainStrategy = if (forTest) "AsIs" else DataStore.domainStrategy

            rules = mutableListOf()

            val wsRules = HashMap<String, RoutingObject.RuleObject>()

            for (proxyEntity in proxies) {
                val bean = proxyEntity.requireBean()

                val needBrowserForwarder = when {
                    bean !is StandardV2RayBean -> false
                    bean.type == "ws" && bean.wsUseBrowserForwarder -> true
                    bean.type == "splithttp" && bean.shUseBrowserForwarder -> true
                    else -> false
                }
                if (needBrowserForwarder) {
                    hasTagDirect = true
                    bean as StandardV2RayBean
                    // dirty hack to exclude browser forwarder traffic from VpnService
                    // this will not work on all cases,
                    // but this is not the main function of this software, just keep it broken
                    if (bean.security == "none" && bean.host.isNotEmpty()) {
                        val host = try {
                            Libexclavecore.splitHostPort(bean.host).host
                        } catch (_: Exception) {
                            bean.host
                        }
                        if (host.isNotEmpty() && !Libexclavecore.isIP(host)) {
                            wsRules[host] = RoutingObject.RuleObject().apply {
                                type = "field"
                                outboundTag = TAG_DIRECT
                                port = bean.serverPort.toString()
                                domains = listOf(host)
                            }
                        }
                    }
                    if (bean.security != "none" && bean.sni.isNotEmpty() && !Libexclavecore.isIP(bean.sni)) {
                        wsRules[bean.sni] = RoutingObject.RuleObject().apply {
                            type = "field"
                            outboundTag = TAG_DIRECT
                            port = bean.serverPort.toString()
                            domains = listOf(bean.sni)
                        }
                    }
                    if (bean.serverAddress.isNotEmpty()) {
                        wsRules[bean.serverAddress] = RoutingObject.RuleObject().apply {
                            type = "field"
                            outboundTag = TAG_DIRECT
                            port = bean.serverPort.toString()
                            if (Libexclavecore.isIP(bean.serverAddress)) {
                                ip = listOf(bean.serverAddress)
                                if (DataStore.domainStrategy != "AsIs") {
                                    skipDomain = true
                                }
                            } else {
                                domains = listOf(bean.serverAddress)
                            }
                        }
                    }
                }

            }

            rules.addAll(wsRules.values)
        }

        var rootBalancer: RoutingObject.RuleObject? = null
        var rootObserver: MultiObservatoryObject.MultiObservatoryItem? = null

        // NextClave v35: balancer members that dial through another node.
        // A member with a per-profile "via" entry hop (chainVia, set in the
        // profile editor; the profile list shows it as "Type → ViaName") used
        // to be built as a bare global outbound — the balancer then connected
        // to it DIRECTLY and the via was silently ignored (the member was
        // "not accounted" by the balancer). The rebuild paths below wrap every
        // such member into a sub-chain [member + via ...] (plus the group's
        // landing/front hops when those are enabled), so the balancer selector
        // and the observatory probe the member THROUGH its via — the same dial
        // path the member uses when started on its own. The plain global
        // outbound of the member stays in the config for stats (workingMemberId
        // sums every tag of the member) but no longer participates in the
        // selector. Hop order mirrors resolveChain(): the via chain is
        // appended in reverse listed order, so its first listed profile is the
        // outermost first hop, exactly like when the member dials through the
        // via outside of a balancer.
        fun ncViaEntryHops(member: ProxyEntity): List<ProxyEntity>? {
            if (member.type == ProxyEntity.TYPE_BALANCER || member.type == ProxyEntity.TYPE_CHAIN) return null
            val viaId = member.chainVia
            if (viaId <= 0L || viaId == member.id) return null
            val viaEntity = SagerDatabase.proxyDao.getById(viaId)
                ?: error("chain via profile not found (id=$viaId)")
            when (viaEntity.type) {
                ProxyEntity.TYPE_BALANCER -> error("balancer can not be the via profile")
                ProxyEntity.TYPE_CONFIG -> if (viaEntity.configBean!!.type == "v2ray")
                    error("custom config can not be the via profile")
            }
            return when (viaEntity.type) {
                ProxyEntity.TYPE_CHAIN -> viaEntity.resolveChainRecursively().asReversed()
                else -> listOf(viaEntity)
            }
        }

        fun buildChain(
            tagOutbound: String,
            profileList: List<ProxyEntity>,
            isBalancer: Boolean,
            balancer: () -> BalancerBean?,
        ): String {
            var pastExternal = false
            lateinit var pastOutbound: OutboundObject
            lateinit var currentOutbound: OutboundObject
            lateinit var pastInboundTag: String
            val chainMap = LinkedHashMap<Triple<Int, String, String>, ProxyEntity>()
            indexMap.add(IndexEntity(isBalancer, chainMap))
            val chainOutbounds = ArrayList<OutboundObject>()
            var chainOutbound = ""

            profileList.forEachIndexed { index, proxyEntity ->
                val bean = proxyEntity.requireBean()
                currentOutbound = OutboundObject()

                val tagIn: String
                var needGlobal: Boolean

                if (isBalancer || index == profileList.lastIndex && !pastExternal) {
                    tagIn = "$TAG_AGENT-global-${proxyEntity.id}"
                    needGlobal = true
                } else {
                    tagIn = if (index == 0) tagOutbound else {
                        "$tagOutbound-${proxyEntity.id}"
                    }
                    needGlobal = false
                }

                if (index == 0) {
                    chainOutbound = tagIn
                }

                if (needGlobal) {
                    if (!globalOutbounds.contains(tagIn)) {
                        needGlobal = false
                        globalOutbounds.add(tagIn)
                    }
                }

                if (!needGlobal) {

                    outboundTagsAll[tagIn] = proxyEntity

                    if (isBalancer || index == 0) {
                        outboundTags.add(tagIn)
                        if (tagOutbound == TAG_AGENT) {
                            outboundTagsCurrent.add(tagIn)
                        }
                    }

                    var currentDomainStrategy = if (forTest) "AsIs" else DataStore.outboundDomainStrategy

                    if (proxyEntity.needExternal()) {
                        val localPort = mkPort()
                        val username = Uuid.generateV4().toHexString()
                        val password = Uuid.generateV4().toHexString()
                        chainMap[Triple(localPort, username, password)] = proxyEntity
                        currentOutbound.apply {
                            protocol = "socks"
                            settings = LazyOutboundConfigurationObject(this, SocksOutboundConfigurationObject().apply {
                                servers = listOf(SocksOutboundConfigurationObject.ServerObject().apply {
                                    address = LOCALHOST
                                    port = localPort
                                    users = listOf(SocksOutboundConfigurationObject.ServerObject.UserObject().apply {
                                        user = username
                                        pass = password
                                    })
                                })
                                if (proxyEntity.naiveBean != null && proxyEntity.naiveBean!!.singUoT && singUotEnabled) {
                                    uot = true
                                }
                            })
                        }
                    } else {
                        currentOutbound.apply {
                            if (bean is StandardV2RayBean) {
                                when (bean) {
                                    is VMessBean -> {
                                        protocol = "vmess"
                                        settings = LazyOutboundConfigurationObject(
                                            this,
                                            VMessOutboundConfigurationObject().apply {
                                                vnext = listOf(
                                                    VMessOutboundConfigurationObject.ServerObject()
                                                        .apply {
                                                            address = bean.serverAddress
                                                            port = bean.serverPort
                                                            users = listOf(
                                                                VMessOutboundConfigurationObject.ServerObject.UserObject()
                                                                    .apply {
                                                                        id = bean.uuid
                                                                        if (bean.alterId > 0) {
                                                                            alterId = bean.alterId
                                                                        }
                                                                        security = bean.encryption.takeIf { it.isNotEmpty() }
                                                                            ?: "auto"
                                                                        experiments = ""
                                                                        if (bean.experimentalAuthenticatedLength) {
                                                                            experiments += "AuthenticatedLength"
                                                                        }
                                                                        if (bean.experimentalNoTerminationSignal) {
                                                                            if (experiments != "") {
                                                                                experiments += "|"
                                                                            }
                                                                            experiments += "NoTerminationSignal"
                                                                        }
                                                                        if (experiments.isEmpty()) experiments = null
                                                                    })
                                                        })
                                                when (bean.packetEncoding) {
                                                    "packet" -> {
                                                        packetEncoding = "packet"
                                                    }

                                                    "xudp" -> {
                                                        packetEncoding = "xudp"
                                                    }
                                                }
                                            })
                                    }

                                    is VLESSBean -> {
                                        protocol = "vless"
                                        settings = LazyOutboundConfigurationObject(
                                            this,
                                            VLESSOutboundConfigurationObject().apply {
                                                vnext = listOf(
                                                    VLESSOutboundConfigurationObject.ServerObject()
                                                        .apply {
                                                            address = bean.serverAddress
                                                            port = bean.serverPort
                                                            users = listOf(
                                                                VLESSOutboundConfigurationObject.ServerObject.UserObject()
                                                                    .apply {
                                                                        id = bean.uuid
                                                                        encryption = bean.encryption
                                                                        if (bean.flow.isNotEmpty()) {
                                                                            flow = bean.flow
                                                                        }
                                                                    })
                                                        })
                                                when (bean.packetEncoding) {
                                                    "packet" -> {
                                                        packetEncoding = "packet"
                                                    }

                                                    "xudp" -> {
                                                        packetEncoding = "xudp"
                                                    }
                                                }
                                            })
                                    }

                                    is TrojanBean -> {
                                        protocol = "trojan"
                                        settings = LazyOutboundConfigurationObject(
                                            this,
                                            TrojanOutboundConfigurationObject().apply {
                                                servers = listOf(
                                                    TrojanOutboundConfigurationObject.ServerObject()
                                                        .apply {
                                                            address = bean.serverAddress
                                                            port = bean.serverPort
                                                            password = bean.password
                                                        })
                                            })
                                    }

                                    is ShadowsocksBean -> {
                                        protocol = "shadowsocks"
                                        settings = LazyOutboundConfigurationObject(
                                            this,
                                            ShadowsocksOutboundConfigurationObject().apply {
                                                servers = listOf(ShadowsocksOutboundConfigurationObject.ServerObject().apply {
                                                    address = bean.serverAddress
                                                    port = bean.serverPort
                                                    password = bean.password
                                                    method = bean.method
                                                    if (!bean.method.startsWith("2022-blake3-") && bean.experimentReducedIvHeadEntropy) {
                                                        experimentReducedIvHeadEntropy = bean.experimentReducedIvHeadEntropy
                                                    }
                                                    if (bean.plugin.isNotEmpty()) {
                                                        val pluginConfiguration = PluginConfiguration(bean.plugin)
                                                        if (pluginConfiguration.selected.isNotEmpty()) {
                                                            plugin = pluginConfiguration.selected
                                                            pluginOpts = pluginConfiguration.getOptions().toString()
                                                            if (!forExport
                                                                && !(plugin == "v2ray-plugin" && DataStore.useInternalV2RayPlugin)
                                                                && !(plugin == "obfs-local" && DataStore.useInternalObfsLocal)
                                                            ) {
                                                                try {
                                                                    PluginManager.init(pluginConfiguration)
                                                                        ?.let { (path, options, isV2) ->
                                                                            plugin = path
                                                                            val shouldProtect = if (forTest) {
                                                                                DataStore.serviceMode == Key.MODE_VPN && DataStore.tunImplementation == TunImplementation.SYSTEM && DataStore.startedProfile > 0 && SagerNet.started
                                                                            } else {
                                                                                DataStore.serviceMode == Key.MODE_VPN && DataStore.tunImplementation == TunImplementation.SYSTEM
                                                                            }
                                                                            if (shouldProtect) {
                                                                                pluginWorkingDir =
                                                                                    SagerNet.deviceStorage.noBackupFilesDir.toString()
                                                                                if (isV2) {
                                                                                    options["__android_vpn"] = ""
                                                                                } else {
                                                                                    pluginArgs = listOf("-V")
                                                                                }
                                                                            }
                                                                            pluginOpts = options.toString()
                                                                        }
                                                                } catch (e: PluginManager.PluginNotFoundException) {
                                                                    if (e.plugin in arrayOf("v2ray-plugin", "obfs-local")) {
                                                                        plugin = e.plugin
                                                                        pluginOpts = pluginConfiguration.getOptions().toString()
                                                                    } else {
                                                                        throw e
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                    if (bean.singUoT && singUotEnabled) {
                                                        uot = bean.singUoT
                                                    }
                                                })
                                            }
                                        )
                                    }

                                    is SOCKSBean -> {
                                        protocol = "socks"
                                        settings = LazyOutboundConfigurationObject(
                                            this,
                                            SocksOutboundConfigurationObject().apply {
                                                servers = listOf(SocksOutboundConfigurationObject.ServerObject().apply {
                                                    address = bean.serverAddress
                                                    port = bean.serverPort
                                                    if ((bean.username.isNotEmpty() || bean.password.isNotEmpty()) && bean.protocol == SOCKSBean.PROTOCOL_SOCKS5) {
                                                        users = listOf(
                                                            SocksOutboundConfigurationObject.ServerObject.UserObject().apply {
                                                                user = bean.username
                                                                pass = bean.password
                                                            })
                                                    }
                                                    if ((bean.protocol == SOCKSBean.PROTOCOL_SOCKS4 || bean.protocol == SOCKSBean.PROTOCOL_SOCKS4A) && bean.username.isNotEmpty()) {
                                                        users = listOf(
                                                            SocksOutboundConfigurationObject.ServerObject.UserObject().apply {
                                                                user = bean.username
                                                            })
                                                    }
                                                })
                                                version = bean.protocolVersionName()
                                                if (bean.singUoT && singUotEnabled) {
                                                    uot = bean.singUoT
                                                }
                                            }
                                        )
                                    }

                                    is HttpBean -> {
                                        protocol = "http"
                                        settings = LazyOutboundConfigurationObject(
                                            this,
                                            HTTPOutboundConfigurationObject().apply {
                                                servers = listOf(HTTPOutboundConfigurationObject.ServerObject().apply {
                                                    address = bean.serverAddress
                                                    port = bean.serverPort
                                                    if (bean.username.isNotEmpty() || bean.password.isNotEmpty()) {
                                                        users = listOf(HTTPInboundConfigurationObject.AccountObject().apply {
                                                            user = bean.username
                                                            pass = bean.password
                                                        })
                                                    }
                                                    if (bean.connectUDP) {
                                                        connectUDP = true
                                                        if (bean.uriTemplate.isNotEmpty()) {
                                                            uriTemplate = bean.uriTemplate
                                                        }
                                                    }
                                                })
                                            }
                                        )
                                    }
                                }
                                streamSettings = StreamSettingsObject().apply {
                                    network = bean.type
                                    if (bean.security.isNotEmpty()) {
                                        security = bean.security
                                    }
                                    when (security) {
                                        "tls" -> {
                                            tlsSettings = TLSObject().apply {
                                                if (bean.sni.isNotEmpty()) {
                                                    serverName = bean.sni
                                                }
                                                if (bean.alpn.isNotEmpty()) {
                                                    alpn = bean.alpn.listByLineOrComma()
                                                }
                                                if (bean.certificates.isNotEmpty() || bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                                    certificates = mutableListOf()
                                                    if (bean.certificates.isNotEmpty()) {
                                                        disableSystemRoot = true
                                                        certificates.add(TLSObject.CertificateObject().apply {
                                                            usage = "verify"
                                                            certificate = bean.certificates.lines()
                                                        })
                                                    }
                                                    if (bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                                        certificates.add(TLSObject.CertificateObject().apply {
                                                            usage = "encipherment"
                                                            certificate = bean.mtlsCertificate.lines()
                                                            key = bean.mtlsCertificatePrivateKey.lines()
                                                        })
                                                    }
                                                }
                                                if (bean.pinnedPeerCertificateSha256.isNotEmpty()) {
                                                    pinnedPeerCertificateSha256 = mutableListOf()
                                                    bean.pinnedPeerCertificateSha256.listByLineOrComma().forEach {
                                                        pinnedPeerCertificateSha256.add(it.replace(":", ""))
                                                    }
                                                }
                                                if (bean.pinnedPeerCertificatePublicKeySha256.isNotEmpty()) {
                                                    pinnedPeerCertificatePublicKeySha256 = bean.pinnedPeerCertificatePublicKeySha256.listByLineOrComma()
                                                }
                                                if (bean.pinnedPeerCertificateChainSha256.isNotEmpty()) {
                                                    pinnedPeerCertificateChainSha256 = bean.pinnedPeerCertificateChainSha256.listByLineOrComma()
                                                }
                                                if (bean.allowInsecure || DataStore.disableCertVerification) {
                                                    allowInsecure = true
                                                }
                                                val canSetFingerprint = when (bean.type) {
                                                    "kcp", "quic", "hysteria2" -> false
                                                    "splithttp" -> !bean.shUseBrowserForwarder &&
                                                            (bean.alpn.listByLineOrComma().size != 1 ||
                                                            bean.alpn.listByLineOrComma()[0] != "h3")
                                                    "ws" -> !bean.wsUseBrowserForwarder
                                                    else -> true
                                                }
                                                if (canSetFingerprint && bean.utlsFingerprint.isNotEmpty()) {
                                                    fingerprint = bean.utlsFingerprint
                                                }
                                                if (bean.echEnabled) {
                                                    ech = TLSObject.ECHObject().apply {
                                                        enabled = bean.echEnabled
                                                        if (bean.echConfigList.isNotEmpty()) {
                                                            config = bean.echConfigList
                                                        } else if (bean.echQueryName.isNotEmpty()) {
                                                            queryDomain = bean.echQueryName
                                                        }
                                                    }
                                                }
                                                if (bean.serverNameToVerify.isNotEmpty()) {
                                                    serverNameToVerify = bean.serverNameToVerify.listByLineOrComma()
                                                }
                                            }
                                        }
                                        "reality" -> {
                                            realitySettings = RealityObject().apply {
                                                if (bean.sni.isNotEmpty()) {
                                                    serverName = bean.sni
                                                }
                                                if (bean.realityPublicKey.isNotEmpty()) {
                                                    publicKey = bean.realityPublicKey
                                                }
                                                if (bean.realityShortId.isNotEmpty()) {
                                                    shortId = bean.realityShortId
                                                }
                                                if (bean.realityMldsa65Verify.isNotEmpty()) {
                                                    mldsa65Verify = bean.realityMldsa65Verify
                                                }
                                                val canSetFingerprint = when (bean.type) {
                                                    "kcp", "quic", "hysteria2" -> false
                                                    "ws" -> !bean.wsUseBrowserForwarder
                                                    "splithttp" -> !bean.wsUseBrowserForwarder
                                                    else -> true
                                                }
                                                if (canSetFingerprint && bean.utlsFingerprint.isNotEmpty()) {
                                                    fingerprint = bean.utlsFingerprint
                                                }
                                                if (DataStore.realityDisableX25519Mlkem768 || bean.realityDisableX25519Mlkem768 && !forExport) {
                                                    disableX25519MLKEM768 = true
                                                }
                                            }
                                        }
                                    }

                                    when (network) {
                                        "tcp" -> {
                                            tcpSettings = TcpObject().apply {
                                                if (bean.headerType == "http") {
                                                    header = TcpObject.HeaderObject().apply {
                                                        type = "http"
                                                        if (bean.host.isNotEmpty() || bean.path.isNotEmpty()) {
                                                            request = TcpObject.HeaderObject.HTTPRequestObject()
                                                                .apply {
                                                                    headers = mutableMapOf()
                                                                    if (bean.host.isNotEmpty()) {
                                                                        headers["Host"] = TcpObject.HeaderObject.StringOrListObject()
                                                                            .apply {
                                                                                valueY = bean.host.listByLineOrComma()
                                                                            }
                                                                    }
                                                                    if (bean.path.isNotEmpty()) {
                                                                        path = bean.path.listByLineOrComma()
                                                                    }
                                                                }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        "kcp" -> {
                                            kcpSettings = KcpObject().apply {
                                                mtu = 1350
                                                tti = 50
                                                uplinkCapacity = 12
                                                downlinkCapacity = 100
                                                congestion = false
                                                readBufferSize = 1
                                                writeBufferSize = 1
                                                header = KcpObject.HeaderObject().apply {
                                                    type = bean.headerType
                                                }
                                                if (bean.mKcpSeed.isNotEmpty()) {
                                                    seed = bean.mKcpSeed
                                                }
                                            }
                                        }
                                        "ws" -> {
                                            wsSettings = WebSocketObject().apply {
                                                headers = mutableMapOf()

                                                if (bean.host.isNotEmpty()) {
                                                    headers["Host"] = bean.host
                                                }

                                                path = bean.path.takeIf { it.isNotEmpty() } ?: "/"

                                                if (bean.maxEarlyData > 0) {
                                                    maxEarlyData = bean.maxEarlyData
                                                }

                                                if (bean.earlyDataHeaderName.isNotEmpty()) {
                                                    earlyDataHeaderName = bean.earlyDataHeaderName
                                                }

                                                if (bean.wsUseBrowserForwarder) {
                                                    useBrowserForwarding = true
                                                    requireWs = true
                                                }
                                            }
                                        }
                                        "http" -> {
                                            network = "http"

                                            httpSettings = HttpObject().apply {
                                                if (bean.host.isNotEmpty()) {
                                                    host = bean.host.listByLineOrComma()
                                                }
                                                if (bean.path.isNotEmpty()) {
                                                    path = bean.path
                                                }
                                            }
                                        }
                                        "quic" -> {
                                            quicSettings = QuicObject().apply {
                                                security = bean.quicSecurity
                                                key = bean.quicKey
                                                header = QuicObject.HeaderObject().apply {
                                                    type = bean.headerType
                                                }
                                            }
                                        }
                                        "grpc" -> {
                                            grpcSettings = GrpcObject().apply {
                                                serviceName = bean.grpcServiceName
                                                if (DataStore.grpcServiceNameCompat || bean.grpcServiceNameCompat) {
                                                    serviceNameCompat = true
                                                }
                                                if (bean.grpcMultiMode) {
                                                    multiMode = true
                                                }
                                            }
                                        }
                                        "meek" -> {
                                            meekSettings = MeekObject().apply {
                                                if (bean.meekUrl.isNotEmpty()) {
                                                    url = bean.meekUrl
                                                }
                                            }
                                        }
                                        "httpupgrade" -> {
                                            httpupgradeSettings = HTTPUpgradeObject().apply {
                                                if (bean.host.isNotEmpty()) {
                                                    host = bean.host
                                                }
                                                if (bean.path.isNotEmpty()) {
                                                    path = bean.path
                                                }
                                                if (bean.maxEarlyData > 0) {
                                                    maxEarlyData = bean.maxEarlyData
                                                }
                                                if (bean.earlyDataHeaderName.isNotEmpty()) {
                                                    earlyDataHeaderName = bean.earlyDataHeaderName
                                                }
                                            }
                                        }
                                        "splithttp" -> {
                                            splithttpSettings = SplitHTTPObject().apply {
                                                if (bean.host.isNotEmpty()) {
                                                    host = bean.host
                                                }
                                                if (bean.path.isNotEmpty()) {
                                                    path = bean.path
                                                }
                                                if (bean.splithttpMode != "auto") {
                                                    mode = bean.splithttpMode
                                                }
                                                if (bean.splithttpChromeParrot && bean.security == "tls" && bean.alpn.listByLineOrComma().size == 1 &&
                                                    bean.alpn.listByLineOrComma()[0] == "h3") {
                                                    chromeParrot = true
                                                }
                                                if (bean.splithttpExtra.isNotEmpty()) {
                                                    try {
                                                        parseJson(bean.splithttpExtra).asJsonObject?.also { extra ->
                                                            // fuck RPRX `extra`
                                                            extra.getXrayRange("scMaxEachPostBytes")?.also {
                                                                scMaxEachPostBytes = it
                                                            }
                                                            extra.getXrayRange("scMinPostsIntervalMs")?.also {
                                                                scMinPostsIntervalMs = it
                                                            }
                                                            extra.getXrayRange("xPaddingBytes")?.also {
                                                                xPaddingBytes = it
                                                            }
                                                            extra.getBoolean("noGRPCHeader", ignoreCase = true)?.also {
                                                                noGRPCHeader = it
                                                            }
                                                            extra.getObject("headers", ignoreCase = true)?.also {
                                                                headers = mutableMapOf<String, String>()
                                                                for (key in it.keySet()) {
                                                                    it.getString(key)?.also { value ->
                                                                        headers[key] = value
                                                                    }
                                                                }
                                                            }
                                                            extra.getObject("xmux", ignoreCase = true)?.also { xmuxSettings ->
                                                                xmux = SplitHTTPObject.XmuxObject().apply {
                                                                    xmuxSettings.getXrayRange("maxConcurrency")?.also {
                                                                        maxConcurrency = it
                                                                    }
                                                                    xmuxSettings.getXrayRange("maxConnections")?.also {
                                                                        maxConnections = it
                                                                    }
                                                                    xmuxSettings.getXrayRange("cMaxReuseTimes")?.also {
                                                                        cMaxReuseTimes = it
                                                                    }
                                                                    xmuxSettings.getXrayRange("hMaxRequestTimes")?.also {
                                                                        hMaxRequestTimes = it
                                                                    }
                                                                    xmuxSettings.getXrayRange("hMaxReusableSecs")?.also {
                                                                        hMaxReusableSecs = it
                                                                    }
                                                                }
                                                            }
                                                            extra.getBoolean("xPaddingObfsMode", ignoreCase = true)?.also {
                                                                xPaddingObfsMode = it
                                                            }
                                                            extra.getString("xPaddingKey", ignoreCase = true)?.also {
                                                                xPaddingKey = it
                                                            }
                                                            extra.getString("xPaddingHeader", ignoreCase = true)?.also {
                                                                xPaddingHeader = it
                                                            }
                                                            extra.getString("xPaddingPlacement", ignoreCase = true)?.also {
                                                                xPaddingPlacement = it
                                                            }
                                                            extra.getString("xPaddingMethod", ignoreCase = true)?.also {
                                                                xPaddingMethod = it
                                                            }
                                                            extra.getString("uplinkHTTPMethod", ignoreCase = true)?.also {
                                                                uplinkHTTPMethod = it
                                                            }
                                                            extra.getString("sessionIDPlacement", ignoreCase = true)?.also {
                                                                sessionIDPlacement = it
                                                            }
                                                            extra.getString("sessionIDKey", ignoreCase = true)?.also {
                                                                sessionIDKey = it
                                                            }
                                                            extra.getString("sessionIDTable", ignoreCase = true)?.also {
                                                                sessionIDTable = it
                                                            }
                                                            extra.getString("sessionIDLength", ignoreCase = true)?.also {
                                                                sessionIDLength = it
                                                            }
                                                            extra.getString("seqPlacement", ignoreCase = true)?.also {
                                                                seqPlacement = it
                                                            }
                                                            extra.getString("seqKey", ignoreCase = true)?.also {
                                                                seqKey = it
                                                            }
                                                            extra.getString("uplinkDataPlacement", ignoreCase = true)?.also {
                                                                uplinkDataPlacement = it
                                                            }
                                                            extra.getString("uplinkDataKey", ignoreCase = true)?.also {
                                                                uplinkDataKey = it
                                                            }
                                                            extra.getXrayRange("uplinkChunkSize")?.also {
                                                                uplinkChunkSize = it
                                                            }
                                                        }
                                                    } catch (e: Exception) {
                                                        error(e)
                                                    }
                                                }
                                                if (bean.shUseBrowserForwarder) {
                                                    useBrowserForwarding = true
                                                    requireSh = true
                                                }
                                            }
                                        }
                                        "xdrive" -> {
                                            // NextClave (NC_XDRIVE): XDRIVE transport
                                            xdriveSettings = XDriveObject().apply {
                                                if (bean.xdriveService.isNotEmpty()) {
                                                    service = bean.xdriveService
                                                }
                                                if (bean.xdriveRemoteFolder.isNotEmpty()) {
                                                    remoteFolder = bean.xdriveRemoteFolder
                                                }
                                                val secrets = bean.xdriveSecrets.listByLineOrComma()
                                                    .map { it.trim() }.filter { it.isNotEmpty() }
                                                if (secrets.isNotEmpty()) {
                                                    this.secrets = secrets
                                                }
                                                if (bean.xdriveExtra.isNotEmpty()) {
                                                    try {
                                                        parseJson(bean.xdriveExtra).asJsonObject?.also { extra ->
                                                            extra.get("template")?.also { template = it }
                                                            extra.get("s3")?.also { s3 = it }
                                                            extra.getObject("xmux", ignoreCase = true)?.also { xmuxSettings ->
                                                                xmux = SplitHTTPObject.XmuxObject().apply {
                                                                    xmuxSettings.getString("maxConcurrency", ignoreCase = true)?.also { maxConcurrency = it }
                                                                    xmuxSettings.getString("maxConnections", ignoreCase = true)?.also { maxConnections = it }
                                                                    xmuxSettings.getString("cMaxReuseTimes", ignoreCase = true)?.also { cMaxReuseTimes = it }
                                                                    xmuxSettings.getString("hMaxRequestTimes", ignoreCase = true)?.also { hMaxRequestTimes = it }
                                                                    xmuxSettings.getString("hMaxReusableSecs", ignoreCase = true)?.also { hMaxReusableSecs = it }
                                                                }
                                                            }
                                                            extra.getLong("segmentBytes", ignoreCase = true)?.also { segmentBytes = it }
                                                            extra.getLong("flushIntervalMs", ignoreCase = true)?.also { flushIntervalMs = it }
                                                            extra.getLong("pollIntervalMs", ignoreCase = true)?.also { pollIntervalMs = it }
                                                            extra.getLong("maxPollIntervalMs", ignoreCase = true)?.also { maxPollIntervalMs = it }
                                                            extra.getLong("sessionTtlSeconds", ignoreCase = true)?.also { sessionTtlSeconds = it }
                                                            extra.getLong("concurrency", ignoreCase = true)?.also { concurrency = it }
                                                            extra.getLong("eagerWindowMs", ignoreCase = true)?.also { eagerWindowMs = it }
                                                            extra.getLong("holeTimeoutMs", ignoreCase = true)?.also { holeTimeoutMs = it }
                                                        }
                                                    } catch (e: Exception) {
                                                        error(e)
                                                    }
                                                }
                                            }
                                        }
                                        "hysteria2" -> {
                                            hy2Settings = Hysteria2Object().apply {
                                                if (bean.hy2ChromeParrot) {
                                                    // Chrome always advertises QUIC datagram support.
                                                    // omitMaxDatagramFrameSize is in fact always disabled regardless of the value.
                                                    // Do not set omitMaxDatagramFrameSize to avoid user confusion.
                                                    chromeParrot = true
                                                } else {
                                                    // V2Ray transport is TCP only so it is safe to omit MaxDatagramFrameSize.
                                                    omitMaxDatagramFrameSize = true
                                                }
                                                if (bean.hy2Password.isNotEmpty()) {
                                                    password = bean.hy2Password
                                                }
                                                congestion = Hysteria2Object.CongestionObject().apply {
                                                    if (bean.hy2DownMbps > 0) {
                                                        down_mbps = bean.hy2DownMbps
                                                    }
                                                    if (bean.hy2UpMbps > 0) {
                                                        up_mbps = bean.hy2UpMbps
                                                    }
                                                }
                                            }
                                        }
                                        "mekya" -> {
                                            mekyaSettings = MekyaObject().apply {
                                                kcp = KcpObject().apply {
                                                    mtu = 1350
                                                    tti = 50
                                                    uplinkCapacity = 12
                                                    downlinkCapacity = 100
                                                    congestion = false
                                                    readBufferSize = 1
                                                    writeBufferSize = 1
                                                    header = KcpObject.HeaderObject().apply {
                                                        type = bean.mekyaKcpHeaderType
                                                    }
                                                    if (bean.mKcpSeed.isNotEmpty()) {
                                                        seed = bean.mekyaKcpSeed
                                                    }
                                                }
                                                if (bean.mekyaUrl.isNotEmpty()) {
                                                    url = bean.mekyaUrl
                                                }
                                                // magic values from https://github.com/v2fly/v2ray-core/pull/3120
                                                maxWriteDelay = 80
                                                maxRequestSize = 96000
                                                pollingIntervalInitial = 200
                                                h2PoolSize = 8
                                            }
                                        }
                                    }
                                    val nodeDisorder = bean.fragmentDisorder
                                    // NextClave hotfix-12: per-node byte-length fragmentation
                                    // imported from the panel-side fm/finalmask mask
                                    // ("fragment tlshello, length 10-20, interval 10-20"). When
                                    // present it overrides the global toggle for this node: the
                                    // ClientHello is re-encapsulated into byte-length TLS
                                    // records, one TCP segment at a time — what TSPU-class DPI
                                    // fails to reassemble (2-3 SNI-label splits it handles fine).
                                    val nodeLengths = bean.fragmentLengths?.trim().orEmpty()
                                    val nodeDelays = bean.fragmentDelays?.trim().orEmpty()
                                    val nodeFragment = nodeLengths.isNotEmpty()
                                    if ((DataStore.enableFragment || nodeDisorder || nodeFragment)
                                        && (network != "kcp" && network != "quic" && network != "hysteria2")
                                        && (security == "tls" || security == "reality")
                                        && !(bean is ShadowsocksBean && bean.plugin.isNotEmpty() && PluginConfiguration(bean.plugin).selected.isNotEmpty())
                                        && !(network == "ws" && bean.wsUseBrowserForwarder)
                                        && !(network == "splithttp" && bean.shUseBrowserForwarder)
                                        && !(network == "splithttp" && security == "tls" && bean.alpn.listByLineOrComma().size == 1 && bean.alpn.listByLineOrComma()[0] == "h3")
                                        // NC_XDRIVE: the XDRIVE storage dials bypass the
                                        // fragmented dialer, the sockopt would be a no-op
                                        && network != "xdrive"
                                    ) {
                                        sockopt = StreamSettingsObject.SockoptObject().apply {
                                            tlsFragmentation = StreamSettingsObject.SockoptObject.TLSFragmentationObject().apply {
                                                if (nodeFragment) {
                                                    // fm "tlshello": each fragment becomes its own
                                                    // TLS record, written as a separate TCP segment
                                                    tlsRecordFragmentation = true
                                                    tcpSegmentation = true
                                                    lengths = nodeLengths.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                                    if (nodeDelays.isNotEmpty()) {
                                                        delays = nodeDelays.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                                    }
                                                } else if (DataStore.enableFragment) {
                                                    when (DataStore.fragmentMethod) {
                                                        TLS_FRAGMENTATION_METHOD.TLS_RECORD_FRAGMENTATION -> {
                                                            tlsRecordFragmentation = true
                                                        }
                                                        TLS_FRAGMENTATION_METHOD.TCP_SEGMENTATION -> {
                                                            tcpSegmentation = true
                                                        }
                                                        TLS_FRAGMENTATION_METHOD.TLS_RECORD_FRAGMENTATION_AND_TCP_SEGMENTATION -> {
                                                            tlsRecordFragmentation = true
                                                            tcpSegmentation = true
                                                        }
                                                    }
                                                } else {
                                                    // node-level disorder without global fragmentation:
                                                    // NoDPI-style default (records + segmentation)
                                                    tlsRecordFragmentation = true
                                                    tcpSegmentation = true
                                                }
                                                if (nodeDisorder || (DataStore.enableFragment && DataStore.fragmentDisorder)) {
                                                    disorder = true
                                                    ttl = when {
                                                        nodeDisorder && bean.fragmentTtl > 0 -> bean.fragmentTtl
                                                        DataStore.enableFragment && DataStore.fragmentDisorder && DataStore.fragmentTtl > 0 -> DataStore.fragmentTtl
                                                        else -> 1
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else if (bean is ShadowsocksRBean) {
                                protocol = "shadowsocks"
                                settings = LazyOutboundConfigurationObject(this,
                                    ShadowsocksOutboundConfigurationObject().apply {
                                        servers = listOf(ShadowsocksOutboundConfigurationObject.ServerObject().apply {
                                                address = bean.serverAddress
                                                port = bean.serverPort
                                                method = bean.method
                                                password = bean.password
                                            }
                                        )
                                        plugin = "shadowsocksr"
                                        pluginArgs = listOf(
                                            "--obfs=${bean.obfs}",
                                            "--obfs-param=${bean.obfsParam}",
                                            "--protocol=${bean.protocol}",
                                            "--protocol-param=${bean.protocolParam}"
                                        )
                                    }
                                )
                            } else if (bean is WireGuardBean) {
                                protocol = "wireguard"
                                settings = LazyOutboundConfigurationObject(this,
                                    WireGuardOutboundConfigurationObject().apply {
                                        address = bean.localAddress.listByLineOrComma()
                                        secretKey = bean.privateKey
                                        mtu = bean.mtu
                                        // NextClave (NC_AWG): pass AmneziaWG obfuscation params
                                        // verbatim; validation/normalization happens in the core.
                                        bean.awgParams?.takeIf { it.isNotEmpty() }?.also { awgParams = it }
                                        val values = bean.reserved.listByLineOrComma()
                                        if (values.size == 3) {
                                            val reserved0 = values[0].toUByteOrNull()
                                            val reserved1 = values[1].toUByteOrNull()
                                            val reserved2 = values[2].toUByteOrNull()
                                            if (reserved0 != null && reserved1 != null && reserved2 != null) {
                                                reserved = listOf(reserved0.toInt(), reserved1.toInt(), reserved2.toInt())
                                            }
                                        } else {
                                            val array = Base64.decode(bean.reserved)
                                            if (array.size == 3) {
                                                reserved = listOf(array[0].toUByte().toInt(), array[1].toUByte().toInt(), array[2].toUByte().toInt())
                                            }
                                        }
                                        peers = listOf(WireGuardOutboundConfigurationObject.WireGuardPeerObject().apply {
                                            publicKey = bean.peerPublicKey
                                            if (bean.peerPreSharedKey.isNotEmpty()) {
                                                preSharedKey = bean.peerPreSharedKey
                                            }
                                            if (bean.keepaliveInterval > 0) {
                                                keepAlive = bean.keepaliveInterval
                                            }
                                            endpoint = joinHostPort(bean.serverAddress, bean.serverPort)
                                        })
                                    })
                                if (currentDomainStrategy == "AsIs") {
                                    currentDomainStrategy = "UseIP"
                                }
                            } else if (bean is SSHBean) {
                                protocol = "ssh"
                                settings = LazyOutboundConfigurationObject(this,
                                    SSHOutboundConfigurationObject().apply {
                                        address = bean.serverAddress
                                        port = bean.serverPort
                                        user = bean.username
                                        if (bean.password.isNotEmpty()) {
                                            password = bean.password
                                        }
                                        if (bean.privateKey.isNotEmpty()) {
                                            privateKey = bean.privateKey
                                            if (bean.privateKeyPassphrase.isNotEmpty()) {
                                                privateKeyPassphrase = bean.privateKeyPassphrase
                                            }
                                        }
                                        if (bean.hostKey.isNotEmpty()) {
                                            hostKey = bean.hostKey
                                        } else if (bean.skipHostKeyVerification) {
                                            skipHostKeyVerification = bean.skipHostKeyVerification
                                        }
                                        if (bean.keepaliveInterval > 0) {
                                            keepaliveInterval = bean.keepaliveInterval
                                        }
                                    })
                            } else if (bean is Hysteria2Bean) {
                                protocol = "hysteria2"
                                settings = LazyOutboundConfigurationObject(this,
                                    Hysteria2OutboundConfigurationObject().apply {
                                        servers = listOf(Hysteria2OutboundConfigurationObject.ServerObject().apply {
                                            address = bean.serverAddress
                                            port = bean.serverPorts.toHysteriaPort()
                                        })
                                    }
                                )
                                streamSettings = StreamSettingsObject().apply {
                                    network = "hysteria2"
                                    security = "tls"
                                    hy2Settings = Hysteria2Object().apply {
                                        use_udp_extension = true
                                        if (bean.chromeParrot) {
                                            // Chrome always advertise QUIC datagram support.
                                            // omitMaxDatagramFrameSize is in fact always disabled regardless of the value.
                                            // Do not set omitMaxDatagramFrameSize to avoid user confusion.
                                            chromeParrot = true
                                        } else if (DataStore.hysteria2OmitMaxDatagramFrameSize || bean.omitMaxDatagramFrameSize) {
                                            omitMaxDatagramFrameSize = true
                                        }
                                        if (bean.auth.isNotEmpty()) {
                                            password = bean.auth
                                        }
                                        congestion = Hysteria2Object.CongestionObject().apply {
                                            if (bean.downloadMbps > 0) {
                                                down_mbps = bean.downloadMbps
                                            }
                                            if (bean.uploadMbps > 0) {
                                                up_mbps = bean.uploadMbps
                                            }
                                            type = bean.congestionControl
                                            if (bean.congestionControl == "bbr") {
                                                bbrProfile = bean.bbrProfile
                                            }
                                        }
                                        if (bean.obfsType.isNotEmpty()) {
                                            obfs = Hysteria2Object.OBFSObject().apply {
                                                type = bean.obfsType
                                                password = bean.obfsPassword
                                                if (bean.obfsType == "gecko") {
                                                    if (bean.geckoMinPacketSize > 0) {
                                                        minPacketSize = bean.geckoMinPacketSize
                                                    }
                                                    if (bean.geckoMaxPacketSize > 0) {
                                                        maxPacketSize = bean.geckoMaxPacketSize
                                                    }
                                                }
                                            }
                                        }
                                        if (bean.serverPorts.isNotEmpty() && bean.serverPorts.isValidHysteriaMultiPort()) {
                                            hopPorts = bean.serverPorts
                                            if (bean.hopInterval > 0) {
                                                hopInterval = bean.hopInterval
                                            } else if (bean.hopIntervalMin > 0 || bean.hopIntervalMax > 0) {
                                                hopIntervalMin = bean.hopIntervalMin
                                                hopIntervalMax = bean.hopIntervalMax
                                            }
                                        }
                                    }
                                    tlsSettings = TLSObject().apply {
                                        if (bean.sni.isNotEmpty()) {
                                            serverName = bean.sni
                                        }
                                        if (bean.allowInsecure || DataStore.disableCertVerification) {
                                            allowInsecure = true
                                        }
                                        if (bean.pinnedPeerCertificateSha256.isNotEmpty()) {
                                            pinnedPeerCertificateSha256 = mutableListOf()
                                            bean.pinnedPeerCertificateSha256.listByLineOrComma().forEach {
                                                pinnedPeerCertificateSha256.add(it.replace(":", "").replace("-", ""))
                                            }
                                        }
                                        if (bean.pinnedPeerCertificatePublicKeySha256.isNotEmpty()) {
                                            pinnedPeerCertificatePublicKeySha256 = bean.pinnedPeerCertificatePublicKeySha256.listByLineOrComma()
                                        }
                                        if (bean.pinnedPeerCertificateChainSha256.isNotEmpty()) {
                                            pinnedPeerCertificateChainSha256 = bean.pinnedPeerCertificateChainSha256.listByLineOrComma()
                                        }
                                        if (bean.certificates.isNotEmpty() || bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                            certificates = mutableListOf()
                                            if (bean.certificates.isNotEmpty()) {
                                                disableSystemRoot = true
                                                certificates.add(TLSObject.CertificateObject().apply {
                                                    usage = "verify"
                                                    certificate = bean.certificates.lines()
                                                })
                                            }
                                            if (bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                                certificates.add(TLSObject.CertificateObject().apply {
                                                    usage = "encipherment"
                                                    certificate = bean.mtlsCertificate.lines()
                                                    key = bean.mtlsCertificatePrivateKey.lines()
                                                })
                                            }
                                        }
                                        if (bean.echEnabled) {
                                            ech = TLSObject.ECHObject().apply {
                                                enabled = bean.echEnabled
                                                if (bean.echConfigList.isNotEmpty()) {
                                                    config = bean.echConfigList
                                                } else if (bean.echQueryName.isNotEmpty()) {
                                                    queryDomain = bean.echQueryName
                                                }
                                            }
                                        }
                                        if (bean.serverNameToVerify.isNotEmpty()) {
                                            serverNameToVerify = bean.serverNameToVerify.listByLineOrComma()
                                        }
                                    }
                                }
                            } else if (bean is Tuic5Bean) {
                                protocol = "tuic"
                                settings = LazyOutboundConfigurationObject(this,
                                    V2RayConfig.TUICOutboundConfigurationObject().apply {
                                        address = bean.serverAddress
                                        port = bean.serverPort
                                        uuid = bean.uuid
                                        password = bean.password
                                        congestionControl = bean.congestionControl
                                        udpRelayMode = bean.udpRelayMode
                                        if (bean.zeroRTTHandshake) zeroRTTHandshake = bean.zeroRTTHandshake
                                        if (bean.singUDPOverStream && singUotEnabled) {
                                            udpOverStream = bean.singUDPOverStream
                                        }
                                    }
                                )
                                streamSettings = StreamSettingsObject().apply {
                                    security = "tls"
                                    tlsSettings = TLSObject().apply {
                                        if (bean.sni.isNotEmpty()) {
                                            serverName = bean.sni
                                        }
                                        if (bean.alpn.isNotEmpty()) {
                                            alpn = bean.alpn.listByLineOrComma()
                                        }
                                        if (bean.allowInsecure || DataStore.disableCertVerification) {
                                            allowInsecure = true
                                        }
                                        if (bean.certificates.isNotEmpty() || bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                            certificates = mutableListOf()
                                            if (bean.certificates.isNotEmpty()) {
                                                disableSystemRoot = true
                                                certificates.add(TLSObject.CertificateObject().apply {
                                                    usage = "verify"
                                                    certificate = bean.certificates.lines()
                                                })
                                            }
                                            if (bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                                certificates.add(TLSObject.CertificateObject().apply {
                                                    usage = "encipherment"
                                                    certificate = bean.mtlsCertificate.lines()
                                                    key = bean.mtlsCertificatePrivateKey.lines()
                                                })
                                            }
                                        }
                                        if (bean.pinnedPeerCertificateSha256.isNotEmpty()) {
                                            pinnedPeerCertificateSha256 = mutableListOf()
                                            bean.pinnedPeerCertificateSha256.listByLineOrComma().forEach {
                                                pinnedPeerCertificateSha256.add(it.replace(":", ""))
                                            }
                                        }
                                        if (bean.pinnedPeerCertificatePublicKeySha256.isNotEmpty()) {
                                            pinnedPeerCertificatePublicKeySha256 = bean.pinnedPeerCertificatePublicKeySha256.listByLineOrComma()
                                        }
                                        if (bean.pinnedPeerCertificateChainSha256.isNotEmpty()) {
                                            pinnedPeerCertificateChainSha256 = bean.pinnedPeerCertificateChainSha256.listByLineOrComma()
                                        }
                                        if (bean.echEnabled) {
                                            ech = TLSObject.ECHObject().apply {
                                                enabled = bean.echEnabled
                                                if (bean.echConfigList.isNotEmpty()) {
                                                    config = bean.echConfigList
                                                } else if (bean.echQueryName.isNotEmpty()) {
                                                    queryDomain = bean.echQueryName
                                                }
                                            }
                                        }
                                        if (bean.serverNameToVerify.isNotEmpty()) {
                                            serverNameToVerify = bean.serverNameToVerify.listByLineOrComma()
                                        }
                                        if (bean.disableSNI) {
                                            serverName = "127.0.0.1" // Golang syntax suger
                                            if (allowInsecure != true && serverNameToVerify.isNullOrEmpty()) {
                                                serverNameToVerify = listOf(bean.sni.ifEmpty { bean.serverAddress })
                                            }
                                        }
                                    }
                                }
                            } else if (bean is Http3Bean) {
                                protocol = "http3"
                                settings = LazyOutboundConfigurationObject(this,
                                    V2RayConfig.HTTP3OutboundConfigurationObject().apply {
                                        address = bean.serverAddress
                                        port = bean.serverPort
                                        if (bean.username.isNotEmpty()) username = bean.username
                                        if (bean.password.isNotEmpty()) password = bean.password
                                        if (bean.connectUDP) {
                                            connectUDP = true
                                            if (bean.uriTemplate.isNotEmpty()) {
                                                uriTemplate = bean.uriTemplate
                                            }
                                        }
                                    }
                                )
                                streamSettings = StreamSettingsObject().apply {
                                    security = "tls"
                                    tlsSettings = TLSObject().apply {
                                        if (bean.sni.isNotEmpty()) {
                                            serverName = bean.sni
                                        }
                                        if (bean.certificates.isNotEmpty() || bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                            certificates = mutableListOf()
                                            if (bean.certificates.isNotEmpty()) {
                                                disableSystemRoot = true
                                                certificates.add(TLSObject.CertificateObject().apply {
                                                    usage = "verify"
                                                    certificate = bean.certificates.lines()
                                                })
                                            }
                                            if (bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                                certificates.add(TLSObject.CertificateObject().apply {
                                                    usage = "encipherment"
                                                    certificate = bean.mtlsCertificate.lines()
                                                    key = bean.mtlsCertificatePrivateKey.lines()
                                                })
                                            }
                                        }
                                        if (bean.pinnedPeerCertificateSha256.isNotEmpty()) {
                                            pinnedPeerCertificateSha256 = mutableListOf()
                                            bean.pinnedPeerCertificateSha256.listByLineOrComma().forEach {
                                                pinnedPeerCertificateSha256.add(it.replace(":", ""))
                                            }
                                        }
                                        if (bean.pinnedPeerCertificatePublicKeySha256.isNotEmpty()) {
                                            pinnedPeerCertificatePublicKeySha256 = bean.pinnedPeerCertificatePublicKeySha256.listByLineOrComma()
                                        }
                                        if (bean.pinnedPeerCertificateChainSha256.isNotEmpty()) {
                                            pinnedPeerCertificateChainSha256 = bean.pinnedPeerCertificateChainSha256.listByLineOrComma()
                                        }
                                        if (bean.allowInsecure || DataStore.disableCertVerification) {
                                            allowInsecure = true
                                        }
                                        if (bean.echEnabled) {
                                            ech = TLSObject.ECHObject().apply {
                                                enabled = bean.echEnabled
                                                if (bean.echConfigList.isNotEmpty()) {
                                                    config = bean.echConfigList
                                                } else if (bean.echQueryName.isNotEmpty()) {
                                                    queryDomain = bean.echQueryName
                                                }
                                            }
                                        }
                                        if (bean.serverNameToVerify.isNotEmpty()) {
                                            serverNameToVerify = bean.serverNameToVerify.listByLineOrComma()
                                        }
                                    }
                                }
                            } else if (bean is AnyTLSBean) {
                                protocol = "anytls"
                                settings = LazyOutboundConfigurationObject(this,
                                    V2RayConfig.AnyTLSOutboundConfigurationObject().apply {
                                        address = bean.serverAddress
                                        port = bean.serverPort
                                        if (bean.password.isNotEmpty()) password = bean.password
                                        idleSessionCheckInterval = bean.idleSessionCheckInterval
                                        idleSessionTimeout = bean.idleSessionTimeout
                                        minIdleSession = bean.minIdleSession
                                        if (bean.disableReuse) disableReuse = bean.disableReuse
                                    }
                                )
                                streamSettings = StreamSettingsObject().apply {
                                    if (bean.security.isNotEmpty()) {
                                        security = bean.security
                                    }
                                    when (security) {
                                        "tls" -> {
                                            tlsSettings = TLSObject().apply {
                                                if (bean.sni.isNotEmpty()) {
                                                    serverName = bean.sni
                                                }
                                                if (bean.alpn.isNotEmpty()) {
                                                    alpn = bean.alpn.listByLineOrComma()
                                                }
                                                if (bean.certificates.isNotEmpty() || bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                                    certificates = mutableListOf()
                                                    if (bean.certificates.isNotEmpty()) {
                                                        disableSystemRoot = true
                                                        certificates.add(TLSObject.CertificateObject().apply {
                                                            usage = "verify"
                                                            certificate = bean.certificates.lines()
                                                        })
                                                    }
                                                    if (bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                                        certificates.add(TLSObject.CertificateObject().apply {
                                                            usage = "encipherment"
                                                            certificate = bean.mtlsCertificate.lines()
                                                            key = bean.mtlsCertificatePrivateKey.lines()
                                                        })
                                                    }
                                                }
                                                if (bean.pinnedPeerCertificateSha256.isNotEmpty()) {
                                                    pinnedPeerCertificateSha256 = mutableListOf()
                                                    bean.pinnedPeerCertificateSha256.listByLineOrComma().forEach {
                                                        pinnedPeerCertificateSha256.add(it.replace(":", ""))
                                                    }
                                                }
                                                if (bean.pinnedPeerCertificatePublicKeySha256.isNotEmpty()) {
                                                    pinnedPeerCertificatePublicKeySha256 = bean.pinnedPeerCertificatePublicKeySha256.listByLineOrComma()
                                                }
                                                if (bean.pinnedPeerCertificateChainSha256.isNotEmpty()) {
                                                    pinnedPeerCertificateChainSha256 = bean.pinnedPeerCertificateChainSha256.listByLineOrComma()
                                                }
                                                if (bean.allowInsecure || DataStore.disableCertVerification) {
                                                    allowInsecure = true
                                                }
                                                if (bean.utlsFingerprint.isNotEmpty()) {
                                                    fingerprint = bean.utlsFingerprint
                                                }
                                                if (bean.echEnabled) {
                                                    ech = TLSObject.ECHObject().apply {
                                                        enabled = bean.echEnabled
                                                        if (bean.echConfigList.isNotEmpty()) {
                                                            config = bean.echConfigList
                                                        } else if (bean.echQueryName.isNotEmpty()) {
                                                            queryDomain = bean.echQueryName
                                                        }
                                                    }
                                                }
                                                if (bean.serverNameToVerify.isNotEmpty()) {
                                                    serverNameToVerify = bean.serverNameToVerify.listByLineOrComma()
                                                }
                                            }
                                        }
                                        "reality" -> {
                                            realitySettings = RealityObject().apply {
                                                if (bean.sni.isNotEmpty()) {
                                                    serverName = bean.sni
                                                }
                                                if (bean.realityPublicKey.isNotEmpty()) {
                                                    publicKey = bean.realityPublicKey
                                                }
                                                if (bean.realityShortId.isNotEmpty()) {
                                                    shortId = bean.realityShortId
                                                }
                                                if (bean.utlsFingerprint.isNotEmpty()) {
                                                    fingerprint = bean.utlsFingerprint
                                                }
                                                if (DataStore.realityDisableX25519Mlkem768 || bean.realityDisableX25519Mlkem768 && !forExport) {
                                                    disableX25519MLKEM768 = true
                                                }
                                            }
                                        }
                                    }
                                    val nodeDisorder = bean.fragmentDisorder
                                    // NextClave hotfix-12: per-node byte-length fragmentation
                                    // (fm/finalmask) — same as the main path above; the url-test
                                    // config must fragment exactly like the real one.
                                    // hotfix-12a: fm is only ever parsed into StandardV2RayBean
                                    // subclasses (V2RayFmt / V2RayJSONParser), but this block
                                    // runs for every TLS bean where bean is the base AnyTLSBean
                                    // (which has fragmentDisorder but not the fm fields) — narrow
                                    // the receiver instead of moving fm fields onto the base.
                                    val sV2Bean = bean as? StandardV2RayBean
                                    val nodeLengths = sV2Bean?.fragmentLengths?.trim().orEmpty()
                                    val nodeDelays = sV2Bean?.fragmentDelays?.trim().orEmpty()
                                    val nodeFragment = nodeLengths.isNotEmpty()
                                    if (DataStore.enableFragment || nodeDisorder || nodeFragment) {
                                        sockopt = StreamSettingsObject.SockoptObject().apply {
                                            tlsFragmentation = StreamSettingsObject.SockoptObject.TLSFragmentationObject().apply {
                                                if (nodeFragment) {
                                                    // fm "tlshello": each fragment becomes its own
                                                    // TLS record, written as a separate TCP segment
                                                    tlsRecordFragmentation = true
                                                    tcpSegmentation = true
                                                    lengths = nodeLengths.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                                    if (nodeDelays.isNotEmpty()) {
                                                        delays = nodeDelays.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                                    }
                                                } else if (DataStore.enableFragment) {
                                                    when (DataStore.fragmentMethod) {
                                                        TLS_FRAGMENTATION_METHOD.TLS_RECORD_FRAGMENTATION -> {
                                                            tlsRecordFragmentation = true
                                                        }
                                                        TLS_FRAGMENTATION_METHOD.TCP_SEGMENTATION -> {
                                                            tcpSegmentation = true
                                                        }
                                                        TLS_FRAGMENTATION_METHOD.TLS_RECORD_FRAGMENTATION_AND_TCP_SEGMENTATION -> {
                                                            tlsRecordFragmentation = true
                                                            tcpSegmentation = true
                                                        }
                                                    }
                                                } else {
                                                    // node-level disorder without global fragmentation:
                                                    // NoDPI-style default (records + segmentation)
                                                    tlsRecordFragmentation = true
                                                    tcpSegmentation = true
                                                }
                                                if (nodeDisorder || (DataStore.enableFragment && DataStore.fragmentDisorder)) {
                                                    disorder = true
                                                    ttl = when {
                                                        nodeDisorder && bean.fragmentTtl > 0 -> bean.fragmentTtl
                                                        DataStore.enableFragment && DataStore.fragmentDisorder && DataStore.fragmentTtl > 0 -> DataStore.fragmentTtl
                                                        else -> 1
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else if (bean is JuicityBean) {
                                protocol = "juicity"
                                settings = LazyOutboundConfigurationObject(this, V2RayConfig.JuicityOutboundConfigurationObject().apply {
                                    address = bean.serverAddress
                                    port = bean.serverPort
                                    uuid = bean.uuid
                                    password = bean.password
                                })
                                streamSettings = StreamSettingsObject().apply {
                                    security = "tls"
                                    tlsSettings = TLSObject().apply {
                                        if (bean.sni.isNotEmpty()) {
                                            serverName = bean.sni
                                        }
                                        if (bean.allowInsecure || DataStore.disableCertVerification) {
                                            allowInsecure = true
                                        }
                                        if (bean.pinnedPeerCertificateSha256.isNotEmpty()) {
                                            pinnedPeerCertificateSha256 = mutableListOf()
                                            bean.pinnedPeerCertificateSha256.listByLineOrComma().forEach {
                                                pinnedPeerCertificateSha256.add(it.replace(":", ""))
                                            }
                                        }
                                        if (bean.pinnedPeerCertificatePublicKeySha256.isNotEmpty()) {
                                            pinnedPeerCertificatePublicKeySha256 = bean.pinnedPeerCertificatePublicKeySha256.listByLineOrComma()
                                        }
                                        if (bean.pinnedPeerCertificateChainSha256.isNotEmpty()) {
                                            pinnedPeerCertificateChainSha256 = mutableListOf()
                                            bean.pinnedPeerCertificateChainSha256.listByLineOrComma().forEach {
                                                pinnedPeerCertificateChainSha256.add(
                                                    when {
                                                        it.length == 64 -> {
                                                            Base64.encode(bean.pinnedPeerCertificateChainSha256.hexToByteArray())
                                                        }
                                                        it.contains("-") || it.contains("_") -> {
                                                            Base64.encode(Base64.UrlSafe.decode(bean.pinnedPeerCertificateChainSha256))
                                                        }
                                                        else -> {
                                                            Base64.encode(Base64.decode(bean.pinnedPeerCertificateChainSha256))
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                        if (bean.certificates.isNotEmpty() || bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                            certificates = mutableListOf()
                                            if (bean.certificates.isNotEmpty()) {
                                                disableSystemRoot = true
                                                certificates.add(
                                                    TLSObject.CertificateObject().apply {
                                                        usage = "verify"
                                                        certificate = bean.certificates.lines()
                                                    })
                                            }
                                            if (bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                                certificates.add(TLSObject.CertificateObject().apply {
                                                    usage = "encipherment"
                                                    certificate = bean.mtlsCertificate.lines()
                                                    key = bean.mtlsCertificatePrivateKey.lines()
                                                })
                                            }
                                        }
                                        if (bean.echEnabled) {
                                            ech = TLSObject.ECHObject().apply {
                                                enabled = bean.echEnabled
                                                if (bean.echConfigList.isNotEmpty()) {
                                                    config = bean.echConfigList
                                                } else if (bean.echQueryName.isNotEmpty()) {
                                                    queryDomain = bean.echQueryName
                                                }
                                            }
                                        }
                                        if (bean.serverNameToVerify.isNotEmpty()) {
                                            serverNameToVerify = bean.serverNameToVerify.listByLineOrComma()
                                        }
                                    }
                                }
                            } else if (bean is SnellBean) {
                                protocol = "snell"
                                settings = LazyOutboundConfigurationObject(this, V2RayConfig.SnellOutboundConfigurationObject().apply {
                                    address = bean.serverAddress
                                    port = bean.serverPort
                                    psk = bean.psk
                                    version = bean.version
                                    reuse = bean.reuse
                                    if (version == SnellBean.VERSION_4) {
                                        obfsMode = bean.obfsMode
                                        if ((bean.obfsMode == SnellBean.OBFS_HTTP || bean.obfsMode == SnellBean.OBFS_TLS) && bean.obfsHost.isNotEmpty()) {
                                            obfsHost = bean.obfsHost
                                        }
                                        if (bean.obfsMode == SnellBean.OBFS_HTTP && bean.obfsURI.isNotEmpty()) {
                                            obfsURI = bean.obfsURI
                                        }
                                    }
                                    if (version == SnellBean.VERSION_6) {
                                        mode = bean.mode
                                    }
                                    if (DataStore.singSnellUserKey && bean.userKey.isNotEmpty()) {
                                        userKey = bean.userKey
                                    }
                                })
                            } else if (bean is MieruBean) {
                                protocol = "mieru"
                                settings = LazyOutboundConfigurationObject(this,
                                    V2RayConfig.MieruOutboundConfigurationObject().apply {
                                        address = bean.serverAddress
                                        if (bean.portRange.isNotEmpty()) {
                                            portRange = bean.portRange.listByLineOrComma()
                                        } else {
                                            port = bean.serverPort
                                        }
                                        username = bean.username
                                        password = bean.password
                                        when (bean.protocol) {
                                            MieruBean.PROTOCOL_TCP -> protocol = "tcp"
                                            MieruBean.PROTOCOL_UDP -> protocol = "udp"
                                        }
                                        when (bean.multiplexingLevel) {
                                            MieruBean.MULTIPLEXING_DEFAULT -> multiplexing = "default"
                                            MieruBean.MULTIPLEXING_OFF -> multiplexing = "off"
                                            MieruBean.MULTIPLEXING_LOW -> multiplexing = "low"
                                            MieruBean.MULTIPLEXING_MIDDLE -> multiplexing = "middle"
                                            MieruBean.MULTIPLEXING_HIGH -> multiplexing = "high"
                                        }
                                        when (bean.handshakeMode) {
                                            MieruBean.HANDSHAKE_DEFAULT -> handshakeMode = "default"
                                            MieruBean.HANDSHAKE_STANDARD -> handshakeMode = "standard"
                                            MieruBean.HANDSHAKE_NO_WAIT -> handshakeMode = "nowait"
                                        }
                                        if (bean.trafficPattern.isNotEmpty()) {
                                            trafficPattern = bean.trafficPattern
                                        }
                                    }
                                )
                            } else if (bean is TrustTunnelBean) {
                                protocol = "trusttunnel"
                                settings = LazyOutboundConfigurationObject(this,
                                    V2RayConfig.TrustTunnelOutboundConfigurationObject().apply {
                                        address = bean.serverAddress
                                        port = bean.serverPort
                                        if (bean.username.isNotEmpty()) username = bean.username
                                        if (bean.password.isNotEmpty()) password = bean.password
                                        when (bean.protocol) {
                                            "https" -> {}
                                            "quic" -> http3 = true
                                            else -> error("invalid")
                                        }
                                    }
                                )
                                streamSettings = StreamSettingsObject().apply {
                                    security = "tls"
                                    tlsSettings = TLSObject().apply {
                                        if (bean.sni.isNotEmpty()) {
                                            serverName = bean.sni
                                        }
                                        if (bean.certificate.isNotEmpty() || bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                            certificates = mutableListOf()
                                            if (bean.certificate.isNotEmpty()) {
                                                disableSystemRoot = true
                                                certificates.add(TLSObject.CertificateObject().apply {
                                                    usage = "verify"
                                                    certificate = bean.certificate.lines()
                                                })
                                            }
                                            if (bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                                certificates.add(TLSObject.CertificateObject().apply {
                                                    usage = "encipherment"
                                                    certificate = bean.mtlsCertificate.lines()
                                                    key = bean.mtlsCertificatePrivateKey.lines()
                                                })
                                            }
                                        }
                                        if (bean.pinnedPeerCertificateSha256.isNotEmpty()) {
                                            pinnedPeerCertificateSha256 = mutableListOf()
                                            bean.pinnedPeerCertificateSha256.listByLineOrComma().forEach {
                                                pinnedPeerCertificateSha256.add(it.replace(":", ""))
                                            }
                                        }
                                        if (bean.pinnedPeerCertificatePublicKeySha256.isNotEmpty()) {
                                            pinnedPeerCertificatePublicKeySha256 = bean.pinnedPeerCertificatePublicKeySha256.listByLineOrComma()
                                        }
                                        if (bean.pinnedPeerCertificateChainSha256.isNotEmpty()) {
                                            pinnedPeerCertificateChainSha256 = bean.pinnedPeerCertificateChainSha256.listByLineOrComma()
                                        }
                                        if (bean.allowInsecure || DataStore.disableCertVerification) {
                                            allowInsecure = true
                                        }
                                        if (bean.protocol == "https" && bean.utlsFingerprint.isNotEmpty()) {
                                            fingerprint = bean.utlsFingerprint
                                        }
                                        if (bean.echEnabled) {
                                            ech = TLSObject.ECHObject().apply {
                                                enabled = bean.echEnabled
                                                if (bean.echConfigList.isNotEmpty()) {
                                                    config = bean.echConfigList
                                                } else if (bean.echQueryName.isNotEmpty()) {
                                                    queryDomain = bean.echQueryName
                                                }
                                            }
                                        }
                                        if (bean.serverNameToVerify.isNotEmpty()) {
                                            serverNameToVerify = bean.serverNameToVerify.listByLineOrComma()
                                        }
                                    }
                                    if (bean.protocol == "https" && DataStore.enableFragment) {
                                        sockopt = StreamSettingsObject.SockoptObject().apply {
                                            tlsFragmentation = StreamSettingsObject.SockoptObject.TLSFragmentationObject().apply {
                                                when (DataStore.fragmentMethod) {
                                                    TLS_FRAGMENTATION_METHOD.TLS_RECORD_FRAGMENTATION -> {
                                                        tlsRecordFragmentation = true
                                                    }
                                                    TLS_FRAGMENTATION_METHOD.TCP_SEGMENTATION -> {
                                                        tcpSegmentation = true
                                                    }
                                                    TLS_FRAGMENTATION_METHOD.TLS_RECORD_FRAGMENTATION_AND_TCP_SEGMENTATION -> {
                                                        tlsRecordFragmentation = true
                                                        tcpSegmentation = true
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else if (bean is ShadowQUICBean) {
                                protocol = "shadowquic"
                                settings = LazyOutboundConfigurationObject(this, V2RayConfig.ShadowQUICOutboundConfigurationObject().apply {
                                    address = bean.serverAddress
                                    port = bean.serverPort
                                    username = bean.username
                                    password = bean.password
                                    congestionControl = bean.congestionControl
                                    udpOverStream = udpOverStream
                                    zeroRTTHandshake = zeroRTTHandshake
                                    if (bean.sni.isNotEmpty()) {
                                        serverName = bean.sni
                                    }
                                    if (bean.alpn.listByLineOrComma().isNotEmpty()) {
                                        alpn = bean.alpn.listByLineOrComma()
                                    }
                                })
                            } else if (bean is MASQUEBean) {
                                protocol = "masque"
                                settings = LazyOutboundConfigurationObject(this,
                                    V2RayConfig.MASQUEOutboundConfigurationObject().apply {
                                        address = bean.serverAddress
                                        port = bean.serverPort
                                        if (bean.username.isNotEmpty()) username = bean.username
                                        if (bean.password.isNotEmpty()) password = bean.password
                                        if (bean.uriTemplate.isNotEmpty()) uriTemplate = bean.uriTemplate
                                        if (bean.http3) http3 = true
                                        if (bean.mtu != 0) mtu = bean.mtu
                                        // NextClave (NC_MASQUE): WARP registration tunnel addresses
                                        if (bean.localAddress.isNotEmpty()) {
                                            localAddress = bean.localAddress.listByLineOrComma()
                                        }
                                    }
                                )
                                if (bean.security == "tls") {
                                    streamSettings = StreamSettingsObject().apply {
                                        security = "tls"
                                        tlsSettings = TLSObject().apply {
                                            if (bean.sni.isNotEmpty()) {
                                                serverName = bean.sni
                                            }
                                            if (bean.certificates.isNotEmpty() || bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                                certificates = mutableListOf()
                                                if (bean.certificates.isNotEmpty()) {
                                                    disableSystemRoot = true
                                                    certificates.add(TLSObject.CertificateObject().apply {
                                                        usage = "verify"
                                                        certificate = bean.certificates.lines()
                                                    })
                                                }
                                                if (bean.mtlsCertificate.isNotEmpty() || bean.mtlsCertificatePrivateKey.isNotEmpty()) {
                                                    certificates.add(TLSObject.CertificateObject().apply {
                                                        usage = "encipherment"
                                                        certificate = bean.mtlsCertificate.lines()
                                                        key = bean.mtlsCertificatePrivateKey.lines()
                                                    })
                                                }
                                            }
                                            if (bean.pinnedPeerCertificateSha256.isNotEmpty()) {
                                                pinnedPeerCertificateSha256 = mutableListOf()
                                                bean.pinnedPeerCertificateSha256.listByLineOrComma().forEach {
                                                    pinnedPeerCertificateSha256.add(it.replace(":", ""))
                                                }
                                            }
                                            if (bean.pinnedPeerCertificatePublicKeySha256.isNotEmpty()) {
                                                pinnedPeerCertificatePublicKeySha256 = bean.pinnedPeerCertificatePublicKeySha256.listByLineOrComma()
                                            }
                                            if (bean.pinnedPeerCertificateChainSha256.isNotEmpty()) {
                                                pinnedPeerCertificateChainSha256 = bean.pinnedPeerCertificateChainSha256.listByLineOrComma()
                                            }
                                            if (bean.allowInsecure) {
                                                allowInsecure = true
                                            }
                                            if (!bean.http3 && bean.utlsFingerprint.isNotEmpty()) {
                                                fingerprint = bean.utlsFingerprint
                                            }
                                            if (bean.echEnabled) {
                                                ech = TLSObject.ECHObject().apply {
                                                    enabled = bean.echEnabled
                                                    if (bean.echConfigList.isNotEmpty()) {
                                                        config = bean.echConfigList
                                                    } else if (bean.echQueryName.isNotEmpty()) {
                                                        queryDomain = bean.echQueryName
                                                    }
                                                }
                                            }
                                            if (bean.serverNameToVerify.isNotEmpty()) {
                                                serverNameToVerify = bean.serverNameToVerify.listByLineOrComma()
                                            }
                                        }
                                        if (!bean.http3 && DataStore.enableFragment) {
                                            sockopt = StreamSettingsObject.SockoptObject().apply {
                                                tlsFragmentation = StreamSettingsObject.SockoptObject.TLSFragmentationObject().apply {
                                                    when (DataStore.fragmentMethod) {
                                                        TLS_FRAGMENTATION_METHOD.TLS_RECORD_FRAGMENTATION -> {
                                                            tlsRecordFragmentation = true
                                                        }
                                                        TLS_FRAGMENTATION_METHOD.TCP_SEGMENTATION -> {
                                                            tcpSegmentation = true
                                                        }
                                                        TLS_FRAGMENTATION_METHOD.TLS_RECORD_FRAGMENTATION_AND_TCP_SEGMENTATION -> {
                                                            tlsRecordFragmentation = true
                                                            tcpSegmentation = true
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            // NextClave (NC_XDRIVE): the XDRIVE transport runs
                            // VLESS Encryption over Mux only, so mux is forced on.
                            if (bean is StandardV2RayBean && (bean.mux || bean.type == "xdrive")) {
                                mux = OutboundObject.MuxObject().apply {
                                    enabled = true
                                    concurrency = bean.muxConcurrency
                                    when (bean.muxPacketEncoding) {
                                        "packet" -> {
                                            packetEncoding = "packet"
                                        }
                                        "xudp" -> {
                                            packetEncoding = "xudp"
                                        }
                                    }
                                }
                            }
                            if ((bean is ShadowsocksBean || bean is TrojanBean || bean is VMessBean || bean is VLESSBean)
                                && bean.singMux && singMuxEnabled) {
                                smux = OutboundObject.SmuxObject().apply {
                                    enabled = bean.singMux
                                    protocol = bean.singMuxProtocol
                                    if (bean.singMuxMaxConnections > 0) {
                                        maxConnections = bean.singMuxMaxConnections
                                    }
                                    if (bean.singMuxMinStreams > 0) {
                                        minStreams = bean.singMuxMinStreams
                                    }
                                    if (bean.singMuxMaxStreams > 0) {
                                        maxStreams = bean.singMuxMaxStreams
                                    }
                                    if (bean.singMuxPadding) {
                                        padding = bean.singMuxPadding
                                    }
                                }
                            }
                        }
                    }

                    if (currentDomainStrategy != "AsIs") {
                        currentOutbound.domainStrategy = currentDomainStrategy
                    }

                    if (!forTest && !(currentOutbound.domainStrategy == null && DataStore.outboundDomainStrategyForServer == "AsIs")
                        && !(currentOutbound.domainStrategy == "AsIs" && DataStore.outboundDomainStrategyForServer == "AsIs")
                        && currentOutbound.domainStrategy != DataStore.outboundDomainStrategyForServer) {
                        currentOutbound.dialDomainStrategy = DataStore.outboundDomainStrategyForServer
                    }

                    if (bean is ConfigBean && bean.type == "v2ray_outbound") {
                        currentOutbound = gson.fromJson(bean.content, OutboundObject::class.java).apply { init() }
                    }

                    currentOutbound.tag = tagIn

                }

                if (!isBalancer && index > 0) {
                    if (!pastExternal) {
                        pastOutbound.proxySettings = OutboundObject.ProxySettingsObject().apply {
                            tag = tagIn
                            transportLayer = true
                        }
                    } else {
                        routing.rules.add(RoutingObject.RuleObject().apply {
                            type = "field"
                            inboundTag = listOf(pastInboundTag)
                            outboundTag = tagIn
                        })
                    }
                }

                if (proxyEntity.needExternal() && !isBalancer && index != profileList.lastIndex) {
                    val mappingPort = mkPort()
                    bean.finalAddress = LOCALHOST
                    bean.finalPort = mappingPort

                    inbounds.add(InboundObject().apply {
                        listen = LOCALHOST
                        port = mappingPort
                        tag = "$tagOutbound-mapping-${proxyEntity.id}"
                        protocol = "dokodemo-door"
                        settings = LazyInboundConfigurationObject(this,
                            DokodemoDoorInboundConfigurationObject().apply {
                                address = bean.serverAddress
                                network = bean.network()
                                port = bean.serverPort
                                if (!forExport && DataStore.interruptReusedConnections && proxyEntity.naiveBean != null) {
                                    interruptConnections = true
                                }
                            })
                        pastInboundTag = tag
                    })
                } else if (proxyEntity.needExternal()) {
                    if (DataStore.pluginNoPortForwarding) {
                        bean.finalAddress = bean.serverAddress
                        bean.finalPort = bean.serverPort
                    } else {
                        val mappingPort = mkPort()
                        bean.finalAddress = LOCALHOST
                        bean.finalPort = mappingPort

                        inbounds.add(InboundObject().apply {
                            listen = LOCALHOST
                            port = mappingPort
                            tag = "$tagOutbound-mapping-${proxyEntity.id}"
                            protocol = "dokodemo-door"
                            settings = LazyInboundConfigurationObject(this,
                                DokodemoDoorInboundConfigurationObject().apply {
                                    address = bean.serverAddress
                                    network = bean.network()
                                    port = bean.serverPort
                                    if (!forExport && DataStore.interruptReusedConnections && proxyEntity.naiveBean != null) {
                                        interruptConnections = true
                                    }
                                })
                            routing.rules.add(RoutingObject.RuleObject().apply {
                                type = "field"
                                inboundTag = listOf(tag)
                                outboundTag = TAG_DIRECT
                            })
                        })
                        hasTagDirect = true
                    }
                }

                if (!needGlobal) {
                    outbounds.add(currentOutbound)
                    chainOutbounds.add(currentOutbound)
                    pastExternal = proxyEntity.needExternal()
                    pastOutbound = currentOutbound
                }

            }

            if (isBalancer) {
                val balancerBean = balancer()!!

                // NextClave: front/landing proxies are applied PER GROUP now.
                // A TYPE_GROUP balancer may aggregate several subscriptions;
                // members of each group get that group's own landing/front
                // proxy (when the corresponding switch is enabled), while
                // members of groups without one stay plain outbounds. For a
                // single-group balancer the behavior is exactly the same as
                // before. Side fix: when both switches are enabled, the chain
                // is [landing] + member + [front] — the old code rebuilt the
                // front chains from the raw member list and silently dropped
                // the landing hop in that case.
                // NextClave v35: members rebuilt by the per-group front/landing
                // pass (which now also integrates per-profile via hops); the
                // via fallback after the pass skips them.
                val handled = HashSet<Long>()
                if (balancerBean.type == BalancerBean.TYPE_GROUP &&
                    (balancerBean.useLandingProxy == true || balancerBean.useFrontProxy == true)
                ) {
                    val membersByGroup = balancerBean.resolveBalancerMembersByGroup()
                        // NextClave: mirror resolveChain()'s `item.id == id`
                        // exclusion — a balancer created inside one of its own
                        // aggregated groups must not become a member of itself.
                        .mapValues { (_, groupMembers) ->
                            groupMembers.filter { it.id != proxy.id }
                        }
                    val hasChains = membersByGroup.any { (groupId, _) ->
                        val group = SagerDatabase.groupDao.getById(groupId)
                        group != null && (
                                (balancerBean.useLandingProxy == true && group.landingProxy > 0L) ||
                                        (balancerBean.useFrontProxy == true && group.frontProxy > 0L)
                                )
                    }
                    if (hasChains) {
                        chainOutbounds.clear()

                        for ((groupId, members) in membersByGroup) {
                            val group = SagerDatabase.groupDao.getById(groupId)

                            // Landing proxy of THIS group (entry hop), validated like before
                            val landingProxyList = if (balancerBean.useLandingProxy == true &&
                                group != null && group.landingProxy > 0L
                            ) {
                                val landingProxyEntity = SagerDatabase.proxyDao.getById(group.landingProxy)
                                if (landingProxyEntity != null) {
                                    when (landingProxyEntity.type) {
                                        ProxyEntity.TYPE_BALANCER -> error("balancer can not be the landing proxy")
                                        ProxyEntity.TYPE_CONFIG -> if (landingProxyEntity.configBean!!.type == "v2ray")
                                            error("custom config can not be the landing proxy")
                                    }
                                    if (!landingProxyEntity.requireBean().canMapping()) {
                                        error("${landingProxyEntity.displayName()} can be the front proxy only and can not be the landing proxy")
                                    }
                                    when (landingProxyEntity.type) {
                                        ProxyEntity.TYPE_CHAIN -> landingProxyEntity.resolveChainRecursively()
                                        else -> mutableListOf(landingProxyEntity)
                                    }
                                } else null
                            } else null

                            // Front proxy of THIS group (exit hop), validated like before
                            val frontProxyList = if (balancerBean.useFrontProxy == true &&
                                group != null && group.frontProxy > 0L
                            ) {
                                val frontProxyEntity = SagerDatabase.proxyDao.getById(group.frontProxy)
                                if (frontProxyEntity != null) {
                                    when (frontProxyEntity.type) {
                                        ProxyEntity.TYPE_BALANCER -> error("balancer can not be the front proxy")
                                        ProxyEntity.TYPE_CONFIG -> if (frontProxyEntity.configBean!!.type == "v2ray")
                                            error("custom config can not be the front proxy")
                                    }
                                    when (frontProxyEntity.type) {
                                        ProxyEntity.TYPE_CHAIN -> frontProxyEntity.resolveChainRecursively()
                                        else -> mutableListOf(frontProxyEntity)
                                    }
                                } else null
                            } else null

                            for (mainProxy in members) {
                                handled.add(mainProxy.id)
                                val ncViaHops = ncViaEntryHops(mainProxy)
                                if (landingProxyList == null && frontProxyList == null && ncViaHops == null) {
                                    // this group has no front/landing proxy and
                                    // the member dials directly — keep the plain
                                    // outbound built in the main loop
                                    outbounds.findLast { it.tag == "$TAG_AGENT-global-${mainProxy.id}" }?.let {
                                        chainOutbounds.add(it)
                                    }
                                    continue
                                }

                                // Build chain: [landing] + member + [via] + [front]
                                val chainList = mutableListOf<ProxyEntity>()
                                landingProxyList?.let { chainList.addAll(it) }
                                chainList.add(mainProxy)
                                ncViaHops?.let { chainList.addAll(it) }
                                frontProxyList?.let { chainList.addAll(it) }

                                val chainTag = buildChain(
                                    "$tagOutbound-chain-${mainProxy.id}",
                                    chainList,
                                    false, // not a balancer
                                    { null }
                                )

                                // Find the outbound of this chain and add it to chainOutbounds
                                val chainFirstOutbound = outbounds.findLast { it.tag == chainTag }
                                if (chainFirstOutbound != null) {
                                    chainOutbounds.add(chainFirstOutbound)
                                }
                            }
                        }

                        // members that slipped through (e.g. their group was
                        // deleted in between): keep their plain outbound so the
                        // balancer selector never shrinks unexpectedly
                        for (mainProxy in profileList) {
                            if (mainProxy.id !in handled) {
                                outbounds.findLast { it.tag == "$TAG_AGENT-global-${mainProxy.id}" }?.let {
                                    chainOutbounds.add(it)
                                }
                            }
                        }
                    }
                }

                // NextClave v35: via members that the per-group front/landing
                // pass above did not rebuild — TYPE_LIST balancers, TYPE_GROUP
                // balancers without front/landing switches (or with no group
                // carrying front/landing proxies at all), and members of groups
                // that vanished in between. The per-group pass marks everything
                // it touched in `handled`, so everything reaching this loop
                // still dials directly with its via silently ignored. Rebuild
                // each of them as a [member + via] sub-chain and swap the plain
                // global entry in chainOutbounds for the sub-chain exit: the
                // selector and the observatory now probe the member through its
                // via. (When front/landing rebuilds ran, the plain entry was
                // re-added by the slipped-through loop above — the swap covers
                // that case too.)
                // The sub-chain reuses the "...-chain-<memberId>" tag format on
                // purpose: ProxyInstance.onUpdateObservatoryStatus /
                // sendInitStatuses parse observatory tags by "global-" /
                // "chain-" markers to attribute status and latency to the
                // member profile, and a dedicated marker would drop every
                // status update for via members. Safe against collisions: this
                // loop only touches members the per-group pass never rebuilt,
                // so no "...-chain-<memberId>" tag exists for them yet.
                for (mainProxy in profileList) {
                    if (mainProxy.id in handled) continue
                    val ncViaHops = ncViaEntryHops(mainProxy) ?: continue
                    val ncChainList = mutableListOf<ProxyEntity>()
                    ncChainList.add(mainProxy)
                    ncChainList.addAll(ncViaHops)
                    val ncChainTag = buildChain(
                        "$tagOutbound-chain-${mainProxy.id}",
                        ncChainList,
                        false, // not a balancer
                        { null }
                    )
                    val ncChainExit = outbounds.findLast { it.tag == ncChainTag } ?: continue
                    val ncIdx = chainOutbounds.indexOfFirst { it.tag == "$TAG_AGENT-global-${mainProxy.id}" }
                    if (ncIdx >= 0) {
                        chainOutbounds[ncIdx] = ncChainExit
                    } else {
                        chainOutbounds.add(ncChainExit)
                    }
                }

                val observatory = ObservatoryObject().apply {
                    probeURL = balancerBean.probeUrl.ifEmpty {
                        DataStore.connectionTestURL
                    }
                    if (balancerBean.probeInterval > 0) {
                        probeInterval = "${balancerBean.probeInterval}s"
                    }
                    // NextClave mem (fix30): sequential probes instead of one goroutine per node.
                    enableConcurrency = false
                    subjectSelector = HashSet(chainOutbounds.map { it.tag })
                }
                val observatoryItem = MultiObservatoryObject.MultiObservatoryItem().apply {
                    tag = "observer-$tagOutbound"
                    settings = mutableMapOf<String, Any>()
                    settings["probeURL"] = observatory.probeURL
                    settings["probeInterval"] = observatory.probeInterval
                    settings["enableConcurrency"] = observatory.enableConcurrency
                    settings["subjectSelector"] = observatory.subjectSelector
                }
                if (multiObservatory == null) multiObservatory = MultiObservatoryObject().apply {
                    observers = mutableListOf()
                }
                multiObservatory.observers.add(observatoryItem)

                if (routing.balancers == null) routing.balancers = ArrayList()
                routing.balancers.add(RoutingObject.BalancerObject().apply {
                    tag = "balancer-$tagOutbound"
                    selector = chainOutbounds.map { it.tag }
                    if (multiObservatory == null) {
                        multiObservatory = MultiObservatoryObject().apply {
                            observers = mutableListOf()
                        }
                    }
                    strategy = StrategyObject().apply {
                        type = balancerBean.strategy.takeIf { it.isNotEmpty() } ?: "random"
                        when (type) {
                            "leastPing", "leastLoad" -> {
                                settings = StrategyObject.strategyConfig().apply {
                                    observerTag = "observer-$tagOutbound"
                                }
                            }
                            else -> {
                                settings = StrategyObject.strategyConfig().apply {
                                    observerTag = "observer-$tagOutbound"
                                    aliveOnly = true
                                }
                            }
                        }
                    }
                })
                if (tagOutbound == TAG_AGENT) {
                    if (observatoryItem.settings["probeURL"] == DataStore.connectionTestURL) {
                        rootObserver = observatoryItem
                    }
                    // if all outbounds of a balancer are dead, the first (default) outbound will be used
                    rootBalancer = RoutingObject.RuleObject().apply {
                        type = "field"
                        network = "tcp,udp"
                        balancerTag = "balancer-$tagOutbound"
                    }
                }
            }

            return chainOutbound

        }

        val mainIsBalancer = proxy.balancerBean != null

        val tagProxy = buildChain(
            TAG_AGENT, proxies, mainIsBalancer
        ) { proxy.balancerBean }

        val balancerMap = mutableMapOf<Long, String>()
        val tagMap = mutableMapOf<Long, String>()
        extraProxies.forEach { [key, entities] ->
            val [id, balancer] = key
            val [isBalancer, balancerBean] = balancer
            tagMap[id] = buildChain("$TAG_AGENT-$id", entities, isBalancer, balancerBean::value)
            if (isBalancer) {
                balancerMap[id] = "balancer-$TAG_AGENT-$id"
            }
        }

        // NextClave v34: fork ("Развилка") — build the target node's outbound
        // (same scheme as custom rule outbounds) and add the exception rules
        // ABOVE the clash rules and the user's route rules: a fork is an
        // explicit per-profile decision, so it outranks everything else.
        fun buildForkRule(
            fDomains: String, fIp: String, fPort: String, fPackages: String,
            fNetwork: String, fOutboundTag: String,
        ): RoutingObject.RuleObject {
            return RoutingObject.RuleObject().apply {
                type = "field"
                if (fPackages.isNotBlank()) {
                    PackageCache.awaitLoadSync()
                    val uidList = mutableListOf<Int>()
                    fPackages.listByLineOrComma().forEach { entry ->
                        entry.toIntOrNull()?.let {
                            uidList.add(it)
                        } ?: PackageCache[entry]?.let {
                            uidList.add(it)
                        }
                    }
                    if (uidList.isNotEmpty()) uid = uidList
                }
                if (fDomains.isNotBlank()) {
                    domains = fDomains.listByLineOrComma()
                }
                if (fIp.isNotBlank()) {
                    ip = fIp.listByLineOrComma()
                }
                if (fPort.isNotBlank()) {
                    port = fPort.listByLineOrComma().joinToString(",")
                }
                if (fNetwork.isNotBlank()) {
                    network = fNetwork
                }
                outboundTag = fOutboundTag
            }
        }

        if (ncForkEnabled) {
            // "direct" slot — everything matched goes around the VPN path
            if (proxy.forkDirectDomains.isNotBlank() || proxy.forkDirectIp.isNotBlank()
                || proxy.forkDirectPort.isNotBlank() || proxy.forkDirectPackages.isNotBlank()
            ) {
                routing.rules.add(
                    buildForkRule(
                        proxy.forkDirectDomains, proxy.forkDirectIp,
                        proxy.forkDirectPort, proxy.forkDirectPackages,
                        proxy.forkDirectNetwork, TAG_BYPASS,
                    )
                )
            }
            // "node" slot — matched traffic is rebuilt through another profile
            val forkTargetId = proxy.forkNodeTarget
            if (forkTargetId > 0L && forkTargetId != proxy.id
                && (proxy.forkNodeDomains.isNotBlank() || proxy.forkNodeIp.isNotBlank()
                    || proxy.forkNodePort.isNotBlank() || proxy.forkNodePackages.isNotBlank())
            ) {
                val targetEntity = try {
                    SagerDatabase.proxyDao.getById(forkTargetId)
                } catch (e: Exception) {
                    null
                }
                if (targetEntity != null && targetEntity.type != ProxyEntity.TYPE_BALANCER
                    && !(targetEntity.type == ProxyEntity.TYPE_CONFIG
                            && targetEntity.configBean?.type == "v2ray")
                ) {
                    if (!tagMap.containsKey(forkTargetId)) {
                        tagMap[forkTargetId] = buildChain(
                            "$TAG_AGENT-$forkTargetId", targetEntity.resolveChain(), false
                        ) { null }
                    }
                    routing.rules.add(
                        buildForkRule(
                            proxy.forkNodeDomains, proxy.forkNodeIp,
                            proxy.forkNodePort, proxy.forkNodePackages,
                            proxy.forkNodeNetwork, tagMap[forkTargetId]!!,
                        )
                    )
                }
            }
        }

        val isVpn = DataStore.serviceMode == Key.MODE_VPN

        // NextClave: clash-r — inject Clash rules from the last updated
        // subscription ABOVE the app's own route rules (works for any node).
        if (!forTest && !forExport && routeMode == RouteMode.RULE && DataStore.clashRules) {
            val clashRoutingRules = runCatching {
                ClashRules.buildRoutingRules(tagProxy)
            }.getOrNull()
            if (!clashRoutingRules.isNullOrEmpty()) {
                for (clashRule in clashRoutingRules) {
                    routing.rules.add(clashRule)
                }
            }
        }

        for (rule in extraRules) {
            val uidList = mutableListOf<Int>()
            if (rule.packages.isNotEmpty() || rule.customPackageNames.isNotEmpty()) {
                if (!isVpn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    alerts.add(Alerts.ROUTE_ALERT_NOT_VPN to rule.displayName())
                    continue
                }
                PackageCache.awaitLoadSync()
                if (rule.customPackageNames.isNotEmpty()) {
                    rule.customPackageNames.forEach {
                        it.toIntOrNull()?.let {
                            uidList.add(it)
                        } ?: PackageCache[it]?.let {
                            uidList.add(it)
                        }
                    }
                } else {
                    rule.packages.forEach {
                        PackageCache[it]?.let {
                            uidList.add(it)
                        }
                    }
                }
                if (uidList.isEmpty()) {
                    alerts.add(Alerts.ROUTE_ALERT_ALL_PACKAGES_UNINSTALLED to rule.displayName())
                    continue
                }
            }
            routing.rules.add(RoutingObject.RuleObject().apply {
                type = "field"
                if (uidList.isNotEmpty()) {
                    uid = uidList
                }

                if (!forExport && !forTest && rule.ssid.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    val isLocationPermissionGranted = app.checkSelfPermission(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            Manifest.permission.ACCESS_FINE_LOCATION
                        } else {
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        }
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!isLocationPermissionGranted) {
                        throw Alerts.RouteAlertException(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                Alerts.ROUTE_ALERT_NEED_FINE_LOCATION_ACCESS
                            } else {
                                Alerts.ROUTE_ALERT_NEED_COARSE_LOCATION_ACCESS
                            }, rule.displayName()
                        )
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && app.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                        throw Alerts.RouteAlertException(
                            Alerts.ROUTE_ALERT_NEED_BACKGROUND_LOCATION_ACCESS, rule.displayName()
                        )
                    }
                    val isLocationServiceEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        SagerNet.location.isLocationEnabled
                    } else {
                        try {
                            @Suppress("DEPRECATION")
                            Settings.Secure.getInt(app.contentResolver, Settings.Secure.LOCATION_MODE) != Settings.Secure.LOCATION_MODE_OFF
                        } catch (e: Settings.SettingNotFoundException) {
                            e.printStackTrace()
                            false
                        }
                    }
                    if (!isLocationServiceEnabled) {
                        throw Alerts.RouteAlertException(
                            Alerts.ROUTE_ALERT_LOCATION_DISABLED, rule.displayName()
                        )
                    }
                }

                if (rule.domains.isNotEmpty()) {
                    domains = rule.domains.listByLineOrComma()
                }
                if (rule.ip.isNotEmpty()) {
                    ip = rule.ip.listByLineOrComma()
                }
                if (rule.port.isNotEmpty()) {
                    port = rule.port
                }
                if (rule.sourcePort.isNotEmpty()) {
                    sourcePort = rule.sourcePort
                }
                if (rule.network.isNotEmpty()) {
                    network = rule.network
                }
                if (rule.source.isNotEmpty()) {
                    source = rule.source.listByLineOrComma()
                }
                if (rule.protocol.isNotEmpty()) {
                    protocol = rule.protocol.listByLineOrComma()
                }
                if (rule.attrs.isNotEmpty()) {
                    attrs = rule.attrs
                }
                if (rule.ssid.isNotEmpty()) {
                    // a hack for SSID containing `\n`
                    ssid = rule.ssid.split("\n").map { it.unescapeLineFeed() }
                }
                if (rule.networkType.isNotEmpty()) {
                    networkType = rule.networkType.toMutableList()
                }
                when {
                    balancerMap.containsKey(rule.outbound) -> {
                        balancerTag = balancerMap[rule.outbound]
                    }
                    mainIsBalancer && rule.outbound == 0L -> balancerTag = "balancer-$TAG_AGENT"
                    else -> {
                        outboundTag = when (val outId = rule.outbound) {
                            0L -> tagProxy
                            -1L -> TAG_BYPASS
                            -2L -> TAG_BLOCK
                            else -> if (outId == proxy.id) tagProxy else {
                                tagMap[outId] ?: error("outbound not found in rule ${rule.displayName()}")
                            }
                        }
                    }
                }
            })
        }

        if (requireWs) {
            browserForwarder = BrowserForwarderObject().apply {
                listenAddr = LOCALHOST
                listenPort = mkPort()
            }
        }

        if (requireSh) {
            browserDialer = BrowserDialerObject().apply {
                listenAddr = LOCALHOST
                listenPort = mkPort()
            }
        }

        if (hasTagDirect) {
            outbounds.add(OutboundObject().apply {
                tag = TAG_DIRECT
                protocol = "freedom"
            })
        }

        outbounds.add(OutboundObject().apply {
            tag = TAG_BYPASS
            protocol = "freedom"
            if (DataStore.enableFragment && DataStore.enableFragmentForDirect) {
                streamSettings = StreamSettingsObject().apply {
                    sockopt = StreamSettingsObject.SockoptObject().apply {
                        tlsFragmentation = StreamSettingsObject.SockoptObject.TLSFragmentationObject().apply {
                            when (DataStore.fragmentMethod) {
                                TLS_FRAGMENTATION_METHOD.TLS_RECORD_FRAGMENTATION -> {
                                    tlsRecordFragmentation = true
                                }
                                TLS_FRAGMENTATION_METHOD.TCP_SEGMENTATION -> {
                                    tcpSegmentation = true
                                }
                                TLS_FRAGMENTATION_METHOD.TLS_RECORD_FRAGMENTATION_AND_TCP_SEGMENTATION -> {
                                    tlsRecordFragmentation = true
                                    tcpSegmentation = true
                                }
                            }
                            if (DataStore.fragmentDisorder) {
                                disorder = true
                                ttl = if (DataStore.fragmentTtl > 0) DataStore.fragmentTtl else 1
                            }
                        }
                    }
                }
            }
            if (DataStore.outboundDomainStrategyForDirect != "AsIs") {
                settings = LazyOutboundConfigurationObject(this,
                    FreedomOutboundConfigurationObject().apply {
                        domainStrategy = DataStore.outboundDomainStrategyForDirect
                    }
                )
            }
        })

        outbounds.add(OutboundObject().apply {
            tag = TAG_BLOCK
            protocol = "blackhole"
        })

        if (!forTest && !forExport) {
            inbounds.add(InboundObject().apply {
                tag = TAG_DNS_IN
                val path = SagerNet.deviceStorage.noBackupFilesDir.toString() + "/ipc_dns.sock"
                val udsFile = File(path)
                if (udsFile.exists()) udsFile.delete()
                listen = path
                protocol = "dokodemo-door"
                settings = LazyInboundConfigurationObject(this,
                    DokodemoDoorInboundConfigurationObject().apply {
                        address = "/ipc_dns.sock" // placeholder, all queries are handled internally
                        network = "unix"
                    }
                )
            })
        }

        if (!forTest && DataStore.requireDnsInbound && DataStore.localDNSPort > 0) {
            inbounds.add(InboundObject().apply {
                tag = TAG_DNS_IN
                listen = bind
                port = DataStore.localDNSPort
                protocol = "dokodemo-door"
                settings = LazyInboundConfigurationObject(this,
                    DokodemoDoorInboundConfigurationObject().apply {
                        address = LOCALHOST // placeholder, all queries are handled internally
                        network = "tcp,udp"
                        port = 53 // placeholder, all queries are handled internally
                    }
                )
                if (shouldDumpUID) dumpUID = true
            })
        }

        outbounds.add(OutboundObject().apply {
            protocol = "dns"
            tag = TAG_DNS_OUT
            settings = LazyOutboundConfigurationObject(this,
                DNSOutboundConfigurationObject().apply {
                    userLevel = 1
                    if (DataStore.lookupAsExchange) {
                        lookupAsExchange = true
                    }
                })
        })

        val bypassDomain = HashSet<String>()
        val bypassDomainSkipFakeDns = HashSet<String>()
        val proxyDomain = HashSet<String>()
        val bootstrapDomain = HashSet<String>()

        (proxies + extraProxies.values.flatten()).forEach { it ->
            val bean = it.requireBean()
            bean.apply {
                if (bean is ConfigBean && bean.type == "v2ray_outbound") {
                    // too dirty to read server addresses from a custom outbound config
                    // let users provide them manually
                    bean.serverAddresses.listByLineOrComma().forEach {
                        if (it.isNotEmpty() && !Libexclavecore.isIP(it)) {
                            bypassDomainSkipFakeDns.add("full:$it")
                        }
                    }
                } else {
                    if (serverAddress.isNotEmpty() && !Libexclavecore.isIP(serverAddress)) {
                        bypassDomainSkipFakeDns.add("full:$serverAddress")
                    }
                    when (bean) {
                        is StandardV2RayBean -> {
                            if (bean.echEnabled && bean.echConfigList.isEmpty()) {
                                if (bean.echQueryName.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.echQueryName}")
                                } else if (bean.sni.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.sni}")
                                }
                            }
                        }
                        is AnyTLSBean -> {
                            if (bean.echEnabled && bean.echConfigList.isEmpty()) {
                                if (bean.echQueryName.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.echQueryName}")
                                } else if (bean.sni.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.sni}")
                                }
                            }
                        }
                        is Http3Bean -> {
                            if (bean.echEnabled && bean.echConfigList.isEmpty()) {
                                if (bean.echQueryName.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.echQueryName}")
                                } else if (bean.sni.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.sni}")
                                }
                            }
                        }
                        is Hysteria2Bean -> {
                            if (bean.echEnabled && bean.echConfigList.isEmpty()) {
                                if (bean.echQueryName.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.echQueryName}")
                                } else if (bean.sni.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.sni}")
                                }
                            }
                        }
                        is JuicityBean -> {
                            if (bean.echEnabled && bean.echConfigList.isEmpty()) {
                                if (bean.echQueryName.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.echQueryName}")
                                } else if (bean.sni.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.sni}")
                                }
                            }
                        }
                        is Tuic5Bean -> {
                            if (bean.echEnabled && bean.echConfigList.isEmpty()) {
                                if (bean.echQueryName.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.echQueryName}")
                                } else if (bean.sni.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.sni}")
                                }
                            }
                        }
                        is TrustTunnelBean -> {
                            if (bean.echEnabled && bean.echConfigList.isEmpty()) {
                                if (bean.echQueryName.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.echQueryName}")
                                } else if (bean.sni.isNotEmpty()) {
                                    bypassDomainSkipFakeDns.add("full:${bean.sni}")
                                }
                            }
                        }
                    }
                }
            }
        }

        if (DataStore.enableDnsRouting) {
            val directDNSDomainList = DataStore.directDNSDomainList
            if (directDNSDomainList.isNotEmpty()) {
                if (!forTest && DataStore.routeMode == RouteMode.RULE) {
                    bypassDomain.addAll(directDNSDomainList.split(","))
                }
            } else {
                for (bypassRule in extraRules.filter { it.isBypassRule() }) {
                    if (bypassRule.domains.isNotEmpty()) {
                        bypassDomain.addAll(bypassRule.domains.listByLineOrComma())
                    }
                }
            }
            val remoteDNSDomainList = DataStore.remoteDNSDomainList
            if (remoteDNSDomainList.isNotEmpty()) {
                if (!forTest && DataStore.routeMode == RouteMode.RULE) {
                    proxyDomain.addAll(remoteDNSDomainList.split(","))
                }
            } else {
                for (proxyRule in extraRules.filter { it.isProxyRule() }) {
                    if (proxyRule.domains.isNotEmpty()) {
                        proxyDomain.addAll(proxyRule.domains.listByLineOrComma())
                    }
                }
            }
        }

        remoteDNS.forEach {
            try {
                if (it.lowercase() != "localhost" && it.lowercase() != "fakedns") {
                    if (it.contains("://")) {
                        val url = Libexclavecore.parseURL(it)
                        if (url.host.isNotEmpty() && !Libexclavecore.isIP(url.host)) {
                            bypassDomainSkipFakeDns.add("full:${url.host}")
                        }
                    } else if (it.isNotEmpty() && !Libexclavecore.isIP(it)) {
                        bypassDomainSkipFakeDns.add("full:$it")
                    }
                }
            } catch (_: Exception) {}
        }

        directDNS.forEach {
            try {
                if (it.lowercase() != "localhost" && it.lowercase() != "fakedns") {
                    if (it.contains("://")) {
                        val url = Libexclavecore.parseURL(it)
                        if (url.host.isNotEmpty() && !Libexclavecore.isIP(url.host)) {
                            bootstrapDomain.add("full:${url.host}")
                        }
                    } else if (it.isNotEmpty() && !Libexclavecore.isIP(it)) {
                        bootstrapDomain.add("full:$it")
                    }
                }
            } catch (_: Exception) {}
        }

        var hasDnsTagDirect = false
        if (forTest) {
            // NextClave: URL test does not need the configured remote DNS
            // (DoH through the cold tunnel would add seconds). Routing is
            // forced to AsIs above, so nothing queries the DNS module for the
            // test URL; keep only the fast system resolver around in case an
            // outbound still has to resolve something (WireGuard endpoint etc.).
            dns.servers.add(DnsObject.StringOrServerObject().apply {
                valueX = "localhost"
            })
        } else if (bypassDomain.isNotEmpty() || bypassDomainSkipFakeDns.isNotEmpty() || bootstrapDomain.isNotEmpty()) {
            dns.servers.addAll(remoteDNS.map {
                DnsObject.StringOrServerObject().apply {
                    valueY = DnsObject.ServerObject().apply {
                        address = it
                        domains = proxyDomain.toList() // v2fly/v2ray-core#1558, v2fly/v2ray-core#1855
                        queryStrategy = remoteDnsQueryStrategy
                        if (DataStore.ednsClientIp.isNotEmpty()) {
                            clientIp = DataStore.ednsClientIp
                        }
                        if (useFakeDns) {
                            fakedns = mutableListOf()
                            if (queryStrategy != "UseIPv6") {
                                fakedns.add(DnsObject.ServerObject.StringOrFakeDnsObject().apply {
                                    valueY = FakeDnsObject().apply {
                                        ipPool = "${VpnService.FAKEDNS_VLAN4_CLIENT}/${VpnService.FAKEDNS_VLAN4_CLIENT_PREFIX}"
                                        poolSize = VpnService.FAKEDNS_VLAN4_CLIENT_POOL_SIZE
                                    }
                                })
                            }
                            if (queryStrategy != "UseIPv4") {
                                fakedns.add(DnsObject.ServerObject.StringOrFakeDnsObject().apply {
                                    valueY = FakeDnsObject().apply {
                                        ipPool = "${VpnService.FAKEDNS_VLAN6_CLIENT}/${VpnService.FAKEDNS_VLAN6_CLIENT_PREFIX}"
                                        poolSize = VpnService.FAKEDNS_VLAN6_CLIENT_POOL_SIZE
                                    }
                                })
                            }
                        }
                    }
                }
            })
            if (bootstrapDomain.isNotEmpty()) {
                dns.servers.addAll(bootstrapDNS.map {
                    DnsObject.StringOrServerObject().apply {
                        valueY = DnsObject.ServerObject().apply {
                            address = it
                            domains = bootstrapDomain.toList() // v2fly/v2ray-core#1558, v2fly/v2ray-core#1855
                            queryStrategy = directDnsQueryStrategy
                            if (!it.lowercase().contains("+local://") && it.lowercase() != "localhost") {
                                tag = TAG_DNS_DIRECT
                                hasDnsTagDirect = true
                            }
                            fallbackStrategy = "disabled"
                        }
                    }
                })
            }
            if (bypassDomainSkipFakeDns.isNotEmpty()) {
                dns.servers.addAll(directDNS.map {
                    DnsObject.StringOrServerObject().apply {
                        valueY = DnsObject.ServerObject().apply {
                            address = it
                            // skip fake DNS for server addresses and DNS server addresses
                            domains = bypassDomainSkipFakeDns.toList()
                            queryStrategy = directDnsQueryStrategy
                            if (!it.lowercase().contains("+local://") && it.lowercase() != "localhost") {
                                tag = TAG_DNS_DIRECT
                                hasDnsTagDirect = true
                            }
                            fallbackStrategy = "disabled"
                        }
                    }
                })
            }
            if (bypassDomain.isNotEmpty()) {
                dns.servers.addAll(directDNS.map {
                    DnsObject.StringOrServerObject().apply {
                        valueY = DnsObject.ServerObject().apply {
                            address = it
                            //FIXME: This relies on the behavior of a bug.
                            domains = bypassDomain.toList() // v2fly/v2ray-core#1558, v2fly/v2ray-core#1855
                            queryStrategy = directDnsQueryStrategy
                            if (!it.contains("+local://") && it != "localhost") {
                                tag = TAG_DNS_DIRECT
                                hasDnsTagDirect = true
                            }
                            if (useFakeDns) {
                                fakedns = mutableListOf()
                                if (queryStrategy != "UseIPv6") {
                                    fakedns.add(DnsObject.ServerObject.StringOrFakeDnsObject().apply {
                                        valueY = FakeDnsObject().apply {
                                            ipPool = "${VpnService.FAKEDNS_VLAN4_CLIENT}/${VpnService.FAKEDNS_VLAN4_CLIENT_PREFIX}"
                                            poolSize = VpnService.FAKEDNS_VLAN4_CLIENT_POOL_SIZE
                                        }
                                    })
                                }
                                if (queryStrategy != "UseIPv4") {
                                    fakedns.add(DnsObject.ServerObject.StringOrFakeDnsObject().apply {
                                        valueY = FakeDnsObject().apply {
                                            ipPool = "${VpnService.FAKEDNS_VLAN6_CLIENT}/${VpnService.FAKEDNS_VLAN6_CLIENT_PREFIX}"
                                            poolSize = VpnService.FAKEDNS_VLAN6_CLIENT_POOL_SIZE
                                        }
                                    })
                                }
                            }
                            fallbackStrategy = "disabled"
                        }
                    }
                })
            }
        } else {
            dns.servers.addAll(remoteDNS.map {
                DnsObject.StringOrServerObject().apply {
                    valueY = DnsObject.ServerObject().apply {
                        address = it
                        queryStrategy = remoteDnsQueryStrategy
                        if (DataStore.ednsClientIp.isNotEmpty()) {
                            clientIp = DataStore.ednsClientIp
                        }
                        if (useFakeDns) {
                            fakedns = mutableListOf()
                            if (queryStrategy != "UseIPv6") {
                                fakedns.add(DnsObject.ServerObject.StringOrFakeDnsObject().apply {
                                    valueY = FakeDnsObject().apply {
                                        ipPool = "${VpnService.FAKEDNS_VLAN4_CLIENT}/${VpnService.FAKEDNS_VLAN4_CLIENT_PREFIX}"
                                        poolSize = VpnService.FAKEDNS_VLAN4_CLIENT_POOL_SIZE
                                    }
                                })
                            }
                            if (queryStrategy != "UseIPv4") {
                                fakedns.add(DnsObject.ServerObject.StringOrFakeDnsObject().apply {
                                    valueY = FakeDnsObject().apply {
                                        ipPool = "${VpnService.FAKEDNS_VLAN6_CLIENT}/${VpnService.FAKEDNS_VLAN6_CLIENT_PREFIX}"
                                        poolSize = VpnService.FAKEDNS_VLAN6_CLIENT_POOL_SIZE
                                    }
                                })
                            }
                        }
                    }
                }
            })
        }

        if (routeMode == RouteMode.DIRECT) {
            routing.rules.add(0, RoutingObject.RuleObject().apply {
                type = "field"
                port = "0-65535"
                outboundTag = TAG_BYPASS
            })
        }

        if (hasDnsTagDirect) {
            routing.rules.add(0, RoutingObject.RuleObject().apply {
                type = "field"
                inboundTag = listOf(TAG_DNS_DIRECT)
                outboundTag = TAG_BYPASS
            })
        }

        if (!forTest && trafficSniffing && DataStore.hijackDns) {
            routing.rules.add(0, RoutingObject.RuleObject().apply {
                type = "field"
                protocol = listOf("dns")
                outboundTag = TAG_DNS_OUT
            })
        }

        if (!forTest) {
            routing.rules.add(0, RoutingObject.RuleObject().apply {
                type = "field"
                inboundTag = listOf(TAG_DNS_IN)
                outboundTag = TAG_DNS_OUT
            })
        }

        if (rootBalancer != null) routing.rules.add(rootBalancer)

        if (trafficStatistics) stats = emptyMap()

        // NextClave v34: per-profile JSON overrides — merged at the very end,
        // over the fully serialized config (see NodeOverrides for semantics).
        val ncConfigJson = NodeOverrides.apply(gson.toJson(this), outboundTagsAll)

        @Suppress("UNCHECKED_CAST")
        result = V2rayBuildResult(
            ncConfigJson,
            indexMap,
            requireWs,
            if (requireWs) browserForwarder.listenPort else 0,
            requireSh,
            if (requireSh) browserDialer.listenPort else 0,
            outboundTags,
            outboundTagsCurrent,
            outboundTagsAll,
            TAG_BYPASS,
            rootObserver?.tag ?: "",
            rootObserver?.settings?.get("subjectSelector") as? Set<String> ?: HashSet(),
            shouldDumpUID,
            alerts,
            DataStore.enableFakeDns,
        )
    }

    return result

}

fun buildCustomConfig(proxy: ProxyEntity, forTest: Boolean = false, forExport: Boolean = false): V2rayBuildResult {
    val bean = proxy.configBean!!
    val config = parseJson(bean.content, lenient = true).asJsonObject

    // TODO: add fake DNS pool CIDR to TUN route address
    var useFakeDns = false
    runCatching {
        config.getObject("fakedns", ignoreCase = true)?.also {
            useFakeDns = true
        }
    }
    runCatching {
        config.getArray("fakedns", ignoreCase = true)?.takeIf { it.isNotEmpty() }?.also {
            useFakeDns = true
        }
    }
    config.getObject("dns", ignoreCase = true)?.also { dns ->
        runCatching {
            dns.getBoolean("fakedns", ignoreCase = true)?.takeIf { it }?.also {
                useFakeDns = true
            }
        }
        runCatching {
            dns.getStringArray("fakedns", ignoreCase = true)?.also {
                useFakeDns = true
            }
        }
        runCatching {
            dns.getArray("fakedns", ignoreCase = true)?.also {
                useFakeDns = true
            }
        }
        var servers: List<JsonObject>? = null
        try {
            servers = dns.getArray("servers", ignoreCase = true)
        } catch (_: Exception) {}
        servers?.forEach { server ->
            runCatching {
                server.getBoolean("fakedns", ignoreCase = true)?.takeIf { it }?.also {
                    useFakeDns = true
                    return@forEach
                }
            }
            runCatching {
                server.getStringArray("fakedns", ignoreCase = true)?.also {
                    useFakeDns = true
                    return@forEach
                }
            }
            runCatching {
                server.getArray("fakedns", ignoreCase = true)?.also {
                    useFakeDns = true
                    return@forEach
                }
            }
        }
    }

    var isConfigWithSniffing = false
    var shouldDumpUID = false
    config.getObject("routing", ignoreCase = true)?.also { routeObject ->
        gson.fromJson(routeObject.toString(), RoutingObject::class.java)?.also { route ->
            if (route.rules?.any { it.uid?.isNotEmpty() == true } == true) {
                shouldDumpUID = true
            }
            if (route.rules?.any { it.protocol?.isNotEmpty() == true } == true) {
                isConfigWithSniffing = true
            }
        }
    }

    val inbounds = config.getArray("inbounds")
        ?.map { gson.fromJson(it.toString(), InboundObject::class.java) }
        ?.toMutableList() ?: ArrayList()

    if (!forTest && !forExport) {
        inbounds.add(InboundObject().apply {
            tag = "ipc-in"
            protocol = "ipc"
            val path = SagerNet.deviceStorage.noBackupFilesDir.toString() + "/ipc.sock"
            val udsFile = File(path)
            if (udsFile.exists()) udsFile.delete()
            listen = path
            if (DataStore.trafficSniffing || isConfigWithSniffing || useFakeDns) {
                sniffing = InboundObject.SniffingObject().apply {
                    enabled = true
                    val protocols = mutableListOf<String>().apply {
                        if (useFakeDns) add("fakedns")
                        if (DataStore.trafficSniffing) addAll(listOf("http", "tls", "quic"))
                    }
                    if (protocols.isNotEmpty()) {
                        destOverride = protocols
                    }
                    metadataOnly = useFakeDns && !DataStore.trafficSniffing && !isConfigWithSniffing
                    routeOnly = DataStore.trafficSniffing && !DataStore.destinationOverride
                }
            }
        })
        inbounds.add(InboundObject().apply {
            tag = TAG_DNS_IN
            val path = SagerNet.deviceStorage.noBackupFilesDir.toString() + "/ipc_dns.sock"
            val udsFile = File(path)
            if (udsFile.exists()) udsFile.delete()
            listen = path
            protocol = "dokodemo-door"
            settings = LazyInboundConfigurationObject(this,
                DokodemoDoorInboundConfigurationObject().apply {
                    address = "/ipc_dns.sock" // placeholder, all queries are handled internally
                    network = "unix"
                }
            )
        })
    }

    val outbounds = config.getArray("outbounds")?.map {
        gson.fromJson(it.toString(), OutboundObject::class.java)
    }?.toMutableList()
    var flushOutbounds = false

    val outboundTags = ArrayList<String>()
    val firstOutbound = outbounds?.get(0)
    if (firstOutbound != null) {
        if (firstOutbound.tag == null) {
            firstOutbound.tag = TAG_AGENT
            outboundTags.add(TAG_AGENT)
            flushOutbounds = true
        } else {
            outboundTags.add(firstOutbound.tag)
        }
    }

    var directTag = ""
    val directOutbounds = outbounds?.filter { it.protocol == "freedom" }
    if (!directOutbounds.isNullOrEmpty()) {
        val directOutbound = if (directOutbounds.size == 1) {
            directOutbounds[0]
        } else {
            val directOutboundsWithTag = directOutbounds.filter { it.tag != null }
            if (directOutboundsWithTag.isNotEmpty()) {
                directOutboundsWithTag[0]
            } else {
                directOutbounds[0]
            }
        }
        if (directOutbound.tag.isNullOrEmpty()) {
            directOutbound.tag = TAG_DIRECT
            flushOutbounds = true
        }
        directTag = directOutbound.tag
    }

    inbounds.forEach { it.init() }
    val inboundArray = JsonArray(inbounds.size)
    for (inbound in inbounds) {
        inboundArray.add(parseJson(gson.toJson(inbound), lenient = true))
    }
    config.add("inbounds", inboundArray)
    if (flushOutbounds) {
        outbounds!!.forEach { it.init() }
        val outboundArray = JsonArray(outbounds.size)
        for (outbound in outbounds) {
            outboundArray.add(parseJson(gson.toJson(outbound), lenient = true))
        }
    }

    return V2rayBuildResult(
        config = GsonBuilder().setPrettyPrinting().create().toJson(config),
        index = emptyList(),
        requireWs = false,
        wsPort = 0,
        requireSh = false,
        shPort = 0,
        outboundTags = outboundTags,
        outboundTagsCurrent = outboundTags,
        outboundTagsAll =  emptyMap(),
        bypassTag =  directTag,
        observerTag = "",
        observatoryTags = emptySet(),
        dumpUID =  shouldDumpUID,
        alerts =  emptyList(),
        useFakeDNS = useFakeDns,
    )
}
