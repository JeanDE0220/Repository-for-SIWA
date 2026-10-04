#ifndef SIWA_MINIRV_CSR_H
#define SIWA_MINIRV_CSR_H

#include <stdint.h>

/*
 * SIWA MiniRV CSR model.
 *
 *
 * Only the CURRENT SIWA CSR profile is exposed to executable code.
 * Legacy or unknown CSR addresses are intentionally not aliased to the
 * internal RTL bank. Access to them is reported as an unknown CSR so the
 * core can raise Illegal Instruction.
 */

/* Current SIWA custom CSR addresses. */
#define SIWA_CSR_GPIO           0x004u
#define SIWA_CSR_MTIMECMP_LOW   0x006u
#define SIWA_CSR_MTIME_LOW      0x007u
#define SIWA_CSR_MTIMECMP_HIGH  0x011u
#define SIWA_CSR_MTIME_HIGH     0x012u

/* Current SIWA standard RISC-V CSR addresses. */
#define SIWA_CSR_MSTATUS        0x300u
#define SIWA_CSR_MISA           0x301u
#define SIWA_CSR_MIE            0x304u
#define SIWA_CSR_MTVEC          0x305u
#define SIWA_CSR_MSCRATCH       0x340u
#define SIWA_CSR_MEPC           0x341u
#define SIWA_CSR_MCAUSE         0x342u
#define SIWA_CSR_MTVAL          0x343u
#define SIWA_CSR_MIP            0x344u

/* Confirmed reset values. */
#define SIWA_CSR_MISA_RESET             0x40000100u
#define SIWA_CSR_MTIMECMP_LOW_RESET     0x00000000u
#define SIWA_CSR_MTIMECMP_HIGH_RESET    0x80000000u

/*
 * Read-only masks used by the validated SIWA baseline.
 *
 * Bit = 1 -> preserve previous value.
 * Bit = 0 -> software may modify the bit.
 */
#define SIWA_CSR_GPIO_READ_ONLY_MASK     0xFFFFFF00u
#define SIWA_CSR_MSTATUS_READ_ONLY_MASK  0x807FE762u
#define SIWA_CSR_MIE_READ_ONLY_MASK      0xFFFFD77Fu
#define SIWA_CSR_MIP_READ_ONLY_MASK      0xFFFFD77Fu
#define SIWA_CSR_MTVEC_READ_ONLY_MASK    0x0000000Fu
#define SIWA_CSR_MEPC_READ_ONLY_MASK     0x00000003u

/* Machine-mode status bits. */
#define SIWA_MSTATUS_MIE         0x00000008u
#define SIWA_MSTATUS_MPIE        0x00000080u
#define SIWA_MSTATUS_MPP_MASK    0x00001800u
#define SIWA_MSTATUS_MPP_M       0x00001800u

/* Machine timer interrupt bits. */
#define SIWA_MIP_MTIP            0x00000080u
#define SIWA_MIE_MTIE            0x00000080u
#define SIWA_MCAUSE_TIMER_INT    0x80000007u

typedef enum
{
    SIWA_CSR_RESULT_OK = 0,

    SIWA_CSR_RESULT_UNKNOWN,

    SIWA_CSR_RESULT_READ_ONLY

} SiwaMiniRVCsrResult;

typedef struct
{
    uint32_t mstatus;

    uint32_t misa;

    uint32_t mie;

    uint32_t mtvec;

    uint32_t mscratch;

    uint32_t mepc;

    uint32_t mcause;

    uint32_t mtval;

    uint32_t mip;

    uint32_t gpio;

    uint32_t mtimecmpLow;

    uint32_t mtimeLow;

    uint32_t mtimecmpHigh;

    uint32_t mtimeHigh;

} SiwaMiniRVCsrState;

void
siwa_minirv_csr_reset(
    SiwaMiniRVCsrState *state);

int
siwa_minirv_csr_is_current(
    uint32_t address);

const char *
siwa_minirv_csr_name(
    uint32_t address);

SiwaMiniRVCsrResult
siwa_minirv_csr_read(
    const SiwaMiniRVCsrState *state,
    uint32_t address,
    uint32_t *value);

SiwaMiniRVCsrResult
siwa_minirv_csr_write(
    SiwaMiniRVCsrState *state,
    uint32_t address,
    uint32_t value);

/*
 * Advance the functional SIWA timer by one backend tick.
 *
 * One SIWA MiniRV tick is intentionally an architectural execution
 * tick. It must NOT be interpreted as one RTL clock cycle.
 */
void
siwa_minirv_csr_tick(
    SiwaMiniRVCsrState *state);

uint64_t
siwa_minirv_csr_get_mtime(
    const SiwaMiniRVCsrState *state);

uint64_t
siwa_minirv_csr_get_mtimecmp(
    const SiwaMiniRVCsrState *state);

int
siwa_minirv_csr_timer_interrupt_pending(
    const SiwaMiniRVCsrState *state);

int
siwa_minirv_csr_timer_interrupt_enabled(
    const SiwaMiniRVCsrState *state);

/*
 * Enter a SIWA machine-mode trap/interrupt.
 *
 * mtval follows the validated baseline:
 *
 * instruction address/access fault -> trap address
 * breakpoint                       -> trap PC
 * load/store address misaligned    -> bad address
 *
 * Illegal instruction, ECALL, load/store access fault and timer
 * interrupt preserve the previous mtval value.
 *
 * Returns the direct trap target from mtvec.
 */
uint32_t
siwa_minirv_csr_enter_trap(
    SiwaMiniRVCsrState *state,
    uint32_t cause,
    uint32_t pc,
    uint32_t trapValue);

/*
 * Apply the validated SIWA MRET transition.
 *
 * The current SIWA behavior keeps MPP=Machine on MRET.
 */
uint32_t
siwa_minirv_csr_mret(
    SiwaMiniRVCsrState *state);

#endif
