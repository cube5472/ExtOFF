package libexclavecore

import (
	"os"
	"runtime"
	"runtime/pprof"
)

// NextClave mem (fix26): write a pprof heap profile to path so the app
// can attach it to a bug report without adb / pprof HTTP.
func DumpHeap(path string) error {
	f, err := os.Create(path)
	if err != nil {
		return err
	}
	defer f.Close()
	runtime.GC()
	return pprof.WriteHeapProfile(f)
}

// NextClave mem (fix26): goroutine dump (all stacks, level 2) next to it.
func DumpGoroutines(path string) error {
	f, err := os.Create(path)
	if err != nil {
		return err
	}
	defer f.Close()
	return pprof.Lookup("goroutine").WriteTo(f, 2)
}
