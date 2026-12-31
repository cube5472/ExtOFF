package libexclavecore

import (
	"fmt"
	"os"
	"path/filepath"
	"runtime"
	"runtime/pprof"
	"sort"
	"strings"
	"time"
)

// NextClave mem (fix28): CI may grep this literal in libgojni.so / the AAR.
// NextClave mem (fix30): GOMEMLIMIT 256MiB / GOGC=50.
const ncMemDumpMarker = "NC_MEMDUMP"

// DumpHeap writes a binary pprof heap profile to path.
func DumpHeap(path string) error {
	f, err := os.Create(path)
	if err != nil {
		return err
	}
	defer f.Close()
	runtime.GC()
	return pprof.WriteHeapProfile(f)
}

// DumpGoroutines writes a level-2 goroutine dump to path.
func DumpGoroutines(path string) error {
	f, err := os.Create(path)
	if err != nil {
		return err
	}
	defer f.Close()
	return pprof.Lookup("goroutine").WriteTo(f, 2)
}

func readProcStatus() (rssKb, hwmKb, swapKb, threads int64) {
	data, err := os.ReadFile("/proc/self/status")
	if err != nil {
		return
	}
	for _, line := range strings.Split(string(data), "\n") {
		var v int64
		var name string
		if _, err := fmt.Sscanf(line, "%s %d", &name, &v); err != nil {
			continue
		}
		switch name {
		case "VmRSS:":
			rssKb = v
		case "VmHWM:":
			hwmKb = v
		case "VmSwap:":
			swapKb = v
		case "Threads:":
			threads = v
		}
	}
	return
}

func writeText(path, text string) error {
	tmp := path + ".tmp"
	f, err := os.Create(tmp)
	if err != nil {
		return err
	}
	if _, err = f.WriteString(text); err != nil {
		f.Close()
		os.Remove(tmp)
		return err
	}
	if err = f.Close(); err != nil {
		os.Remove(tmp)
		return err
	}
	return os.Rename(tmp, path)
}

func writeProfile(name, path string, debug int) error {
	f, err := os.Create(path)
	if err != nil {
		return err
	}
	p := pprof.Lookup(name)
	if p == nil {
		f.Close()
		return fmt.Errorf("pprof profile %q not found", name)
	}
	err = p.WriteTo(f, debug)
	if cerr := f.Close(); err == nil {
		err = cerr
	}
	return err
}

func copyFile(src, dst string) {
	data, err := os.ReadFile(src)
	if err != nil {
		return
	}
	_ = writeText(dst, string(data))
}

func keepRecent(dir, prefix string, keep int) {
	entries, err := os.ReadDir(dir)
	if err != nil {
		return
	}
	type named struct {
		name string
		mod  int64
	}
	var list []named
	for _, e := range entries {
		if e.IsDir() {
			continue
		}
		if !strings.HasPrefix(e.Name(), prefix) || strings.HasPrefix(e.Name(), "latest_") {
			continue
		}
		info, err := e.Info()
		if err != nil {
			continue
		}
		list = append(list, named{e.Name(), info.ModTime().UnixNano()})
	}
	sort.Slice(list, func(i, j int) bool { return list[i].mod > list[j].mod })
	for i := keep; i < len(list); i++ {
		_ = os.Remove(filepath.Join(dir, list[i].name))
	}
}

// DumpNow writes a human-readable memory report plus text heap and
// goroutine profiles into dir. tag is a short label: "15s", "15m",
// "1h", "stop". Timestamped copies and latest_*.txt are both written
// so the user can attach them to a bug report without adb.
func DumpNow(dir, tag string) error {
	if dir == "" {
		return fmt.Errorf("nc_memdump: empty dir")
	}
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return err
	}
	if tag == "" {
		tag = "dump"
	}
	tag = strings.Map(func(r rune) rune {
		if (r >= 'a' && r <= 'z') || (r >= 'A' && r <= 'Z') || (r >= '0' && r <= '9') || r == '-' || r == '_' {
			return r
		}
		return '_'
	}, tag)

	now := time.Now()
	stamp := now.Format("20060102_150405")

	var ms runtime.MemStats
	runtime.ReadMemStats(&ms)
	rss, hwm, swap, threads := readProcStatus()

	var b strings.Builder
	fmt.Fprintf(&b, "NC_MEMDUMP report %s %s\n", stamp, tag)
	fmt.Fprintf(&b, "time=%s\ngo_version=%s\n", now.Format(time.RFC3339), runtime.Version())
	fmt.Fprintf(&b, "\n== /proc/self/status ==\n")
	fmt.Fprintf(&b, "VmRSS_kB=%d\n", rss)
	fmt.Fprintf(&b, "VmHWM_kB=%d\n", hwm)
	fmt.Fprintf(&b, "VmSwap_kB=%d\n", swap)
	fmt.Fprintf(&b, "Threads=%d\n", threads)
	fmt.Fprintf(&b, "\n== runtime.MemStats (bytes) ==\n")
	fmt.Fprintf(&b, "HeapAlloc=%d\n", ms.HeapAlloc)
	fmt.Fprintf(&b, "HeapSys=%d\n", ms.HeapSys)
	fmt.Fprintf(&b, "HeapInuse=%d\n", ms.HeapInuse)
	fmt.Fprintf(&b, "HeapIdle=%d\n", ms.HeapIdle)
	fmt.Fprintf(&b, "HeapReleased=%d\n", ms.HeapReleased)
	fmt.Fprintf(&b, "HeapObjects=%d\n", ms.HeapObjects)
	fmt.Fprintf(&b, "StackInuse=%d\n", ms.StackInuse)
	fmt.Fprintf(&b, "StackSys=%d\n", ms.StackSys)
	fmt.Fprintf(&b, "Sys=%d\n", ms.Sys)
	fmt.Fprintf(&b, "NumGC=%d\n", ms.NumGC)
	fmt.Fprintf(&b, "NumGoroutine=%d\n", runtime.NumGoroutine())
	fmt.Fprintf(&b, "GOGC=%s\n", os.Getenv("GOGC"))
	fmt.Fprintf(&b, "GOMEMLIMIT=%s\n", os.Getenv("GOMEMLIMIT"))
	fmt.Fprintf(&b, "GODEBUG=%s\n", os.Getenv("GODEBUG"))
	if ms.NumGC > 0 {
		fmt.Fprintf(&b, "LastGC_ago_sec=%.1f\n", time.Since(time.Unix(0, int64(ms.LastGC))).Seconds())
		fmt.Fprintf(&b, "PauseTotal_ms=%d\n", ms.PauseTotalNs/1e6)
	}

	b.WriteString("\n== interpretation ==\n")
	heapKb := int64(ms.HeapAlloc / 1024)
	if rss > 0 && heapKb*100 < rss*40 {
		fmt.Fprintf(&b, "LIVE_GO_HEAP_SMALL: HeapAlloc=%dKiB vs VmRSS=%dKiB -- most RSS is NOT live Go objects.\n", heapKb, rss)
		b.WriteString("Candidates: gVisor socket memory, cgo, MADV_FREE pages not reclaimed, mmap of rules/geosite, native allocations.\n")
	} else {
		fmt.Fprintf(&b, "LIVE_GO_HEAP_LARGE: HeapAlloc=%dKiB vs VmRSS=%dKiB -- live Go objects dominate.\n", heapKb, rss)
		b.WriteString("Read latest_heap.txt: lines with the largest first number (in-use bytes) name the allocation sites.\n")
	}
	b.WriteString("Send latest_report.txt always; send latest_heap.txt (or first ~200 lines) and latest_goroutine.txt.\n")

	reportName := fmt.Sprintf("report_%s_%s.txt", tag, stamp)
	if err := writeText(filepath.Join(dir, reportName), b.String()); err != nil {
		return err
	}
	_ = writeText(filepath.Join(dir, "latest_report.txt"), b.String())

	heapName := fmt.Sprintf("heap_%s_%s.txt", tag, stamp)
	if err := writeProfile("heap", filepath.Join(dir, heapName), 1); err != nil {
		return err
	}
	copyFile(filepath.Join(dir, heapName), filepath.Join(dir, "latest_heap.txt"))

	gorName := fmt.Sprintf("goroutine_%s_%s.txt", tag, stamp)
	if err := writeProfile("goroutine", filepath.Join(dir, gorName), 2); err != nil {
		return err
	}
	copyFile(filepath.Join(dir, gorName), filepath.Join(dir, "latest_goroutine.txt"))

	keepRecent(dir, "report_", 12)
	keepRecent(dir, "heap_", 8)
	keepRecent(dir, "goroutine_", 8)
	return nil
}
