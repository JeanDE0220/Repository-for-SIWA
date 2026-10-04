#ifndef SIWA_MINIRV_CORE_H
#define SIWA_MINIRV_CORE_H

#include <stddef.h>
#include <stdint.h>
#include <stdio.h>

#include "siwa_minirv_csr.h"
#include "siwa_minirv_memory.h"
#include "siwa_minirv_peripherals.h"

typedef struct SiwaMiniRVCore SiwaMiniRVCore;

typedef enum
{
    SIWA_MINIRV_STOP_NONE = 0,

    SIWA_MINIRV_STOP_STEP_LIMIT,

    SIWA_MINIRV_STOP_FETCH_ACCESS_FAULT,

    SIWA_MINIRV_STOP_FETCH_MISALIGNED,

    SIWA_MINIRV_STOP_UNSUPPORTED_INSTRUCTION,

    SIWA_MINIRV_STOP_SYSTEM_PENDING,

    SIWA_MINIRV_STOP_WAITING_IO,

    SIWA_MINIRV_STOP_TRAP,

    SIWA_MINIRV_STOP_UPSTREAM

} SiwaMiniRVStopReason;

/*
 * RISC-V synchronous exception cause numbers used by the current SIWA
 * architectural baseline.
 */
typedef enum
{
    SIWA_MINIRV_TRAP_INSTRUCTION_ADDRESS_MISALIGNED = 0,
    SIWA_MINIRV_TRAP_INSTRUCTION_ACCESS_FAULT = 1,
    SIWA_MINIRV_TRAP_ILLEGAL_INSTRUCTION = 2,
    SIWA_MINIRV_TRAP_BREAKPOINT = 3,
    SIWA_MINIRV_TRAP_LOAD_ADDRESS_MISALIGNED = 4,
    SIWA_MINIRV_TRAP_LOAD_ACCESS_FAULT = 5,
    SIWA_MINIRV_TRAP_STORE_ADDRESS_MISALIGNED = 6,
    SIWA_MINIRV_TRAP_STORE_ACCESS_FAULT = 7,
    SIWA_MINIRV_TRAP_ECALL_MACHINE = 11

} SiwaMiniRVTrapCause;

typedef struct
{
    SiwaMiniRVStopReason reason;

    uint64_t retiredInstructions;

    uint32_t pc;

    uint32_t instruction;

    int trapPending;

    uint32_t mcause;

    uint32_t mepc;

    uint32_t mtval;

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

int
siwa_minirv_core_has_trap(
    const SiwaMiniRVCore *core);

uint32_t
siwa_minirv_core_get_mcause(
    const SiwaMiniRVCore *core);

uint32_t
siwa_minirv_core_get_mepc(
    const SiwaMiniRVCore *core);

uint32_t
siwa_minirv_core_get_mtval(
    const SiwaMiniRVCore *core);

SiwaMiniRVCsrResult
siwa_minirv_core_read_csr(
    const SiwaMiniRVCore *core,
    uint32_t address,
    uint32_t *value);

uint64_t
siwa_minirv_core_get_mtime(
    const SiwaMiniRVCore *core);

uint64_t
siwa_minirv_core_get_mtimecmp(
    const SiwaMiniRVCore *core);


/*
 * Peripheral state access.
 */

uint32_t
siwa_minirv_core_get_spi_pointer(
    const SiwaMiniRVCore *core);

int
siwa_minirv_core_get_last_uart_tx(
    const SiwaMiniRVCore *core,
    SiwaMiniRVBusPacket *packet);

void
siwa_minirv_core_queue_uart_rx(
    SiwaMiniRVCore *core,
    const SiwaMiniRVBusPacket *packet);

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