#ifndef SIWA_MINIRV_CORE_H
#define SIWA_MINIRV_CORE_H

#include <stddef.h>
#include <stdint.h>
#include <stdio.h>

/*
 * SIWA MiniRV architectural baseline.
 *
 * Stage 20.15-B.
 *
 * FETCH:
 *   0x00000000 - 0x000007FF
 *
 * Local image currently retained through 0x00001FFF so that the
 * generated program.bin can contain both FETCH and DATA contents.
 *
 * The final SIWA memory-access policy will be implemented in
 * stage 20.15-C.
 */

#define SIWA_MINIRV_FETCH_START       0x00000000u
#define SIWA_MINIRV_FETCH_END         0x000007FFu

#define SIWA_MINIRV_DATA_START        0x00000800u
#define SIWA_MINIRV_DATA_END          0x00001FFFu

#define SIWA_MINIRV_LOCAL_IMAGE_SIZE  0x00002000u

typedef struct SiwaMiniRVCore SiwaMiniRVCore;

typedef enum
{
    SIWA_MINIRV_STOP_NONE = 0,

    SIWA_MINIRV_STOP_STEP_LIMIT,

    SIWA_MINIRV_STOP_FETCH_ACCESS_FAULT,

    SIWA_MINIRV_STOP_FETCH_MISALIGNED,

    SIWA_MINIRV_STOP_UNSUPPORTED_INSTRUCTION,

    SIWA_MINIRV_STOP_SYSTEM_PENDING,

    SIWA_MINIRV_STOP_UPSTREAM

} SiwaMiniRVStopReason;

typedef struct
{
    SiwaMiniRVStopReason reason;

    uint64_t retiredInstructions;

    uint32_t pc;

    uint32_t instruction;

} SiwaMiniRVRunResult;

/*
 * Lifecycle
 */

SiwaMiniRVCore *
siwa_minirv_core_create(void);

void
siwa_minirv_core_destroy(
    SiwaMiniRVCore *core);

/*
 * Image loading
 */

int
siwa_minirv_core_load_binary(
    SiwaMiniRVCore *core,
    const char *path,
    size_t *loadedSize,
    char *errorMessage,
    size_t errorMessageSize);

/*
 * Processor control
 */

void
siwa_minirv_core_reset(
    SiwaMiniRVCore *core);

int
siwa_minirv_core_step(
    SiwaMiniRVCore *core);

SiwaMiniRVRunResult
siwa_minirv_core_run(
    SiwaMiniRVCore *core,
    uint64_t maxInstructions);

/*
 * State access
 */

uint32_t
siwa_minirv_core_get_pc(
    const SiwaMiniRVCore *core);

uint32_t
siwa_minirv_core_get_register(
    const SiwaMiniRVCore *core,
    unsigned int index);

uint64_t
siwa_minirv_core_get_retired(
    const SiwaMiniRVCore *core);

uint32_t
siwa_minirv_core_get_last_instruction(
    const SiwaMiniRVCore *core);

SiwaMiniRVStopReason
siwa_minirv_core_get_stop_reason(
    const SiwaMiniRVCore *core);

const char *
siwa_minirv_stop_reason_name(
    SiwaMiniRVStopReason reason);

/*
 * Stage-specific test suite.
 */

int
siwa_minirv_core_self_test(
    FILE *output);

#endif