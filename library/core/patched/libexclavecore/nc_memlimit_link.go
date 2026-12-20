// NextClave (NC_MEMLIMIT) fix: the heap policy file app/memlimit_nc.go
// (added by library/core/core-memlimit.patch) lives in the core's TOP-LEVEL
// app package - but nothing in the build ever imports that package. gomobile
// binds this wrapper (github.com/exclavenetwork/libexclavecore), and Go
// compiles only the import graph reachable from the bound package: the
// wrapper imports exclave-core/v5/app/log, /app/proxyman and
// /app/observatory (subpackages) but never exclave-core/v5/app itself, and
// no other package in the core imports it either. The patched init() was
// therefore never compiled into libgojni.so, the NC_MEMLIMIT marker string
// never landed in the binary, and bin/lib/core/build.sh correctly aborted
// the release (CI 2026-12-20: "FAIL: NC_MEMLIMIT heap policy NOT found in
// libgojni.so").
// This blank import links the top-level app package into the bind: its
// init() runs the moment libgojni.so is loaded and installs the
// phone-friendly heap policy (GOGC=50, 512 MiB soft memory limit, periodic
// debug.FreeOSMemory()). Pure linking glue - no exported symbols, so the
// gomobile Java API is unchanged.
//
// Copyright (C) 2026 NextClave
// SPDX-License-Identifier: GPL-3.0-or-later
package libexclavecore

import _ "github.com/exclavenetwork/exclave-core/v5/app"
