# SIWA MiniRV

SIWA MiniRV is the local functional/architectural execution backend
planned for the SIWA Eclipse Plugin.

Its purpose is to provide a fast local execution environment for SIWA
programs while preserving the SIWA architectural baseline already
validated in the Eclipse plugin.

SIWA MiniRV is not intended to replace the RTL implementation or the
Synopsys VCS simulation environment used by the School of Electronics.

The intended execution model is:

```text
SIWA MiniRV
= local functional / architectural backend

VCS / RTL SIWA
= hardware reference backend
```

Both backends are intended to consume artifacts derived from the same
authoritative GCC-generated ELF so that architectural differential
testing can later be performed.

---

## Current Stage

Current implementation stage:

```text
20.15-A - Incorporate mini-rv32ima as the controlled upstream base
          for SIWA MiniRV
```

Current SIWA MiniRV version:

```text
0.1.0-bootstrap
```

This stage is intentionally bootstrap-only.

The native executable does not execute SIWA programs yet.

---

## Current Capabilities

At this stage, the native executable can:

- report the SIWA MiniRV version;
- report the imported mini-rv32ima upstream commit;
- report upstream provenance information;
- verify basic integration with the upstream processor state structure;
- compile independently from Eclipse and Java.

The current bootstrap executable does **not** yet:

- load `program.bin`;
- execute RISC-V instructions;
- emulate the SIWA memory map;
- emulate SIWA CSRs;
- emulate SIWA traps;
- emulate SIWA timers;
- emulate SPI;
- emulate UART;
- emulate the Self-FETCH endpoint;
- implement breakpoints;
- implement Run/Pause/Continue/Step;
- generate architectural traces;
- communicate with Eclipse through JSON.

These capabilities will be introduced incrementally in later stages.

---

## Architecture

The planned execution architecture is:

```text
                         GCC
                          |
                          v
                    program.elf
              authoritative artifact
                          |
                          v
               SiwaExecutableArtifacts
                 |                 |
                 |                 |
                 v                 v
             program.bin      VCS-specific image
                 |                 |
                 v                 v
          +-------------+     +-------------+
          | SIWA MiniRV |     |   VCS/RTL   |
          | functional  |     |  reference  |
          |   backend   |     |   backend   |
          +------+------+     +------+------+
                 |                   |
                 +---------+---------+
                           |
                           v
                   Differential Test
```

SIWA MiniRV will operate as a functional architectural model.

It will not initially attempt to reproduce:

- RTL cycle timing;
- pipeline stages;
- stalls;
- bus latency;
- internal RTL waveforms.

Future comparison with VCS will initially focus on architectural state.

---

## Upstream Core

SIWA MiniRV is based on the upstream project:

```text
mini-rv32ima
```

Repository:

```text
https://github.com/cnlohr/mini-rv32ima
```

The exact upstream commit imported into this project is stored in:

```text
third_party/mini-rv32ima/UPSTREAM_COMMIT
```

The provenance record is stored in:

```text
third_party/mini-rv32ima/UPSTREAM.md
```

The imported upstream files are:

```text
third_party/mini-rv32ima/
├── mini-rv32ima.h
├── LICENSE
├── SHA256SUMS
├── UPSTREAM.md
└── UPSTREAM_COMMIT
```

The upstream header was imported without modification during stage
20.15-A.

Its integrity can be checked using the stored SHA-256 hashes.

---

## Licensing

The imported mini-rv32ima source remains subject to its original MIT
license.

The original upstream license is preserved at:

```text
third_party/mini-rv32ima/LICENSE
```

The upstream license and attribution must remain preserved when the
vendored upstream source is distributed.

SIWA-specific source code is maintained separately from the imported
upstream baseline.

Future modifications required to reproduce SIWA behavior must be clearly
identified as SIWA-specific adaptations rather than represented as
unmodified upstream behavior.

---

## Directory Structure

The current native backend structure is:

```text
native/
└── siwa-minirv/
    ├── Makefile
    ├── README.md
    ├── VERSION
    │
    ├── src/
    │   └── siwa_minirv_main.c
    │
    ├── third_party/
    │   └── mini-rv32ima/
    │       ├── mini-rv32ima.h
    │       ├── LICENSE
    │       ├── SHA256SUMS
    │       ├── UPSTREAM.md
    │       └── UPSTREAM_COMMIT
    │
    └── build/
        └── siwa-minirv
```

The `build/` directory contains generated native binaries and must not
be committed to Git.

---

## Build Requirements

The current bootstrap requires:

- a C compiler compatible with GNU C11;
- GNU Make;
- a Linux host environment.

Typical tools:

```text
cc
make
sha256sum
```

On Ubuntu, verify availability with:

```bash
cc --version
make --version
```

No Eclipse installation is required to build SIWA MiniRV.

No Java runtime is required to build the native executable.

---

## Build

From:

```text
native/siwa-minirv/
```

run:

```bash
make
```

From the root of the Eclipse plugin repository, the equivalent command is:

```bash
make -C native/siwa-minirv
```

The resulting executable is generated at:

```text
native/siwa-minirv/build/siwa-minirv
```

---

## Test

Run all current bootstrap tests with:

```bash
make test
```

From the root repository:

```bash
make -C native/siwa-minirv test
```

The bootstrap test currently checks:

- SIWA MiniRV version information;
- imported upstream provenance;
- `uint32_t` width;
- upstream general-purpose register count;
- zero-initialized processor PC;
- successful native integration of the upstream state structure.

A successful bootstrap test should end with:

```text
RESULT: SUCCESS
```

This test does not validate SIWA instruction execution.

---

## Clean

Remove generated native build files with:

```bash
make clean
```

From the repository root:

```bash
make -C native/siwa-minirv clean
```

Only generated files inside:

```text
native/siwa-minirv/build/
```

should be removed.

Vendored upstream files must not be deleted by `make clean`.

---

## Verify Upstream Integrity

To verify that the imported upstream files still match their original
stage 20.15-A baseline:

```bash
make verify-upstream
```

From the repository root:

```bash
make -C native/siwa-minirv verify-upstream
```

Expected result:

```text
mini-rv32ima.h: OK
LICENSE: OK
```

If this verification fails, the imported upstream baseline has changed
and the difference must be reviewed explicitly.

---

## Command-Line Interface

The current bootstrap executable provides:

```text
--help
--version
--upstream
--self-test
```

Example:

```bash
native/siwa-minirv/build/siwa-minirv --version
```

Expected format:

```text
SIWA MiniRV 0.1.0-bootstrap
mini-rv32ima upstream: <upstream commit>
backend status: bootstrap-only
```

Display upstream provenance:

```bash
native/siwa-minirv/build/siwa-minirv --upstream
```

Run bootstrap validation:

```bash
native/siwa-minirv/build/siwa-minirv --self-test
```

---

## SIWA Architectural Adaptation Plan

The upstream mini-rv32ima implementation is not considered directly
compatible with SIWA.

Future stages will adapt the core to the validated SIWA baseline.

### ISA

SIWA MiniRV must eventually support only the SIWA baseline instruction
set.

Support that exists in upstream but is not part of current SIWA must be
disabled or rejected, including:

```text
RV32M
RV32A
FENCE
FENCE.I
```

The following SIWA-specific behavior must also be reproduced:

```text
WFI    -> functional NOP
EBREAK -> BREAKPOINT trap
ECALL  -> machine trap
MRET   -> SIWA machine trap return semantics
```

---

## Reset and Fetch

The SIWA baseline uses:

```text
Initial PC:
0x00000000

Valid instruction/fetch region:
0x00000000 - 0x000007FF

Instruction alignment:
4 bytes
```

The upstream default RAM offset around `0x80000000` must not be used by
the SIWA backend.

---

## Data Memory

Declared SIWA data memory:

```text
0x00000800 - 0x00001FFF
```

Required access alignment:

```text
BYTE      1 byte
HALFWORD  2 bytes
WORD      4 bytes
```

The known RTL behavior associated with the upper data-memory boundary
must remain explicitly documented and must not be silently normalized by
the functional backend.

---

## SPI Endpoint

SIWA routing window:

```text
0x00800000 - 0x00FFFFFF
```

Planned access semantics:

```text
LW      -> READ_4BYTE
LB/LBU  -> ERASE_4KB
LH/LHU  -> MEM_POINTER

SW      -> WRITE_4BYTE
SB      -> ERASE_64KB
SH      -> ERASE_FULL_CHIP
```

The upstream generic MMIO hook is not sufficient to represent these
semantics because access width/type information is required.

A SIWA-specific memory-access interface will therefore be introduced in
a later stage.

---

## UART Endpoint

SIWA UART routing window:

```text
0x01000000 - 0x017FFFFF
```

The first SIWA MiniRV implementation will provide a functional endpoint.

Exact equivalence with the RTL UART serialization behavior must not be
claimed until it has been validated against VCS.

---

## Self-FETCH Endpoint

SIWA Self-FETCH routing window:

```text
0x01800000 - 0x01FFFFFF
```

The endpoint will not be fully modeled until its exact observable
software behavior has been confirmed against the SIWA RTL/VCS reference.

---

## SIWA CSR Baseline

Planned machine CSRs:

```text
mstatus   0x300
misa      0x301
mie       0x304
mtvec     0x305
mscratch  0x340
mepc      0x341
mcause    0x342
mtval     0x343
mip       0x344
```

Current SIWA custom CSRs:

```text
GPIO           0x004
mtimecmp_low   0x006
mtime_low      0x007
mtimecmp_high  0x011
mtime_high     0x012
```

Important baseline values include:

```text
misa reset:
0x40000100

mtvec alignment:
16 bytes

mepc alignment:
4 bytes

mtimecmp reset:
0x80000000_00000000
```

The upstream CLINT MMIO timer model must not be presented as the SIWA
timer implementation.

---

## Architectural Confidence Classification

Future SIWA MiniRV behavior will be classified using:

```text
CONFIRMED_SIWA
RTL_COMPAT_QUIRK
NEEDS_VCS
```

### CONFIRMED_SIWA

Behavior sufficiently established by the validated SIWA baseline.

### RTL_COMPAT_QUIRK

Behavior intentionally reproduced because it reflects the current RTL,
even when it differs from a cleaner architectural interpretation.

### NEEDS_VCS

Behavior that must not be modeled as authoritative until it has been
confirmed using the RTL/VCS reference environment.

---

## Future Native Protocol

SIWA MiniRV is planned to run as a native process separate from Eclipse.

The Eclipse plugin must not depend directly on the internal C structures
of mini-rv32ima.

The planned architecture is:

```text
Eclipse / Java
      |
      | machine-readable protocol
      v
siwa-minirv native process
      |
      v
SIWA architectural execution model
```

The preferred control protocol is structured JSON/JSON Lines rather than
human-readable text parsing.

Planned operations include:

```text
load
run
reset
stop
pause
continue
step
registers
readMemory
setBreakpoint
removeBreakpoint
traceStart
traceStop
shutdown
```

Operations will only be advertised when they are actually implemented.

---

## Differential Testing

SIWA MiniRV will eventually be compared against the SIWA RTL/VCS
reference backend using the same GCC-generated program.

Initial comparison will focus on architectural state rather than timing.

Planned comparison fields include:

```text
PC
instruction
x0-x31
register writes
memory accesses
final memory
CSR writes
traps
mcause
mepc
mtval
```

The following are explicitly outside the initial comparison:

```text
cycle count
pipeline stages
stalls
bus latency
internal RTL waveform timing
```

A normalized architectural trace format will be introduced in a later
stage.

---

## Development Methodology

SIWA MiniRV follows the same development workflow as the rest of the
SIWA Eclipse Plugin:

```text
Issue
  ↓
Implementation
  ↓
Tests
  ↓
Evidence
  ↓
Commit
  ↓
Issue closure
```

Each architectural adaptation must be introduced and tested
incrementally.

The private SIWA RTL source must not be copied into this repository or
published as project evidence.

---

## Roadmap

Planned stages after this bootstrap include:

```text
20.15-B
Adapt SIWA ISA, reset and instruction fetch

20.15-C
Implement SIWA memory bus and traps

20.15-D
Implement SIWA CSR and timer behavior

20.15-E
Implement SPI, UART and remaining SIWA endpoints

20.15-F
Implement structured native control protocol

20.15-G
Integrate SIWA MiniRV with Eclipse

20.15-H
Add breakpoint, step, pause and continue support

20.16
VCS export/import reference backend

20.17
Architectural differential testing
```

---

## Status

Current status:

```text
SIWA MiniRV
Version: 0.1.0-bootstrap

Upstream imported: YES
Native build infrastructure: IN PROGRESS
SIWA execution: NOT IMPLEMENTED
Cycle accuracy: NOT A GOAL
VCS replacement: NO
```
