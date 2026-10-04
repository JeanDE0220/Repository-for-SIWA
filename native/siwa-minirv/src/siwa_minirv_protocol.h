#ifndef SIWA_MINIRV_PROTOCOL_H
#define SIWA_MINIRV_PROTOCOL_H

#include <stdio.h>

/*
 * Stage 20.15-F native control protocol.
 *
 * Transport/framing:
 *   - stdin/stdout
 *   - UTF-8 JSON Lines (one JSON object per line)
 *   - exactly one response object for each non-empty request line
 *
 * This protocol is intentionally independent from Eclipse/Java. The Java
 * integration in 20.15-G can launch the native process and exchange these
 * messages without linking the emulator into the JVM.
 */
#define SIWA_MINIRV_PROTOCOL_NAME "siwa-minirv-jsonl"
#define SIWA_MINIRV_PROTOCOL_VERSION 1u

int
siwa_minirv_protocol_run(
    FILE *input,
    FILE *output);

int
siwa_minirv_protocol_self_test(
    FILE *output);

#endif
