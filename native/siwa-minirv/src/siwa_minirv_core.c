#include "siwa_minirv_core.h"

#include <errno.h>
#include <stdlib.h>
#include <string.h>

/*
 * Upstream mini-rv32ima configuration.
 *
 * SIWA uses an architectural address base of 0x00000000 rather than
 * the upstream default 0x80000000.
 *
 * The local image covers the currently confirmed FETCH + DATA area.
 * Precise SIWA data-memory and peripheral routing is introduced in
 * stage 20.15-C and later.
 */

#define MINI_RV32_RAM_SIZE \
    SIWA_MINIRV_LOCAL_IMAGE_SIZE

#define MINIRV32_RAM_IMAGE_OFFSET \
    0x00000000u

/*
 * Use a standard variadic macro rather than the GNU-specific default
 * from upstream. This changes only the inclusion configuration and
 * does not modify mini-rv32ima.h.
 */
#define MINIRV32WARN(...) \
    ((void)0)

/*
 * Provide external linkage for the implementation compiled in this
 * translation unit.
 */
#define MINIRV32_DECORATE

#define MINIRV32_IMPLEMENTATION

#include "mini-rv32ima.h"

/*
 * Classification applied BEFORE MiniRV32IMAStep().
 *
 * This prevents upstream-only functionality from being executed as if
 * it were valid SIWA behavior.
 */

typedef enum
{
    SIWA_POLICY_EXECUTE = 0,

    SIWA_POLICY_WFI_NOP,

    SIWA_POLICY_SYSTEM_PENDING,

    SIWA_POLICY_UNSUPPORTED

} SiwaInstructionPolicy;

struct SiwaMiniRVCore
{
    struct MiniRV32IMAState cpu;

    uint8_t image[SIWA_MINIRV_LOCAL_IMAGE_SIZE];

    size_t loadedSize;

    uint64_t retiredInstructions;

    uint32_t lastInstruction;

    uint32_t lastPc;

    SiwaMiniRVStopReason stopReason;
};

static uint32_t
siwa_load_u32_le(
    const uint8_t *data)
{
    return
        ((uint32_t)data[0])
        |
        ((uint32_t)data[1] << 8)
        |
        ((uint32_t)data[2] << 16)
        |
        ((uint32_t)data[3] << 24);
}

static void
siwa_increment_cycle(
    struct MiniRV32IMAState *state)
{
    uint32_t previous =
        state->cyclel;

    state->cyclel++;

    if (state->cyclel < previous)
    {
        state->cycleh++;
    }
}

static int
siwa_is_valid_branch(
    uint32_t funct3)
{
    switch (funct3)
    {
        case 0:
        case 1:
        case 4:
        case 5:
        case 6:
        case 7:
            return 1;

        default:
            return 0;
    }
}

static int
siwa_is_valid_load(
    uint32_t funct3)
{
    switch (funct3)
    {
        case 0:
        case 1:
        case 2:
        case 4:
        case 5:
            return 1;

        default:
            return 0;
    }
}

static int
siwa_is_valid_store(
    uint32_t funct3)
{
    return
        funct3 == 0
        || funct3 == 1
        || funct3 == 2;
}

static int
siwa_is_valid_op_imm(
    uint32_t instruction)
{
    uint32_t funct3 =
        (instruction >> 12) & 0x7u;

    uint32_t funct7 =
        (instruction >> 25) & 0x7Fu;

    switch (funct3)
    {
        /*
         * ADDI, SLTI, SLTIU, XORI, ORI, ANDI
         */
        case 0:
        case 2:
        case 3:
        case 4:
        case 6:
        case 7:
            return 1;

        /*
         * SLLI
         */
        case 1:
            return funct7 == 0x00u;

        /*
         * SRLI / SRAI
         */
        case 5:
            return
                funct7 == 0x00u
                || funct7 == 0x20u;

        default:
            return 0;
    }
}

static int
siwa_is_valid_op(
    uint32_t instruction)
{
    uint32_t funct3 =
        (instruction >> 12) & 0x7u;

    uint32_t funct7 =
        (instruction >> 25) & 0x7Fu;

    /*
     * Explicitly reject the RV32M encoding group.
     */
    if (funct7 == 0x01u)
    {
        return 0;
    }

    switch (funct3)
    {
        /*
         * ADD / SUB
         */
        case 0:
            return
                funct7 == 0x00u
                || funct7 == 0x20u;

        /*
         * SLL
         * SLT
         * SLTU
         * XOR
         * OR
         * AND
         */
        case 1:
        case 2:
        case 3:
        case 4:
        case 6:
        case 7:
            return funct7 == 0x00u;

        /*
         * SRL / SRA
         */
        case 5:
            return
                funct7 == 0x00u
                || funct7 == 0x20u;

        default:
            return 0;
    }
}

static SiwaInstructionPolicy
siwa_classify_instruction(
    uint32_t instruction)
{
    uint32_t opcode =
        instruction & 0x7Fu;

    uint32_t funct3 =
        (instruction >> 12) & 0x7u;

    /*
     * SIWA current baseline does not support compressed
     * instructions.
     */
    if ((instruction & 0x3u) != 0x3u)
    {
        return SIWA_POLICY_UNSUPPORTED;
    }

    switch (opcode)
    {
        /*
         * LUI
         */
        case 0x37:
            return SIWA_POLICY_EXECUTE;

        /*
         * AUIPC
         */
        case 0x17:
            return SIWA_POLICY_EXECUTE;

        /*
         * JAL
         */
        case 0x6F:
            return SIWA_POLICY_EXECUTE;

        /*
         * JALR
         */
        case 0x67:
            return
                funct3 == 0
                ? SIWA_POLICY_EXECUTE
                : SIWA_POLICY_UNSUPPORTED;

        /*
         * Branches
         */
        case 0x63:
            return
                siwa_is_valid_branch(funct3)
                ? SIWA_POLICY_EXECUTE
                : SIWA_POLICY_UNSUPPORTED;

        /*
         * Loads
         */
        case 0x03:
            return
                siwa_is_valid_load(funct3)
                ? SIWA_POLICY_EXECUTE
                : SIWA_POLICY_UNSUPPORTED;

        /*
         * Stores
         */
        case 0x23:
            return
                siwa_is_valid_store(funct3)
                ? SIWA_POLICY_EXECUTE
                : SIWA_POLICY_UNSUPPORTED;

        /*
         * OP-IMM
         */
        case 0x13:
            return
                siwa_is_valid_op_imm(instruction)
                ? SIWA_POLICY_EXECUTE
                : SIWA_POLICY_UNSUPPORTED;

        /*
         * OP
         *
         * Includes explicit filtering of RV32M.
         */
        case 0x33:
            return
                siwa_is_valid_op(instruction)
                ? SIWA_POLICY_EXECUTE
                : SIWA_POLICY_UNSUPPORTED;

        /*
         * FENCE / FENCE.I
         *
         * Upstream treats this opcode as a no-op, but the current
         * SIWA baseline does not support either instruction.
         */
        case 0x0F:
            return SIWA_POLICY_UNSUPPORTED;

        /*
         * RV32A
         */
        case 0x2F:
            return SIWA_POLICY_UNSUPPORTED;

        /*
         * SYSTEM / Zicsr
         */
        case 0x73:
        {
            /*
             * WFI
             *
             * Current SIWA behavior:
             * functional NOP.
             */
            if (instruction == 0x10500073u)
            {
                return SIWA_POLICY_WFI_NOP;
            }

            /*
             * ECALL
             */
            if (instruction == 0x00000073u)
            {
                return SIWA_POLICY_SYSTEM_PENDING;
            }

            /*
             * EBREAK
             */
            if (instruction == 0x00100073u)
            {
                return SIWA_POLICY_SYSTEM_PENDING;
            }

            /*
             * MRET
             */
            if (instruction == 0x30200073u)
            {
                return SIWA_POLICY_SYSTEM_PENDING;
            }

            /*
             * CSRRW, CSRRS, CSRRC,
             * CSRRWI, CSRRSI, CSRRCI
             *
             * They belong to the SIWA instruction baseline, but the
             * exact CSR behavior is deliberately deferred until the
             * SIWA CSR stage.
             */
            switch (funct3)
            {
                case 1:
                case 2:
                case 3:
                case 5:
                case 6:
                case 7:
                    return SIWA_POLICY_SYSTEM_PENDING;

                default:
                    return SIWA_POLICY_UNSUPPORTED;
            }
        }

        default:
            return SIWA_POLICY_UNSUPPORTED;
    }
}

SiwaMiniRVCore *
siwa_minirv_core_create(void)
{
    SiwaMiniRVCore *core =
        calloc(
            1,
            sizeof(*core));

    if (core == NULL)
    {
        return NULL;
    }

    siwa_minirv_core_reset(core);

    return core;
}

void
siwa_minirv_core_destroy(
    SiwaMiniRVCore *core)
{
    free(core);
}

void
siwa_minirv_core_reset(
    SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return;
    }

    memset(
        &core->cpu,
        0,
        sizeof(core->cpu));

    /*
     * CONFIRMED_SIWA
     *
     * Reset vector / initial PC.
     */
    core->cpu.pc =
        SIWA_MINIRV_FETCH_START;

    /*
     * mini-rv32ima stores privilege in extraflags bits 0..1.
     *
     * Start the functional model in machine mode.
     */
    core->cpu.extraflags = 3u;

    core->retiredInstructions = 0;

    core->lastInstruction = 0;

    core->lastPc =
        SIWA_MINIRV_FETCH_START;

    core->stopReason =
        SIWA_MINIRV_STOP_NONE;
}

int
siwa_minirv_core_load_binary(
    SiwaMiniRVCore *core,
    const char *path,
    size_t *loadedSize,
    char *errorMessage,
    size_t errorMessageSize)
{
    FILE *file;

    long fileSize;

    size_t readCount;

    if (loadedSize != NULL)
    {
        *loadedSize = 0;
    }

    if (core == NULL || path == NULL)
    {
        if (errorMessage != NULL && errorMessageSize > 0)
        {
            snprintf(
                errorMessage,
                errorMessageSize,
                "Invalid SIWA MiniRV load arguments.");
        }

        return 0;
    }

    file =
        fopen(
            path,
            "rb");

    if (file == NULL)
    {
        if (errorMessage != NULL && errorMessageSize > 0)
        {
            snprintf(
                errorMessage,
                errorMessageSize,
                "Unable to open '%s': %s",
                path,
                strerror(errno));
        }

        return 0;
    }

    if (fseek(
            file,
            0,
            SEEK_END) != 0)
    {
        fclose(file);

        if (errorMessage != NULL && errorMessageSize > 0)
        {
            snprintf(
                errorMessage,
                errorMessageSize,
                "Unable to determine binary size.");
        }

        return 0;
    }

    fileSize =
        ftell(file);

    if (fileSize < 0)
    {
        fclose(file);

        if (errorMessage != NULL && errorMessageSize > 0)
        {
            snprintf(
                errorMessage,
                errorMessageSize,
                "Unable to determine binary size.");
        }

        return 0;
    }

    if ((unsigned long)fileSize >
        SIWA_MINIRV_LOCAL_IMAGE_SIZE)
    {
        fclose(file);

        if (errorMessage != NULL && errorMessageSize > 0)
        {
            snprintf(
                errorMessage,
                errorMessageSize,
                "Binary is too large for the current SIWA local "
                "image: %ld bytes > %u bytes.",
                fileSize,
                SIWA_MINIRV_LOCAL_IMAGE_SIZE);
        }

        return 0;
    }

    rewind(file);

    memset(
        core->image,
        0,
        sizeof(core->image));

    readCount =
        fread(
            core->image,
            1,
            (size_t)fileSize,
            file);

    if (readCount != (size_t)fileSize)
    {
        fclose(file);

        if (errorMessage != NULL && errorMessageSize > 0)
        {
            snprintf(
                errorMessage,
                errorMessageSize,
                "Unable to read complete binary image.");
        }

        return 0;
    }

    fclose(file);

    core->loadedSize =
        readCount;

    siwa_minirv_core_reset(core);

    if (loadedSize != NULL)
    {
        *loadedSize =
            readCount;
    }

    return 1;
}

int
siwa_minirv_core_step(
    SiwaMiniRVCore *core)
{
    uint32_t pc;

    uint32_t instruction;

    SiwaInstructionPolicy policy;

    int32_t upstreamResult;

    if (core == NULL)
    {
        return 0;
    }

    core->stopReason =
        SIWA_MINIRV_STOP_NONE;

    pc =
        core->cpu.pc;

    core->lastPc =
        pc;

    /*
     * SIWA instruction alignment.
     */
    if ((pc & 0x3u) != 0)
    {
        core->stopReason =
            SIWA_MINIRV_STOP_FETCH_MISALIGNED;

        return 0;
    }

    /*
     * A complete 32-bit instruction must fit inside FETCH.
     *
     * Since PC is uint32_t and FETCH starts at 0x00000000,
     * no explicit lower-bound comparison is required.
     */
    if (pc > (SIWA_MINIRV_FETCH_END - 3u))
    {
        core->stopReason =
            SIWA_MINIRV_STOP_FETCH_ACCESS_FAULT;

        return 0;
    }

    instruction =
        siwa_load_u32_le(
            &core->image[pc]);

    core->lastInstruction =
        instruction;

    policy =
        siwa_classify_instruction(
            instruction);

    if (policy == SIWA_POLICY_UNSUPPORTED)
    {
        core->stopReason =
            SIWA_MINIRV_STOP_UNSUPPORTED_INSTRUCTION;

        return 0;
    }

    if (policy == SIWA_POLICY_SYSTEM_PENDING)
    {
        core->stopReason =
            SIWA_MINIRV_STOP_SYSTEM_PENDING;

        return 0;
    }

    if (policy == SIWA_POLICY_WFI_NOP)
    {
        /*
         * CONFIRMED_SIWA
         *
         * WFI behaves as a functional NOP in the current SIWA
         * architecture.
         */

        siwa_increment_cycle(
            &core->cpu);

        core->cpu.pc =
            pc + 4u;

        core->cpu.regs[0] = 0;

        core->retiredInstructions++;

        return 1;
    }

    /*
     * Execute exactly one upstream instruction.
     *
     * elapsedUs = 0:
     * Stage 20.15-B does not advance the upstream timer model.
     *
     * count = 1:
     * The SIWA wrapper validates every instruction before allowing
     * upstream execution.
     */
    upstreamResult =
        MiniRV32IMAStep(
            &core->cpu,
            core->image,
            0,
            0,
            1);

    if (upstreamResult != 0)
    {
        core->stopReason =
            SIWA_MINIRV_STOP_UPSTREAM;

        return 0;
    }

    /*
     * Architectural x0 protection.
     */
    core->cpu.regs[0] = 0;

    core->retiredInstructions++;

    return 1;
}

SiwaMiniRVRunResult
siwa_minirv_core_run(
    SiwaMiniRVCore *core,
    uint64_t maxInstructions)
{
    SiwaMiniRVRunResult result;

    memset(
        &result,
        0,
        sizeof(result));

    if (core == NULL)
    {
        result.reason =
            SIWA_MINIRV_STOP_UPSTREAM;

        return result;
    }

    while (core->retiredInstructions <
           maxInstructions)
    {
        if (!siwa_minirv_core_step(core))
        {
            break;
        }
    }

    if (core->stopReason ==
            SIWA_MINIRV_STOP_NONE
        &&
        core->retiredInstructions >=
            maxInstructions)
    {
        core->stopReason =
            SIWA_MINIRV_STOP_STEP_LIMIT;
    }

    result.reason =
        core->stopReason;

    result.retiredInstructions =
        core->retiredInstructions;

    result.pc =
        core->cpu.pc;

    result.instruction =
        core->lastInstruction;

    return result;
}

uint32_t
siwa_minirv_core_get_pc(
    const SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return 0;
    }

    return core->cpu.pc;
}

uint32_t
siwa_minirv_core_get_register(
    const SiwaMiniRVCore *core,
    unsigned int index)
{
    if (core == NULL || index >= 32)
    {
        return 0;
    }

    return core->cpu.regs[index];
}

uint64_t
siwa_minirv_core_get_retired(
    const SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return 0;
    }

    return core->retiredInstructions;
}

uint32_t
siwa_minirv_core_get_last_instruction(
    const SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return 0;
    }

    return core->lastInstruction;
}

SiwaMiniRVStopReason
siwa_minirv_core_get_stop_reason(
    const SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return SIWA_MINIRV_STOP_UPSTREAM;
    }

    return core->stopReason;
}

const char *
siwa_minirv_stop_reason_name(
    SiwaMiniRVStopReason reason)
{
    switch (reason)
    {
        case SIWA_MINIRV_STOP_NONE:
            return "NONE";

        case SIWA_MINIRV_STOP_STEP_LIMIT:
            return "STEP_LIMIT";

        case SIWA_MINIRV_STOP_FETCH_ACCESS_FAULT:
            return "FETCH_ACCESS_FAULT";

        case SIWA_MINIRV_STOP_FETCH_MISALIGNED:
            return "FETCH_MISALIGNED";

        case SIWA_MINIRV_STOP_UNSUPPORTED_INSTRUCTION:
            return "UNSUPPORTED_INSTRUCTION";

        case SIWA_MINIRV_STOP_SYSTEM_PENDING:
            return "SYSTEM_PENDING";

        case SIWA_MINIRV_STOP_UPSTREAM:
            return "UPSTREAM_STOP";

        default:
            return "UNKNOWN";
    }
}

static void
siwa_store_test_word(
    SiwaMiniRVCore *core,
    uint32_t address,
    uint32_t value)
{
    core->image[address + 0] =
        (uint8_t)(value & 0xFFu);

    core->image[address + 1] =
        (uint8_t)((value >> 8) & 0xFFu);

    core->image[address + 2] =
        (uint8_t)((value >> 16) & 0xFFu);

    core->image[address + 3] =
        (uint8_t)((value >> 24) & 0xFFu);
}

int
siwa_minirv_core_self_test(
    FILE *output)
{
    SiwaMiniRVCore *core;

    int success = 1;

    if (output == NULL)
    {
        output = stdout;
    }

    core =
        siwa_minirv_core_create();

    if (core == NULL)
    {
        fprintf(
            output,
            "[FAILED] Unable to allocate SIWA MiniRV core.\n");

        return 1;
    }

    fprintf(
        output,
        "SIWA MiniRV core self-test\n");

    fprintf(
        output,
        "--------------------------\n");

    fprintf(
        output,
        "reset PC: 0x%08X\n",
        siwa_minirv_core_get_pc(core));

    if (siwa_minirv_core_get_pc(core) !=
        SIWA_MINIRV_FETCH_START)
    {
        fprintf(
            output,
            "[FAILED] Reset PC is incorrect.\n");

        success = 0;
    }

    /*
     * addi x1, x0, 5
     */
    siwa_store_test_word(
        core,
        0x00000000u,
        0x00500093u);

    /*
     * addi x2, x1, 3
     */
    siwa_store_test_word(
        core,
        0x00000004u,
        0x00308113u);

    /*
     * add x3, x1, x2
     */
    siwa_store_test_word(
        core,
        0x00000008u,
        0x002081B3u);

    /*
     * wfi
     *
     * SIWA must treat this as a functional NOP.
     */
    siwa_store_test_word(
        core,
        0x0000000Cu,
        0x10500073u);

    if (!siwa_minirv_core_step(core)
        ||
        !siwa_minirv_core_step(core)
        ||
        !siwa_minirv_core_step(core)
        ||
        !siwa_minirv_core_step(core))
    {
        fprintf(
            output,
            "[FAILED] Basic instruction execution stopped unexpectedly.\n");

        success = 0;
    }

    fprintf(
        output,
        "x1: %u\n",
        siwa_minirv_core_get_register(
            core,
            1));

    fprintf(
        output,
        "x2: %u\n",
        siwa_minirv_core_get_register(
            core,
            2));

    fprintf(
        output,
        "x3: %u\n",
        siwa_minirv_core_get_register(
            core,
            3));

    fprintf(
        output,
        "PC after WFI: 0x%08X\n",
        siwa_minirv_core_get_pc(core));

    if (siwa_minirv_core_get_register(
            core,
            1) != 5u)
    {
        success = 0;
    }

    if (siwa_minirv_core_get_register(
            core,
            2) != 8u)
    {
        success = 0;
    }

    if (siwa_minirv_core_get_register(
            core,
            3) != 13u)
    {
        success = 0;
    }

    if (siwa_minirv_core_get_pc(core) !=
        0x00000010u)
    {
        fprintf(
            output,
            "[FAILED] WFI did not behave as SIWA NOP.\n");

        success = 0;
    }

    /*
     * RV32M test:
     *
     * mul x3, x1, x2
     */
    siwa_minirv_core_reset(core);

    siwa_store_test_word(
        core,
        0x00000000u,
        0x022081B3u);

    if (siwa_minirv_core_step(core))
    {
        fprintf(
            output,
            "[FAILED] RV32M instruction was executed.\n");

        success = 0;
    }
    else if (siwa_minirv_core_get_stop_reason(core) !=
             SIWA_MINIRV_STOP_UNSUPPORTED_INSTRUCTION)
    {
        fprintf(
            output,
            "[FAILED] RV32M rejection reason is incorrect.\n");

        success = 0;
    }
    else
    {
        fprintf(
            output,
            "RV32M rejection: SUCCESS\n");
    }

    /*
     * RV32A opcode.
     */
    siwa_minirv_core_reset(core);

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0000002Fu);

    if (siwa_minirv_core_step(core))
    {
        fprintf(
            output,
            "[FAILED] RV32A instruction was executed.\n");

        success = 0;
    }
    else if (siwa_minirv_core_get_stop_reason(core) !=
             SIWA_MINIRV_STOP_UNSUPPORTED_INSTRUCTION)
    {
        success = 0;
    }
    else
    {
        fprintf(
            output,
            "RV32A rejection: SUCCESS\n");
    }

    /*
     * FENCE
     */
    siwa_minirv_core_reset(core);

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0000000Fu);

    if (siwa_minirv_core_step(core))
    {
        fprintf(
            output,
            "[FAILED] FENCE was executed.\n");

        success = 0;
    }
    else if (siwa_minirv_core_get_stop_reason(core) !=
             SIWA_MINIRV_STOP_UNSUPPORTED_INSTRUCTION)
    {
        success = 0;
    }
    else
    {
        fprintf(
            output,
            "FENCE rejection: SUCCESS\n");
    }

    /*
     * Misaligned FETCH.
     */
    siwa_minirv_core_reset(core);

    core->cpu.pc =
        0x00000002u;

    if (siwa_minirv_core_step(core))
    {
        fprintf(
            output,
            "[FAILED] Misaligned FETCH was executed.\n");

        success = 0;
    }
    else if (siwa_minirv_core_get_stop_reason(core) !=
             SIWA_MINIRV_STOP_FETCH_MISALIGNED)
    {
        success = 0;
    }
    else
    {
        fprintf(
            output,
            "Misaligned FETCH rejection: SUCCESS\n");
    }

    /*
     * FETCH outside SIWA fetch region.
     */
    siwa_minirv_core_reset(core);

    core->cpu.pc =
        0x00000800u;

    if (siwa_minirv_core_step(core))
    {
        fprintf(
            output,
            "[FAILED] Out-of-range FETCH was executed.\n");

        success = 0;
    }
    else if (siwa_minirv_core_get_stop_reason(core) !=
             SIWA_MINIRV_STOP_FETCH_ACCESS_FAULT)
    {
        success = 0;
    }
    else
    {
        fprintf(
            output,
            "FETCH range rejection: SUCCESS\n");
    }

    fprintf(
        output,
        "RESULT: %s\n",
        success
            ? "SUCCESS"
            : "FAILED");

    siwa_minirv_core_destroy(core);

    return success
        ? 0
        : 1;
}
