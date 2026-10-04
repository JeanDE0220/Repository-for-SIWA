#include "siwa_minirv_csr.h"

#include <stddef.h>
#include <string.h>

static uint32_t
siwa_apply_read_only_mask(
    uint32_t previous,
    uint32_t value,
    uint32_t readOnlyMask)
{
    return
        (previous & readOnlyMask)
        |
        (value & ~readOnlyMask);
}

static void
siwa_minirv_csr_refresh_timer_pending(
    SiwaMiniRVCsrState *state)
{
    uint64_t mtime;

    uint64_t mtimecmp;

    if (state == NULL)
    {
        return;
    }

    mtime =
        siwa_minirv_csr_get_mtime(
            state);

    mtimecmp =
        siwa_minirv_csr_get_mtimecmp(
            state);

    /*
     * CONFIRMED_SIWA:
     *
     * MTIP is asserted whenever:
     *
     *     mtime >= mtimecmp
     *
     * Do not reproduce the upstream mini-rv32ima special case
     * that suppresses the timer when the compare value is zero.
     */
    if (mtime >= mtimecmp)
    {
        state->mip |=
            SIWA_MIP_MTIP;
    }
    else
    {
        state->mip &=
            ~SIWA_MIP_MTIP;
    }

    /*
     *
     * They will be introduced together with the remaining endpoints
     * instead of inventing their behavior here.
     */
    state->mip &=
        ~(0x00000800u | 0x00002000u);
}

void
siwa_minirv_csr_reset(
    SiwaMiniRVCsrState *state)
{
    if (state == NULL)
    {
        return;
    }

    memset(
        state,
        0,
        sizeof(*state));

    state->misa =
        SIWA_CSR_MISA_RESET;

    state->mtimecmpLow =
        SIWA_CSR_MTIMECMP_LOW_RESET;

    state->mtimecmpHigh =
        SIWA_CSR_MTIMECMP_HIGH_RESET;

    siwa_minirv_csr_refresh_timer_pending(
        state);
}

int
siwa_minirv_csr_is_current(
    uint32_t address)
{
    switch (address)
    {
        case SIWA_CSR_GPIO:

        case SIWA_CSR_MTIMECMP_LOW:

        case SIWA_CSR_MTIME_LOW:

        case SIWA_CSR_MTIMECMP_HIGH:

        case SIWA_CSR_MTIME_HIGH:

        case SIWA_CSR_MSTATUS:

        case SIWA_CSR_MISA:

        case SIWA_CSR_MIE:

        case SIWA_CSR_MTVEC:

        case SIWA_CSR_MSCRATCH:

        case SIWA_CSR_MEPC:

        case SIWA_CSR_MCAUSE:

        case SIWA_CSR_MTVAL:

        case SIWA_CSR_MIP:

            return 1;

        default:

            return 0;
    }
}

const char *
siwa_minirv_csr_name(
    uint32_t address)
{
    switch (address)
    {
        case SIWA_CSR_GPIO:

            return "GPIO";

        case SIWA_CSR_MTIMECMP_LOW:

            return "mtimecmp_low";

        case SIWA_CSR_MTIME_LOW:

            return "mtime_low";

        case SIWA_CSR_MTIMECMP_HIGH:

            return "mtimecmp_high";

        case SIWA_CSR_MTIME_HIGH:

            return "mtime_high";

        case SIWA_CSR_MSTATUS:

            return "mstatus";

        case SIWA_CSR_MISA:

            return "misa";

        case SIWA_CSR_MIE:

            return "mie";

        case SIWA_CSR_MTVEC:

            return "mtvec";

        case SIWA_CSR_MSCRATCH:

            return "mscratch";

        case SIWA_CSR_MEPC:

            return "mepc";

        case SIWA_CSR_MCAUSE:

            return "mcause";

        case SIWA_CSR_MTVAL:

            return "mtval";

        case SIWA_CSR_MIP:

            return "mip";

        default:

            return "UNKNOWN";
    }
}

SiwaMiniRVCsrResult
siwa_minirv_csr_read(
    const SiwaMiniRVCsrState *state,
    uint32_t address,
    uint32_t *value)
{
    if (state == NULL
        || value == NULL)
    {
        return
            SIWA_CSR_RESULT_UNKNOWN;
    }

    switch (address)
    {
        case SIWA_CSR_GPIO:

            *value =
                state->gpio;

            break;

        case SIWA_CSR_MTIMECMP_LOW:

            *value =
                state->mtimecmpLow;

            break;

        case SIWA_CSR_MTIME_LOW:

            *value =
                state->mtimeLow;

            break;

        case SIWA_CSR_MTIMECMP_HIGH:

            *value =
                state->mtimecmpHigh;

            break;

        case SIWA_CSR_MTIME_HIGH:

            *value =
                state->mtimeHigh;

            break;

        case SIWA_CSR_MSTATUS:

            *value =
                state->mstatus;

            break;

        case SIWA_CSR_MISA:

            *value =
                state->misa;

            break;

        case SIWA_CSR_MIE:

            *value =
                state->mie;

            break;

        case SIWA_CSR_MTVEC:

            *value =
                state->mtvec;

            break;

        case SIWA_CSR_MSCRATCH:

            *value =
                state->mscratch;

            break;

        case SIWA_CSR_MEPC:

            *value =
                state->mepc;

            break;

        case SIWA_CSR_MCAUSE:

            *value =
                state->mcause;

            break;

        case SIWA_CSR_MTVAL:

            *value =
                state->mtval;

            break;

        case SIWA_CSR_MIP:

            *value =
                state->mip;

            break;

        default:

            return
                SIWA_CSR_RESULT_UNKNOWN;
    }

    return
        SIWA_CSR_RESULT_OK;
}

SiwaMiniRVCsrResult
siwa_minirv_csr_write(
    SiwaMiniRVCsrState *state,
    uint32_t address,
    uint32_t value)
{
    if (state == NULL)
    {
        return
            SIWA_CSR_RESULT_UNKNOWN;
    }

    switch (address)
    {
        case SIWA_CSR_GPIO:

            state->gpio =
                siwa_apply_read_only_mask(
                    state->gpio,
                    value,
                    SIWA_CSR_GPIO_READ_ONLY_MASK);

            break;

        case SIWA_CSR_MTIMECMP_LOW:

            state->mtimecmpLow =
                value;

            break;

        case SIWA_CSR_MTIME_LOW:

            /*
             * CONFIRMED_SIWA:
             * mtime is writable in the validated implementation.
             */
            state->mtimeLow =
                value;

            break;

        case SIWA_CSR_MTIMECMP_HIGH:

            state->mtimecmpHigh =
                value;

            break;

        case SIWA_CSR_MTIME_HIGH:

            /*
             * CONFIRMED_SIWA:
             * mtime is writable in the validated implementation.
             */
            state->mtimeHigh =
                value;

            break;

        case SIWA_CSR_MSTATUS:

            state->mstatus =
                siwa_apply_read_only_mask(
                    state->mstatus,
                    value,
                    SIWA_CSR_MSTATUS_READ_ONLY_MASK);

            break;

        case SIWA_CSR_MISA:

            /*
             * CONFIRMED_SIWA:
             * misa is writable.
             */
            state->misa =
                value;

            break;

        case SIWA_CSR_MIE:

            state->mie =
                siwa_apply_read_only_mask(
                    state->mie,
                    value,
                    SIWA_CSR_MIE_READ_ONLY_MASK);

            break;

        case SIWA_CSR_MTVEC:

            state->mtvec =
                siwa_apply_read_only_mask(
                    state->mtvec,
                    value,
                    SIWA_CSR_MTVEC_READ_ONLY_MASK);

            break;

        case SIWA_CSR_MSCRATCH:

            state->mscratch =
                value;

            break;

        case SIWA_CSR_MEPC:

            state->mepc =
                siwa_apply_read_only_mask(
                    state->mepc,
                    value,
                    SIWA_CSR_MEPC_READ_ONLY_MASK);

            break;

        case SIWA_CSR_MCAUSE:

            state->mcause =
                value;

            break;

        case SIWA_CSR_MTVAL:

            state->mtval =
                value;

            break;

        case SIWA_CSR_MIP:

            /*
             * MEIP and MAIP will come from their respective
             * endpoint models.
             *
             * MTIP is refreshed from mtime/mtimecmp immediately
             * after this software-visible write.
             */
            state->mip =
                siwa_apply_read_only_mask(
                    state->mip,
                    value,
                    SIWA_CSR_MIP_READ_ONLY_MASK);

            break;

        default:

            return
                SIWA_CSR_RESULT_UNKNOWN;
    }

    siwa_minirv_csr_refresh_timer_pending(
        state);

    return
        SIWA_CSR_RESULT_OK;
}

void
siwa_minirv_csr_tick(
    SiwaMiniRVCsrState *state)
{
    uint32_t previousLow;

    if (state == NULL)
    {
        return;
    }

    previousLow =
        state->mtimeLow;

    state->mtimeLow++;

    if (state->mtimeLow <
        previousLow)
    {
        state->mtimeHigh++;
    }

    siwa_minirv_csr_refresh_timer_pending(
        state);
}

uint64_t
siwa_minirv_csr_get_mtime(
    const SiwaMiniRVCsrState *state)
{
    if (state == NULL)
    {
        return 0;
    }

    return
        ((uint64_t)state->mtimeHigh << 32)
        |
        (uint64_t)state->mtimeLow;
}

uint64_t
siwa_minirv_csr_get_mtimecmp(
    const SiwaMiniRVCsrState *state)
{
    if (state == NULL)
    {
        return 0;
    }

    return
        ((uint64_t)state->mtimecmpHigh << 32)
        |
        (uint64_t)state->mtimecmpLow;
}

int
siwa_minirv_csr_timer_interrupt_pending(
    const SiwaMiniRVCsrState *state)
{
    return
        state != NULL
        &&
        (state->mip & SIWA_MIP_MTIP) != 0;
}

int
siwa_minirv_csr_timer_interrupt_enabled(
    const SiwaMiniRVCsrState *state)
{
    return
        state != NULL
        &&
        (state->mip & SIWA_MIP_MTIP) != 0
        &&
        (state->mie & SIWA_MIE_MTIE) != 0
        &&
        (state->mstatus & SIWA_MSTATUS_MIE) != 0;
}

uint32_t
siwa_minirv_csr_enter_trap(
    SiwaMiniRVCsrState *state,
    uint32_t cause,
    uint32_t pc,
    uint32_t trapValue)
{
    uint32_t mstatus;

    uint32_t causeCode;

    int interrupt;

    if (state == NULL)
    {
        return 0;
    }

    mstatus =
        state->mstatus;

    /*
     * CONFIRMED_SIWA:
     *
     * Trap entry:
     *
     * MPP  <- Machine
     * MPIE <- previous MIE
     * MIE  <- 0
     */
    if ((mstatus &
         SIWA_MSTATUS_MIE) != 0)
    {
        mstatus |=
            SIWA_MSTATUS_MPIE;
    }
    else
    {
        mstatus &=
            ~SIWA_MSTATUS_MPIE;
    }

    mstatus &=
        ~SIWA_MSTATUS_MIE;

    mstatus &=
        ~SIWA_MSTATUS_MPP_MASK;

    mstatus |=
        SIWA_MSTATUS_MPP_M;

    state->mstatus =
        mstatus;

    /*
     * mepc is aligned to four bytes.
     */
    state->mepc =
        pc
        &
        ~SIWA_CSR_MEPC_READ_ONLY_MASK;

    state->mcause =
        cause;

    interrupt =
        (cause & 0x80000000u) != 0;

    causeCode =
        cause & 0x7FFFFFFFu;

    if (!interrupt)
    {
        switch (causeCode)
        {
            case 0u:
                /* Instruction address misaligned. */

            case 1u:
                /* Instruction access fault. */

            case 3u:
                /* Breakpoint. */

            case 4u:
                /* Load address misaligned. */

            case 6u:
                /* Store address misaligned. */

                state->mtval =
                    trapValue;

                break;

            default:

                /*
                 * The validated SIWA baseline does not update
                 * mtval for the remaining trap classes.
                 *
                 * Preserve the previous value.
                 */
                break;
        }
    }

    /*
     * mtvec is always direct because its low four bits are
     * masked by the current SIWA implementation.
     */
    return
        state->mtvec;
}

uint32_t
siwa_minirv_csr_mret(
    SiwaMiniRVCsrState *state)
{
    uint32_t mstatus;

    if (state == NULL)
    {
        return 0;
    }

    mstatus =
        state->mstatus;

    /*
     * MIE <- MPIE.
     */
    if ((mstatus &
         SIWA_MSTATUS_MPIE) != 0)
    {
        mstatus |=
            SIWA_MSTATUS_MIE;
    }
    else
    {
        mstatus &=
            ~SIWA_MSTATUS_MIE;
    }

    /*
     * MPIE <- 1.
     */
    mstatus |=
        SIWA_MSTATUS_MPIE;

    /*
     * RTL_COMPAT_QUIRK:
     *
     * The validated SIWA implementation retains
     * MPP=Machine during MRET.
     */
    mstatus &=
        ~SIWA_MSTATUS_MPP_MASK;

    mstatus |=
        SIWA_MSTATUS_MPP_M;

    state->mstatus =
        mstatus;

    return
        state->mepc
        &
        ~SIWA_CSR_MEPC_READ_ONLY_MASK;
}
