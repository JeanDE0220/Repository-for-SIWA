#include "siwa_minirv_core.h"

#include <errno.h>
#include <stdlib.h>
#include <string.h>

/*
 * Upstream mini-rv32ima configuration.
 *
 * SIWA uses architectural address 0x00000000 as the local image base.
 *
 * The upstream implementation performs a conservative RAM_SIZE-3
 * boundary test before it decodes whether a LOAD/STORE is 1, 2 or
 * 4 bytes wide. Therefore the host-side storage contains four
 * non-architectural compatibility bytes after 0x00001FFF.
 *
 * The SIWA wrapper validates every architectural data access first, so
 * those compatibility bytes can never be reached by a valid SIWA
 * LOAD/STORE.
 */

#define MINI_RV32_RAM_SIZE \
    SIWA_MINIRV_UPSTREAM_STORAGE_SIZE

#define MINIRV32_RAM_IMAGE_OFFSET \
    0x00000000u

/*
 * Stage 20.15-C does not expose upstream CLINT/generic MMIO behavior.
 * Peripheral routing is implemented explicitly in later SIWA stages.
 */
#define MINIRV32_MMIO_RANGE(n) \
    (0)

/*
 * Do not modify upstream just to silence its GNU-style warning macro.
 */
#define MINIRV32WARN(...) \
    ((void)0)

/*
 * Route all upstream local-memory accesses through explicit
 * little-endian SIWA host helpers.
 */
#define MINIRV32_CUSTOM_MEMORY_BUS

#define MINIRV32_LOAD4(ofs) \
    siwa_minirv_memory_load4( \
        image, \
        (uint32_t)(ofs))

#define MINIRV32_LOAD2(ofs) \
    siwa_minirv_memory_load2( \
        image, \
        (uint32_t)(ofs))

#define MINIRV32_LOAD1(ofs) \
    siwa_minirv_memory_load1( \
        image, \
        (uint32_t)(ofs))

#define MINIRV32_LOAD2_SIGNED(ofs) \
    siwa_minirv_memory_load2_signed( \
        image, \
        (uint32_t)(ofs))

#define MINIRV32_LOAD1_SIGNED(ofs) \
    siwa_minirv_memory_load1_signed( \
        image, \
        (uint32_t)(ofs))

#define MINIRV32_STORE4(ofs, val) \
    siwa_minirv_memory_store4( \
        image, \
        (uint32_t)(ofs), \
        (uint32_t)(val))

#define MINIRV32_STORE2(ofs, val) \
    siwa_minirv_memory_store2( \
        image, \
        (uint32_t)(ofs), \
        (uint32_t)(val))

#define MINIRV32_STORE1(ofs, val) \
    siwa_minirv_memory_store1( \
        image, \
        (uint32_t)(ofs), \
        (uint32_t)(val))

/*
 * Compile one upstream implementation in this translation unit.
 */
#define MINIRV32_DECORATE
#define MINIRV32_IMPLEMENTATION

#include "mini-rv32ima.h"

typedef enum
{
    SIWA_POLICY_EXECUTE = 0,

    SIWA_POLICY_WFI_NOP,

    SIWA_POLICY_SYSTEM_PENDING,

    SIWA_POLICY_UNSUPPORTED

} SiwaInstructionPolicy;

typedef struct
{
    int present;

    int store;

    uint32_t address;

    SiwaMiniRVMemoryWidth width;

} SiwaDecodedMemoryAccess;

struct SiwaMiniRVCore
{
    struct MiniRV32IMAState cpu;

    uint8_t image[SIWA_MINIRV_UPSTREAM_STORAGE_SIZE];

    size_t loadedSize;

    uint64_t retiredInstructions;

    uint32_t lastInstruction;

    uint32_t lastPc;

    SiwaMiniRVStopReason stopReason;

    int trapPending;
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

static int32_t
siwa_sign_extend_12(
    uint32_t value)
{
    value &=
        0x00000FFFu;

    if ((value & 0x00000800u) != 0)
    {
        value |=
            0xFFFFF000u;
    }

    return
        (int32_t)value;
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

static void
siwa_record_trap(
    SiwaMiniRVCore *core,
    uint32_t cause,
    uint32_t mtval)
{
    core->trapPending =
        1;

    core->cpu.mcause =
        cause;

    core->cpu.mepc =
        core->cpu.pc;

    core->cpu.mtval =
        mtval;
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
        case 0:
        case 2:
        case 3:
        case 4:
        case 6:
        case 7:
            return 1;

        case 1:
            return
                funct7 == 0x00u;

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
     * RV32M is not part of the current SIWA hardware baseline.
     */
    if (funct7 == 0x01u)
    {
        return 0;
    }

    switch (funct3)
    {
        case 0:
            return
                funct7 == 0x00u
                || funct7 == 0x20u;

        case 1:
        case 2:
        case 3:
        case 4:
        case 6:
        case 7:
            return
                funct7 == 0x00u;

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

    if ((instruction & 0x3u) != 0x3u)
    {
        return
            SIWA_POLICY_UNSUPPORTED;
    }

    switch (opcode)
    {
        case 0x37:
        case 0x17:
        case 0x6F:
            return
                SIWA_POLICY_EXECUTE;

        case 0x67:
            return
                funct3 == 0
                ? SIWA_POLICY_EXECUTE
                : SIWA_POLICY_UNSUPPORTED;

        case 0x63:
            return
                siwa_is_valid_branch(
                    funct3)
                ? SIWA_POLICY_EXECUTE
                : SIWA_POLICY_UNSUPPORTED;

        case 0x03:
            return
                siwa_is_valid_load(
                    funct3)
                ? SIWA_POLICY_EXECUTE
                : SIWA_POLICY_UNSUPPORTED;

        case 0x23:
            return
                siwa_is_valid_store(
                    funct3)
                ? SIWA_POLICY_EXECUTE
                : SIWA_POLICY_UNSUPPORTED;

        case 0x13:
            return
                siwa_is_valid_op_imm(
                    instruction)
                ? SIWA_POLICY_EXECUTE
                : SIWA_POLICY_UNSUPPORTED;

        case 0x33:
            return
                siwa_is_valid_op(
                    instruction)
                ? SIWA_POLICY_EXECUTE
                : SIWA_POLICY_UNSUPPORTED;

        /*
         * FENCE / FENCE.I are not implemented by current SIWA.
         */
        case 0x0F:
            return
                SIWA_POLICY_UNSUPPORTED;

        /*
         * RV32A is not implemented by current SIWA.
         */
        case 0x2F:
            return
                SIWA_POLICY_UNSUPPORTED;

        case 0x73:
        {
            if (instruction == 0x10500073u)
            {
                /*
                 * CONFIRMED_SIWA:
                 * WFI is a functional NOP.
                 */
                return
                    SIWA_POLICY_WFI_NOP;
            }

            if (instruction == 0x00000073u
                || instruction == 0x00100073u
                || instruction == 0x30200073u)
            {
                return
                    SIWA_POLICY_SYSTEM_PENDING;
            }

            switch (funct3)
            {
                case 1:
                case 2:
                case 3:
                case 5:
                case 6:
                case 7:
                    return
                        SIWA_POLICY_SYSTEM_PENDING;

                default:
                    return
                        SIWA_POLICY_UNSUPPORTED;
            }
        }

        default:
            return
                SIWA_POLICY_UNSUPPORTED;
    }
}

static int
siwa_decode_memory_access(
    const SiwaMiniRVCore *core,
    uint32_t instruction,
    SiwaDecodedMemoryAccess *access)
{
    uint32_t opcode =
        instruction & 0x7Fu;

    uint32_t funct3 =
        (instruction >> 12) & 0x7u;

    uint32_t rs1Index =
        (instruction >> 15) & 0x1Fu;

    uint32_t base =
        core->cpu.regs[rs1Index];

    int32_t immediate;

    memset(
        access,
        0,
        sizeof(*access));

    if (opcode == 0x03u)
    {
        access->present =
            1;

        access->store =
            0;

        switch (funct3)
        {
            case 0:
            case 4:
                access->width =
                    SIWA_MINIRV_MEMORY_WIDTH_BYTE;
                break;

            case 1:
            case 5:
                access->width =
                    SIWA_MINIRV_MEMORY_WIDTH_HALF;
                break;

            case 2:
                access->width =
                    SIWA_MINIRV_MEMORY_WIDTH_WORD;
                break;

            default:
                return 0;
        }

        immediate =
            siwa_sign_extend_12(
                instruction >> 20);

        access->address =
            base
            + (uint32_t)immediate;

        return 1;
    }

    if (opcode == 0x23u)
    {
        uint32_t immediate12 =
            ((instruction >> 7) & 0x1Fu)
            |
            (((instruction >> 25) & 0x7Fu) << 5);

        access->present =
            1;

        access->store =
            1;

        switch (funct3)
        {
            case 0:
                access->width =
                    SIWA_MINIRV_MEMORY_WIDTH_BYTE;
                break;

            case 1:
                access->width =
                    SIWA_MINIRV_MEMORY_WIDTH_HALF;
                break;

            case 2:
                access->width =
                    SIWA_MINIRV_MEMORY_WIDTH_WORD;
                break;

            default:
                return 0;
        }

        immediate =
            siwa_sign_extend_12(
                immediate12);

        access->address =
            base
            + (uint32_t)immediate;

        return 1;
    }

    return 1;
}

static int
siwa_validate_memory_access(
    SiwaMiniRVCore *core,
    uint32_t instruction)
{
    SiwaDecodedMemoryAccess access;

    SiwaMiniRVMemoryValidation validation;

    uint32_t cause;

    if (!siwa_decode_memory_access(
            core,
            instruction,
            &access))
    {
        core->stopReason =
            SIWA_MINIRV_STOP_UNSUPPORTED_INSTRUCTION;

        return 0;
    }

    if (!access.present)
    {
        return 1;
    }

    validation =
        siwa_minirv_memory_validate_data(
            access.address,
            access.width);

    if (validation.valid)
    {
        return 1;
    }

    if (access.store)
    {
        cause =
            validation.fault ==
                SIWA_MINIRV_MEMORY_FAULT_MISALIGNED
            ? SIWA_MINIRV_TRAP_STORE_ADDRESS_MISALIGNED
            : SIWA_MINIRV_TRAP_STORE_ACCESS_FAULT;
    }
    else
    {
        cause =
            validation.fault ==
                SIWA_MINIRV_MEMORY_FAULT_MISALIGNED
            ? SIWA_MINIRV_TRAP_LOAD_ADDRESS_MISALIGNED
            : SIWA_MINIRV_TRAP_LOAD_ACCESS_FAULT;
    }

    siwa_record_trap(
        core,
        cause,
        validation.address);

    core->stopReason =
        SIWA_MINIRV_STOP_TRAP;

    return 0;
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

    siwa_minirv_core_reset(
        core);

    return core;
}

void
siwa_minirv_core_destroy(
    SiwaMiniRVCore *core)
{
    free(
        core);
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

    core->cpu.pc =
        SIWA_MINIRV_FETCH_START;

    /*
     * mini-rv32ima uses extraflags bits 0..1 for privilege.
     * Start this functional model in machine mode.
     */
    core->cpu.extraflags =
        3u;

    core->retiredInstructions =
        0;

    core->lastInstruction =
        0;

    core->lastPc =
        SIWA_MINIRV_FETCH_START;

    core->stopReason =
        SIWA_MINIRV_STOP_NONE;

    core->trapPending =
        0;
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
        *loadedSize =
            0;
    }

    if (core == NULL
        || path == NULL)
    {
        if (errorMessage != NULL
            && errorMessageSize > 0)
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
        if (errorMessage != NULL
            && errorMessageSize > 0)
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
        fclose(
            file);

        if (errorMessage != NULL
            && errorMessageSize > 0)
        {
            snprintf(
                errorMessage,
                errorMessageSize,
                "Unable to determine binary size.");
        }

        return 0;
    }

    fileSize =
        ftell(
            file);

    if (fileSize < 0)
    {
        fclose(
            file);

        if (errorMessage != NULL
            && errorMessageSize > 0)
        {
            snprintf(
                errorMessage,
                errorMessageSize,
                "Unable to determine binary size.");
        }

        return 0;
    }

    /*
     * The compatibility padding is not part of the architectural
     * binary image and therefore cannot be populated from program.bin.
     */
    if ((unsigned long)fileSize >
        SIWA_MINIRV_LOCAL_IMAGE_SIZE)
    {
        fclose(
            file);

        if (errorMessage != NULL
            && errorMessageSize > 0)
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

    rewind(
        file);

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

    if (readCount !=
        (size_t)fileSize)
    {
        fclose(
            file);

        if (errorMessage != NULL
            && errorMessageSize > 0)
        {
            snprintf(
                errorMessage,
                errorMessageSize,
                "Unable to read complete binary image.");
        }

        return 0;
    }

    fclose(
        file);

    core->loadedSize =
        readCount;

    siwa_minirv_core_reset(
        core);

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

    SiwaMiniRVMemoryValidation fetchValidation;

    int32_t upstreamResult;

    if (core == NULL)
    {
        return 0;
    }

    core->stopReason =
        SIWA_MINIRV_STOP_NONE;

    core->trapPending =
        0;

    core->lastInstruction =
        0;

    pc =
        core->cpu.pc;

    core->lastPc =
        pc;

    fetchValidation =
        siwa_minirv_memory_validate_fetch(
            pc);

    if (!fetchValidation.valid)
    {
        if (fetchValidation.fault ==
            SIWA_MINIRV_MEMORY_FAULT_MISALIGNED)
        {
            siwa_record_trap(
                core,
                SIWA_MINIRV_TRAP_INSTRUCTION_ADDRESS_MISALIGNED,
                pc);

            core->stopReason =
                SIWA_MINIRV_STOP_FETCH_MISALIGNED;
        }
        else
        {
            siwa_record_trap(
                core,
                SIWA_MINIRV_TRAP_INSTRUCTION_ACCESS_FAULT,
                pc);

            core->stopReason =
                SIWA_MINIRV_STOP_FETCH_ACCESS_FAULT;
        }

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

    if (policy ==
        SIWA_POLICY_UNSUPPORTED)
    {
        core->stopReason =
            SIWA_MINIRV_STOP_UNSUPPORTED_INSTRUCTION;

        return 0;
    }

    if (policy ==
        SIWA_POLICY_SYSTEM_PENDING)
    {
        core->stopReason =
            SIWA_MINIRV_STOP_SYSTEM_PENDING;

        return 0;
    }

    if (policy ==
        SIWA_POLICY_WFI_NOP)
    {
        siwa_increment_cycle(
            &core->cpu);

        core->cpu.pc =
            pc + 4u;

        core->cpu.regs[0] =
            0;

        core->retiredInstructions++;

        return 1;
    }

    /*
     * LOAD/STORE effective address, width, alignment and local DATA
     * permissions are validated before upstream execution.
     */
    if (!siwa_validate_memory_access(
            core,
            instruction))
    {
        return 0;
    }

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

    core->cpu.regs[0] =
        0;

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
        if (!siwa_minirv_core_step(
                core))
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

    result.trapPending =
        core->trapPending;

    result.mcause =
        core->cpu.mcause;

    result.mepc =
        core->cpu.mepc;

    result.mtval =
        core->cpu.mtval;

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

    return
        core->cpu.pc;
}

uint32_t
siwa_minirv_core_get_register(
    const SiwaMiniRVCore *core,
    unsigned int index)
{
    if (core == NULL
        || index >= 32)
    {
        return 0;
    }

    return
        core->cpu.regs[index];
}

uint64_t
siwa_minirv_core_get_retired(
    const SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return 0;
    }

    return
        core->retiredInstructions;
}

uint32_t
siwa_minirv_core_get_last_instruction(
    const SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return 0;
    }

    return
        core->lastInstruction;
}

SiwaMiniRVStopReason
siwa_minirv_core_get_stop_reason(
    const SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return
            SIWA_MINIRV_STOP_UPSTREAM;
    }

    return
        core->stopReason;
}

int
siwa_minirv_core_has_trap(
    const SiwaMiniRVCore *core)
{
    return
        core != NULL
        && core->trapPending;
}

uint32_t
siwa_minirv_core_get_mcause(
    const SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return 0;
    }

    return
        core->cpu.mcause;
}

uint32_t
siwa_minirv_core_get_mepc(
    const SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return 0;
    }

    return
        core->cpu.mepc;
}

uint32_t
siwa_minirv_core_get_mtval(
    const SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return 0;
    }

    return
        core->cpu.mtval;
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

        case SIWA_MINIRV_STOP_TRAP:
            return "TRAP";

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
    siwa_minirv_memory_store4(
        core->image,
        address,
        value);
}

static int
siwa_expect_trap(
    FILE *output,
    const char *name,
    SiwaMiniRVCore *core,
    uint32_t expectedCause,
    uint32_t expectedMtval)
{
    if (siwa_minirv_core_step(
            core))
    {
        fprintf(
            output,
            "[FAILED] %s executed instead of trapping.\n",
            name);

        return 0;
    }

    if (core->stopReason !=
        SIWA_MINIRV_STOP_TRAP)
    {
        fprintf(
            output,
            "[FAILED] %s stop reason is %s instead of TRAP.\n",
            name,
            siwa_minirv_stop_reason_name(
                core->stopReason));

        return 0;
    }

    if (!core->trapPending
        || core->cpu.mcause != expectedCause
        || core->cpu.mepc != 0x00000000u
        || core->cpu.mtval != expectedMtval)
    {
        fprintf(
            output,
            "[FAILED] %s trap metadata is incorrect "
            "(mcause=%u mepc=0x%08X mtval=0x%08X).\n",
            name,
            core->cpu.mcause,
            core->cpu.mepc,
            core->cpu.mtval);

        return 0;
    }

    fprintf(
        output,
        "%s: SUCCESS "
        "(mcause=%u mepc=0x%08X mtval=0x%08X)\n",
        name,
        core->cpu.mcause,
        core->cpu.mepc,
        core->cpu.mtval);

    return 1;
}

int
siwa_minirv_core_self_test(
    FILE *output)
{
    SiwaMiniRVCore *core;

    int success =
        1;

    if (output == NULL)
    {
        output =
            stdout;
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
        "SIWA MiniRV memory/core self-test\n");

    fprintf(
        output,
        "---------------------------------\n");

    fprintf(
        output,
        "reset PC: 0x%08X\n",
        siwa_minirv_core_get_pc(
            core));

    if (siwa_minirv_core_get_pc(
            core) !=
        SIWA_MINIRV_FETCH_START)
    {
        fprintf(
            output,
            "[FAILED] Reset PC is incorrect.\n");

        success =
            0;
    }

    /*
     * Basic RV32I + WFI-NOP regression.
     */

    siwa_store_test_word(
        core,
        0x00000000u,
        0x00500093u); /* addi x1, x0, 5 */

    siwa_store_test_word(
        core,
        0x00000004u,
        0x00308113u); /* addi x2, x1, 3 */

    siwa_store_test_word(
        core,
        0x00000008u,
        0x002081B3u); /* add x3, x1, x2 */

    siwa_store_test_word(
        core,
        0x0000000Cu,
        0x10500073u); /* wfi */

    if (!siwa_minirv_core_step(core)
        || !siwa_minirv_core_step(core)
        || !siwa_minirv_core_step(core)
        || !siwa_minirv_core_step(core))
    {
        fprintf(
            output,
            "[FAILED] Basic instruction execution stopped unexpectedly.\n");

        success =
            0;
    }

    if (siwa_minirv_core_get_register(
            core,
            1) != 5u
        ||
        siwa_minirv_core_get_register(
            core,
            2) != 8u
        ||
        siwa_minirv_core_get_register(
            core,
            3) != 13u
        ||
        siwa_minirv_core_get_pc(
            core) != 0x00000010u)
    {
        fprintf(
            output,
            "[FAILED] Basic RV32I/WFI regression failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "Basic RV32I/WFI regression: SUCCESS\n");
    }

    /*
     * Valid DATA SW + LW.
     */

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        SIWA_MINIRV_DATA_START;

    core->cpu.regs[2] =
        0x11223344u;

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0020A023u); /* sw x2, 0(x1) */

    siwa_store_test_word(
        core,
        0x00000004u,
        0x0000A183u); /* lw x3, 0(x1) */

    if (!siwa_minirv_core_step(core)
        || !siwa_minirv_core_step(core)
        ||
        siwa_minirv_core_get_register(
            core,
            3) != 0x11223344u
        ||
        siwa_minirv_memory_load4(
            core->image,
            SIWA_MINIRV_DATA_START) !=
            0x11223344u)
    {
        fprintf(
            output,
            "[FAILED] DATA SW/LW test failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "DATA SW/LW: SUCCESS\n");
    }

    /*
     * DATA upper-bound accesses.
     *
     * These tests also prove that host-side upstream compatibility
     * padding does not change the architectural boundary.
     */

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        0x00001FFFu;

    core->cpu.regs[2] =
        0x000000A5u;

    siwa_store_test_word(
        core,
        0x00000000u,
        0x00208023u); /* sb x2, 0(x1) */

    if (!siwa_minirv_core_step(core)
        ||
        siwa_minirv_memory_load1(
            core->image,
            0x00001FFFu) != 0xA5u)
    {
        fprintf(
            output,
            "[FAILED] DATA final-byte SB failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "DATA final-byte SB @ 0x00001FFF: SUCCESS\n");
    }

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        0x00001FFEu;

    core->cpu.regs[2] =
        0x0000BEEFu;

    siwa_store_test_word(
        core,
        0x00000000u,
        0x00209023u); /* sh x2, 0(x1) */

    if (!siwa_minirv_core_step(core)
        ||
        siwa_minirv_memory_load2(
            core->image,
            0x00001FFEu) != 0xBEEFu)
    {
        fprintf(
            output,
            "[FAILED] DATA final-halfword SH failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "DATA final-halfword SH @ 0x00001FFE: SUCCESS\n");
    }

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        0x00001FFCu;

    core->cpu.regs[2] =
        0xCAFEBABEu;

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0020A023u); /* sw x2, 0(x1) */

    if (!siwa_minirv_core_step(core)
        ||
        siwa_minirv_memory_load4(
            core->image,
            0x00001FFCu) != 0xCAFEBABEu)
    {
        fprintf(
            output,
            "[FAILED] DATA final-word SW failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "DATA final-word SW @ 0x00001FFC: SUCCESS\n");
    }

    /*
     * Load address misaligned.
     */

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        SIWA_MINIRV_DATA_START;

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0020A183u); /* lw x3, 2(x1) */

    if (!siwa_expect_trap(
            output,
            "LOAD address misaligned",
            core,
            SIWA_MINIRV_TRAP_LOAD_ADDRESS_MISALIGNED,
            0x00000802u))
    {
        success =
            0;
    }

    /*
     * Load access fault: attempting to use FETCH as DATA.
     */

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        0x000007FCu;

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0000A183u); /* lw x3, 0(x1) */

    if (!siwa_expect_trap(
            output,
            "LOAD access fault",
            core,
            SIWA_MINIRV_TRAP_LOAD_ACCESS_FAULT,
            0x000007FCu))
    {
        success =
            0;
    }

    /*
     * Store address misaligned.
     */

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        SIWA_MINIRV_DATA_START;

    core->cpu.regs[2] =
        0x11223344u;

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0020A123u); /* sw x2, 2(x1) */

    if (!siwa_expect_trap(
            output,
            "STORE address misaligned",
            core,
            SIWA_MINIRV_TRAP_STORE_ADDRESS_MISALIGNED,
            0x00000802u))
    {
        success =
            0;
    }

    /*
     * Store access fault: first byte beyond local DATA.
     */

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        0x00002000u;

    core->cpu.regs[2] =
        0x11223344u;

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0020A023u); /* sw x2, 0(x1) */

    if (!siwa_expect_trap(
            output,
            "STORE access fault",
            core,
            SIWA_MINIRV_TRAP_STORE_ACCESS_FAULT,
            0x00002000u))
    {
        success =
            0;
    }

    /*
     * RV32M regression.
     */

    siwa_minirv_core_reset(
        core);

    siwa_store_test_word(
        core,
        0x00000000u,
        0x022081B3u);

    if (siwa_minirv_core_step(
            core))
    {
        fprintf(
            output,
            "[FAILED] RV32M instruction was executed.\n");

        success =
            0;
    }
    else if (siwa_minirv_core_get_stop_reason(
                 core) !=
             SIWA_MINIRV_STOP_UNSUPPORTED_INSTRUCTION)
    {
        fprintf(
            output,
            "[FAILED] RV32M rejection reason is incorrect.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "RV32M rejection: SUCCESS\n");
    }

    /*
     * RV32A regression.
     */

    siwa_minirv_core_reset(
        core);

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0000002Fu);

    if (siwa_minirv_core_step(
            core))
    {
        fprintf(
            output,
            "[FAILED] RV32A instruction was executed.\n");

        success =
            0;
    }
    else if (siwa_minirv_core_get_stop_reason(
                 core) !=
             SIWA_MINIRV_STOP_UNSUPPORTED_INSTRUCTION)
    {
        fprintf(
            output,
            "[FAILED] RV32A rejection reason is incorrect.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "RV32A rejection: SUCCESS\n");
    }

    /*
     * FENCE regression.
     */

    siwa_minirv_core_reset(
        core);

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0000000Fu);

    if (siwa_minirv_core_step(
            core))
    {
        fprintf(
            output,
            "[FAILED] FENCE was executed.\n");

        success =
            0;
    }
    else if (siwa_minirv_core_get_stop_reason(
                 core) !=
             SIWA_MINIRV_STOP_UNSUPPORTED_INSTRUCTION)
    {
        fprintf(
            output,
            "[FAILED] FENCE rejection reason is incorrect.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "FENCE rejection: SUCCESS\n");
    }

    /*
     * FETCH trap metadata.
     */

    siwa_minirv_core_reset(
        core);

    core->cpu.pc =
        0x00000002u;

    if (siwa_minirv_core_step(
            core))
    {
        fprintf(
            output,
            "[FAILED] Misaligned FETCH was executed.\n");

        success =
            0;
    }
    else if (core->stopReason !=
             SIWA_MINIRV_STOP_FETCH_MISALIGNED
        ||
        !core->trapPending
        ||
        core->cpu.mcause !=
            SIWA_MINIRV_TRAP_INSTRUCTION_ADDRESS_MISALIGNED
        ||
        core->cpu.mepc !=
            0x00000002u
        ||
        core->cpu.mtval !=
            0x00000002u)
    {
        fprintf(
            output,
            "[FAILED] Misaligned FETCH trap metadata is incorrect.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "Misaligned FETCH trap capture: SUCCESS\n");
    }

    siwa_minirv_core_reset(
        core);

    core->cpu.pc =
        0x00000800u;

    if (siwa_minirv_core_step(
            core))
    {
        fprintf(
            output,
            "[FAILED] Out-of-range FETCH was executed.\n");

        success =
            0;
    }
    else if (core->stopReason !=
             SIWA_MINIRV_STOP_FETCH_ACCESS_FAULT
        ||
        !core->trapPending
        ||
        core->cpu.mcause !=
            SIWA_MINIRV_TRAP_INSTRUCTION_ACCESS_FAULT
        ||
        core->cpu.mepc !=
            0x00000800u
        ||
        core->cpu.mtval !=
            0x00000800u)
    {
        fprintf(
            output,
            "[FAILED] FETCH access-fault trap metadata is incorrect.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "FETCH access-fault trap capture: SUCCESS\n");
    }

    fprintf(
        output,
        "RESULT: %s\n",
        success
            ? "SUCCESS"
            : "FAILED");

    fprintf(
        output,
        "NOTE: stage 20.15-C captures mcause/mepc/mtval and stops. "
        "Full mtvec/mstatus trap entry is intentionally deferred.\n");

    siwa_minirv_core_destroy(
        core);

    return
        success
        ? 0
        : 1;
}
