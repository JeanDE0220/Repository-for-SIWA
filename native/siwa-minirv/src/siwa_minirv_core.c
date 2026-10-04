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

    uint32_t rdIndex;

    uint32_t rs2Index;

    int unsignedLoad;

} SiwaDecodedMemoryAccess;

struct SiwaMiniRVCore
{
    struct MiniRV32IMAState cpu;

    SiwaMiniRVCsrState csr;

    SiwaMiniRVPeripherals peripherals;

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
siwa_take_trap(
    SiwaMiniRVCore *core,
    uint32_t cause,
    uint32_t trapValue)
{
    uint32_t trapTarget;

    if (core == NULL)
    {
        return;
    }

    core->trapPending =
        1;

    trapTarget =
        siwa_minirv_csr_enter_trap(
            &core->csr,
            cause,
            core->cpu.pc,
            trapValue);

    core->cpu.pc =
        trapTarget;

    core->cpu.regs[0] =
        0;

    core->stopReason =
        SIWA_MINIRV_STOP_TRAP;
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
siwa_execute_csr_instruction(
    SiwaMiniRVCore *core,
    uint32_t instruction)
{
    uint32_t funct3;

    uint32_t csrAddress;

    uint32_t rdIndex;

    uint32_t rs1Index;

    uint32_t sourceValue;

    uint32_t oldValue;

    uint32_t writeValue;

    int writeRequested;

    SiwaMiniRVCsrResult result;

    funct3 =
        (instruction >> 12)
        &
        0x7u;

    csrAddress =
        (instruction >> 20)
        &
        0x0FFFu;

    rdIndex =
        (instruction >> 7)
        &
        0x1Fu;

    rs1Index =
        (instruction >> 15)
        &
        0x1Fu;

    result =
        siwa_minirv_csr_read(
            &core->csr,
            csrAddress,
            &oldValue);

    /*
     * SIWA MiniRV intentionally exposes only the current
     * validated CSR whitelist.
     *
     * Do not inherit the generic/upstream CSR map.
     */
    if (result !=
        SIWA_CSR_RESULT_OK)
    {
        siwa_take_trap(
            core,
            SIWA_MINIRV_TRAP_ILLEGAL_INSTRUCTION,
            instruction);

        return 0;
    }

    /*
     * Immediate forms use the rs1 field as the five-bit zimm.
     */
    sourceValue =
        (funct3 >= 5u)
        ? rs1Index
        : core->cpu.regs[rs1Index];

    writeValue =
        oldValue;

    writeRequested =
        1;

    switch (funct3)
    {
        case 1u:
            /* CSRRW */

        case 5u:
            /* CSRRWI */

            writeValue =
                sourceValue;

            break;

        case 2u:
            /* CSRRS */

        case 6u:
            /* CSRRSI */

            /*
             * rs1=x0 or zimm=0 suppresses the CSR write.
             */
            writeRequested =
                sourceValue != 0u;

            writeValue =
                oldValue
                |
                sourceValue;

            break;

        case 3u:
            /* CSRRC */

        case 7u:
            /* CSRRCI */

            writeRequested =
                sourceValue != 0u;

            writeValue =
                oldValue
                &
                ~sourceValue;

            break;

        default:

            siwa_take_trap(
                core,
                SIWA_MINIRV_TRAP_ILLEGAL_INSTRUCTION,
                instruction);

            return 0;
    }

    if (writeRequested)
    {
        result =
            siwa_minirv_csr_write(
                &core->csr,
                csrAddress,
                writeValue);

        if (result !=
            SIWA_CSR_RESULT_OK)
        {
            siwa_take_trap(
                core,
                SIWA_MINIRV_TRAP_ILLEGAL_INSTRUCTION,
                instruction);

            return 0;
        }
    }

    /*
     * CSR instructions always return the previous CSR value
     * in rd, unless rd=x0.
     */
    if (rdIndex != 0u)
    {
        core->cpu.regs[rdIndex] =
            oldValue;
    }

    core->cpu.pc +=
        4u;

    core->cpu.regs[0] =
        0u;

    siwa_increment_cycle(
        &core->cpu);

    core->retiredInstructions++;

    return 1;
}

static int
siwa_execute_system_instruction(
    SiwaMiniRVCore *core,
    uint32_t instruction)
{
    uint32_t funct3 =
        (instruction >> 12)
        &
        0x7u;

    if (instruction ==
        0x00000073u)
    {
        /*
         * ECALL from machine mode.
         */
        siwa_take_trap(
            core,
            SIWA_MINIRV_TRAP_ECALL_MACHINE,
            0u);

        return 0;
    }

    if (instruction ==
        0x00100073u)
    {
        /*
         * EBREAK is a BREAKPOINT exception.
         *
         * It is not treated as a native-debug halt.
         */
        siwa_take_trap(
            core,
            SIWA_MINIRV_TRAP_BREAKPOINT,
            core->cpu.pc);

        return 0;
    }

    if (instruction ==
        0x30200073u)
    {
        /*
         * MRET.
         */
        core->cpu.pc =
            siwa_minirv_csr_mret(
                &core->csr);

        core->cpu.regs[0] =
            0u;

        siwa_increment_cycle(
            &core->cpu);

        core->retiredInstructions++;

        return 1;
    }

    /*
     * Six Zicsr instructions.
     */
    if (funct3 == 1u
        || funct3 == 2u
        || funct3 == 3u
        || funct3 == 5u
        || funct3 == 6u
        || funct3 == 7u)
    {
        return
            siwa_execute_csr_instruction(
                core,
                instruction);
    }

    siwa_take_trap(
        core,
        SIWA_MINIRV_TRAP_ILLEGAL_INSTRUCTION,
        instruction);

    return 0;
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

        access->rdIndex =
            (instruction >> 7) & 0x1Fu;

        access->unsignedLoad =
            funct3 == 4u
            || funct3 == 5u;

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

        access->rs2Index =
            (instruction >> 20) & 0x1Fu;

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

static uint32_t
siwa_extract_bus_load_value(
    uint32_t word,
    uint32_t address,
    SiwaMiniRVMemoryWidth width,
    int unsignedLoad)
{
    uint32_t value;

    if (width == SIWA_MINIRV_MEMORY_WIDTH_WORD)
    {
        return word;
    }

    if (width == SIWA_MINIRV_MEMORY_WIDTH_HALF)
    {
        value =
            (address & 0x2u) != 0u
            ? ((word >> 16) & 0xFFFFu)
            : (word & 0xFFFFu);

        if (!unsignedLoad
            && (value & 0x8000u) != 0u)
        {
            value |=
                0xFFFF0000u;
        }

        return value;
    }

    value =
        (word >> ((address & 0x3u) * 8u))
        &
        0xFFu;

    if (!unsignedLoad
        && (value & 0x80u) != 0u)
    {
        value |=
            0xFFFFFF00u;
    }

    return value;
}

static int
siwa_retire_wrapper_memory_instruction(
    SiwaMiniRVCore *core,
    const SiwaDecodedMemoryAccess *access,
    uint32_t loadWord,
    int hasLoadWord)
{
    if (!access->store
        && hasLoadWord
        && access->rdIndex != 0u)
    {
        core->cpu.regs[access->rdIndex] =
            siwa_extract_bus_load_value(
                loadWord,
                access->address,
                access->width,
                access->unsignedLoad);
    }

    core->cpu.pc +=
        4u;

    core->cpu.regs[0] =
        0u;

    siwa_increment_cycle(
        &core->cpu);

    core->retiredInstructions++;

    return 1;
}

static int
siwa_execute_peripheral_memory_access(
    SiwaMiniRVCore *core,
    const SiwaDecodedMemoryAccess *access)
{
    SiwaMiniRVPeripheralEndpoint endpoint;

    SiwaMiniRVPeripheralResult peripheralResult;

    SiwaMiniRVBusPacket packet;

    SiwaMiniRVBusPacket responsePacket;

    uint8_t opcode;

    uint32_t packetAddress;

    uint32_t responseData =
        0u;

    int responseValid =
        0;

    uint32_t fetchAddress;

    endpoint =
        siwa_minirv_peripherals_decode(
            access->address);

    opcode =
        siwa_minirv_peripherals_opcode_for_access(
            access->store,
            access->width);

    packetAddress =
        siwa_minirv_peripherals_packet_address(
            access->address);

    if (endpoint == SIWA_MINIRV_ENDPOINT_SPI)
    {
        peripheralResult =
            siwa_minirv_peripherals_spi_command(
                &core->peripherals,
                opcode,
                packetAddress,
                access->store
                    ? core->cpu.regs[access->rs2Index]
                    : 0u,
                &responseData,
                &responseValid);

        if (peripheralResult != SIWA_MINIRV_PERIPHERAL_OK)
        {
            siwa_take_trap(
                core,
                access->store
                    ? SIWA_MINIRV_TRAP_STORE_ACCESS_FAULT
                    : SIWA_MINIRV_TRAP_LOAD_ACCESS_FAULT,
                access->address);

            return 0;
        }

        if (!access->store
            && !responseValid)
        {
            /*
             * Some current SPI opcodes are generated by LOAD widths but do
             * not produce a response packet in the current RTL (notably
             * ERASE_4KB). Preserve that observable wait instead of inventing
             * a register value.
             */
            core->stopReason =
                SIWA_MINIRV_STOP_WAITING_IO;

            return 0;
        }

        return
            siwa_retire_wrapper_memory_instruction(
                core,
                access,
                responseData,
                responseValid);
    }

    if (endpoint == SIWA_MINIRV_ENDPOINT_UART)
    {
        memset(
            &packet,
            0,
            sizeof(packet));

        packet.destination =
            SIWA_MINIRV_BUS_DEST_UART;

        packet.source =
            SIWA_MINIRV_BUS_SOURCE_CORE0_DATA;

        packet.opcode =
            opcode;

        packet.address =
            packetAddress;

        packet.data =
            access->store
                ? core->cpu.regs[access->rs2Index]
                : 0u;

        peripheralResult =
            siwa_minirv_peripherals_uart_send(
                &core->peripherals,
                &packet);

        if (peripheralResult != SIWA_MINIRV_PERIPHERAL_OK)
        {
            siwa_take_trap(
                core,
                access->store
                    ? SIWA_MINIRV_TRAP_STORE_ACCESS_FAULT
                    : SIWA_MINIRV_TRAP_LOAD_ACCESS_FAULT,
                access->address);

            return 0;
        }

        if (access->store)
        {
            return
                siwa_retire_wrapper_memory_instruction(
                    core,
                    access,
                    0u,
                    0);
        }

        if (!siwa_minirv_peripherals_uart_take_rx(
                &core->peripherals,
                &responsePacket))
        {
            core->stopReason =
                SIWA_MINIRV_STOP_WAITING_IO;

            return 0;
        }

        if (responsePacket.source !=
            SIWA_MINIRV_BUS_DEST_UART)
        {
            siwa_minirv_peripherals_uart_queue_rx(
                &core->peripherals,
                &responsePacket);

            core->stopReason =
                SIWA_MINIRV_STOP_WAITING_IO;

            return 0;
        }

        return
            siwa_retire_wrapper_memory_instruction(
                core,
                access,
                responsePacket.data,
                1);
    }

    if (endpoint == SIWA_MINIRV_ENDPOINT_SELF_FETCH)
    {
        /*
         * The incoming FETCH-side MBC receives the packet address as a word
         * address and has b/h hardwired low. Therefore bus writes update a
         * complete 32-bit FETCH word even when the originating store was SB
         * or SH. Bus reads return the complete word; the originating memory
         * stage performs byte/half extraction afterwards.
         */
        fetchAddress =
            packetAddress
            &
            ~0x3u;

        if (fetchAddress >
            (SIWA_MINIRV_FETCH_END - 3u))
        {
            siwa_take_trap(
                core,
                access->store
                    ? SIWA_MINIRV_TRAP_STORE_ACCESS_FAULT
                    : SIWA_MINIRV_TRAP_LOAD_ACCESS_FAULT,
                access->address);

            return 0;
        }

        if (access->store)
        {
            siwa_minirv_memory_store4(
                core->image,
                fetchAddress,
                core->cpu.regs[access->rs2Index]);

            return
                siwa_retire_wrapper_memory_instruction(
                    core,
                    access,
                    0u,
                    0);
        }

        responseData =
            siwa_minirv_memory_load4(
                core->image,
                fetchAddress);

        return
            siwa_retire_wrapper_memory_instruction(
                core,
                access,
                responseData,
                1);
    }

    /*
     * Selectors for non-existent cores, addresses above the current 26-bit
     * bus space, and every other non-local address are access faults in the
     * single-core backend.
     */
    siwa_take_trap(
        core,
        access->store
            ? SIWA_MINIRV_TRAP_STORE_ACCESS_FAULT
            : SIWA_MINIRV_TRAP_LOAD_ACCESS_FAULT,
        access->address);

    return 0;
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

    siwa_take_trap(
        core,
        cause,
        validation.address);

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

    siwa_minirv_peripherals_init(
        &core->peripherals);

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

    siwa_minirv_csr_reset(
        &core->csr);

    siwa_minirv_peripherals_reset_runtime(
        &core->peripherals);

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

    SiwaDecodedMemoryAccess memoryAccess;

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

    /*
     * Functional timer model.
     *
     * One call to step advances mtime by one functional
     * backend tick.
     *
     * This is deliberately NOT declared equivalent to
     * one hardware clock cycle.
     */
    siwa_minirv_csr_tick(
        &core->csr);

    pc =
        core->cpu.pc;

    core->lastPc =
        pc;

    /*
     * SIWA machine timer interrupt:
     *
     * MTIP
     * &&
     * mie.MTIE
     * &&
     * mstatus.MIE
     */
    if (siwa_minirv_csr_timer_interrupt_enabled(
            &core->csr))
    {
        siwa_take_trap(
            core,
            SIWA_MCAUSE_TIMER_INT,
            0u);

        return 0;
    }

    fetchValidation =
        siwa_minirv_memory_validate_fetch(
            pc);

    if (!fetchValidation.valid)
    {
        if (fetchValidation.fault ==
            SIWA_MINIRV_MEMORY_FAULT_MISALIGNED)
        {
            siwa_take_trap(
                core,
                SIWA_MINIRV_TRAP_INSTRUCTION_ADDRESS_MISALIGNED,
                pc);

            /*
             * Preserve the more specific host-side stop reason
             * while the architectural trap has already been
             * entered.
             */
            core->stopReason =
                SIWA_MINIRV_STOP_FETCH_MISALIGNED;
        }
        else
        {
            siwa_take_trap(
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
        /*
         * RV32M, RV32A, FENCE/FENCE.I and other unsupported
         * encodings become architectural Illegal Instruction
         * exceptions once the CSR/trap path is active.
         */
        siwa_take_trap(
            core,
            SIWA_MINIRV_TRAP_ILLEGAL_INSTRUCTION,
            instruction);

        return 0;
    }

    if (policy ==
        SIWA_POLICY_SYSTEM_PENDING)
    {
        return
            siwa_execute_system_instruction(
                core,
                instruction);
    }

    if (policy ==
        SIWA_POLICY_WFI_NOP)
    {
        /*
         * SIWA WFI is a functional NOP.
         */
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
     * Stage 20.15-E intercepts SIWA bus/peripheral LOAD/STORE operations
     * before mini-rv32ima sees them. Local DATA accesses continue through
     * the explicit Stage 20.15-C validation and then execute upstream.
     */
    if (!siwa_decode_memory_access(
            core,
            instruction,
            &memoryAccess))
    {
        siwa_take_trap(
            core,
            SIWA_MINIRV_TRAP_ILLEGAL_INSTRUCTION,
            instruction);

        return 0;
    }

    if (memoryAccess.present
        && memoryAccess.address >= SIWA_MINIRV_IO_SPI_START)
    {
        return
            siwa_execute_peripheral_memory_access(
                core,
                &memoryAccess);
    }

    if (!siwa_validate_memory_access(
            core,
            instruction))
    {
        return 0;
    }

    /*
     * Keep elapsedUs = 0.
     *
     * The generic mini-rv32ima timer/CLINT mechanism is NOT
     * the SIWA timer implementation.
     *
     * SIWA mtime is maintained separately in SiwaMiniRVCsrState.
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
        core->csr.mcause;

    result.mepc =
        core->csr.mepc;

    result.mtval =
        core->csr.mtval;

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
        core->csr.mcause;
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
        core->csr.mepc;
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
        core->csr.mtval;
}

SiwaMiniRVCsrResult
siwa_minirv_core_read_csr(
    const SiwaMiniRVCore *core,
    uint32_t address,
    uint32_t *value)
{
    if (core == NULL)
    {
        return
            SIWA_CSR_RESULT_UNKNOWN;
    }

    return
        siwa_minirv_csr_read(
            &core->csr,
            address,
            value);
}

uint64_t
siwa_minirv_core_get_mtime(
    const SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return 0;
    }

    return
        siwa_minirv_csr_get_mtime(
            &core->csr);
}

uint64_t
siwa_minirv_core_get_mtimecmp(
    const SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return 0;
    }

    return
        siwa_minirv_csr_get_mtimecmp(
            &core->csr);
}

uint32_t
siwa_minirv_core_get_spi_pointer(
    const SiwaMiniRVCore *core)
{
    if (core == NULL)
    {
        return 0u;
    }

    return
        siwa_minirv_peripherals_spi_pointer(
            &core->peripherals);
}

int
siwa_minirv_core_get_last_uart_tx(
    const SiwaMiniRVCore *core,
    SiwaMiniRVBusPacket *packet)
{
    if (core == NULL)
    {
        return 0;
    }

    return
        siwa_minirv_peripherals_uart_get_last_tx(
            &core->peripherals,
            packet);
}

void
siwa_minirv_core_queue_uart_rx(
    SiwaMiniRVCore *core,
    const SiwaMiniRVBusPacket *packet)
{
    if (core == NULL)
    {
        return;
    }

    siwa_minirv_peripherals_uart_queue_rx(
        &core->peripherals,
        packet);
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

        case SIWA_MINIRV_STOP_WAITING_IO:
            return "WAITING_IO";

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


static uint32_t
siwa_encode_csr_instruction(
    uint32_t funct3,
    uint32_t rd,
    uint32_t csrAddress,
    uint32_t rs1OrZimm)
{
    return
        ((csrAddress & 0x0FFFu) << 20)
        |
        ((rs1OrZimm & 0x1Fu) << 15)
        |
        ((funct3 & 0x7u) << 12)
        |
        ((rd & 0x1Fu) << 7)
        |
        0x73u;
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
        || core->csr.mcause != expectedCause
        || core->csr.mepc != 0x00000000u
        || core->csr.mtval != expectedMtval)
    {
        fprintf(
            output,
            "[FAILED] %s trap metadata is incorrect "
            "(mcause=%u mepc=0x%08X mtval=0x%08X).\n",
            name,
            core->csr.mcause,
            core->csr.mepc,
            core->csr.mtval);

        return 0;
    }

    fprintf(
        output,
        "%s: SUCCESS "
        "(mcause=%u mepc=0x%08X mtval=0x%08X)\n",
        name,
        core->csr.mcause,
        core->csr.mepc,
        core->csr.mtval);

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
            0x00000000u))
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
            0x00000000u))
    {
        success =
            0;
    }

    /*
     * RV32M / RV32A / FENCE are not part of current SIWA.
     * They must become architectural Illegal Instruction traps.
     */

    siwa_minirv_core_reset(
        core);

    siwa_store_test_word(
        core,
        0x00000000u,
        0x022081B3u); /* mul x3, x1, x2 */

    if (!siwa_expect_trap(
            output,
            "RV32M Illegal Instruction",
            core,
            SIWA_MINIRV_TRAP_ILLEGAL_INSTRUCTION,
            0x00000000u))
    {
        success =
            0;
    }

    siwa_minirv_core_reset(
        core);

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0000002Fu); /* AMO opcode */

    if (!siwa_expect_trap(
            output,
            "RV32A Illegal Instruction",
            core,
            SIWA_MINIRV_TRAP_ILLEGAL_INSTRUCTION,
            0x00000000u))
    {
        success =
            0;
    }

    siwa_minirv_core_reset(
        core);

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0000000Fu); /* fence */

    if (!siwa_expect_trap(
            output,
            "FENCE Illegal Instruction",
            core,
            SIWA_MINIRV_TRAP_ILLEGAL_INSTRUCTION,
            0x00000000u))
    {
        success =
            0;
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
        core->csr.mcause !=
            SIWA_MINIRV_TRAP_INSTRUCTION_ADDRESS_MISALIGNED
        ||
        core->csr.mepc !=
            0x00000000u
        ||
        core->csr.mtval !=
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
        core->csr.mcause !=
            SIWA_MINIRV_TRAP_INSTRUCTION_ACCESS_FAULT
        ||
        core->csr.mepc !=
            0x00000800u
        ||
        core->csr.mtval !=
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

    /*
     * Stage 20.15-D CSR reset state and strict whitelist.
     */

    siwa_minirv_core_reset(
        core);

    if (core->csr.misa !=
            SIWA_CSR_MISA_RESET
        ||
        siwa_minirv_csr_get_mtime(
            &core->csr) != 0u
        ||
        siwa_minirv_csr_get_mtimecmp(
            &core->csr) !=
            UINT64_C(0x8000000000000000)
        ||
        siwa_minirv_csr_is_current(
            0xFFFu))
    {
        fprintf(
            output,
            "[FAILED] CSR reset/whitelist state is incorrect.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "CSR reset + strict whitelist: SUCCESS\n");
    }

    /*
     * Exercise all six CSR instruction forms.
     */

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        0x12345670u;

    core->cpu.regs[4] =
        0x0000000Fu;

    siwa_store_test_word(
        core,
        0x00000000u,
        siwa_encode_csr_instruction(
            1u,
            2u,
            SIWA_CSR_MSCRATCH,
            1u));

    siwa_store_test_word(
        core,
        0x00000004u,
        siwa_encode_csr_instruction(
            2u,
            3u,
            SIWA_CSR_MSCRATCH,
            4u));

    siwa_store_test_word(
        core,
        0x00000008u,
        siwa_encode_csr_instruction(
            3u,
            5u,
            SIWA_CSR_MSCRATCH,
            4u));

    siwa_store_test_word(
        core,
        0x0000000Cu,
        siwa_encode_csr_instruction(
            5u,
            6u,
            SIWA_CSR_GPIO,
            31u));

    siwa_store_test_word(
        core,
        0x00000010u,
        siwa_encode_csr_instruction(
            6u,
            7u,
            SIWA_CSR_GPIO,
            1u));

    siwa_store_test_word(
        core,
        0x00000014u,
        siwa_encode_csr_instruction(
            7u,
            8u,
            SIWA_CSR_GPIO,
            16u));

    if (!siwa_minirv_core_step(core)
        || !siwa_minirv_core_step(core)
        || !siwa_minirv_core_step(core)
        || !siwa_minirv_core_step(core)
        || !siwa_minirv_core_step(core)
        || !siwa_minirv_core_step(core)
        || core->cpu.regs[2] != 0x00000000u
        || core->cpu.regs[3] != 0x12345670u
        || core->cpu.regs[5] != 0x1234567Fu
        || core->cpu.regs[6] != 0x00000000u
        || core->cpu.regs[7] != 0x0000001Fu
        || core->cpu.regs[8] != 0x0000001Fu
        || core->csr.mscratch != 0x12345670u
        || core->csr.gpio != 0x0000000Fu
        || core->cpu.pc != 0x00000018u)
    {
        fprintf(
            output,
            "[FAILED] Six CSR instruction forms regression failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "CSRRW/CSRRS/CSRRC + immediate forms: SUCCESS\n");
    }

    /*
     * SIWA CSR masks and writable misa.
     */

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        0x00000123u;

    siwa_store_test_word(
        core,
        0x00000000u,
        siwa_encode_csr_instruction(
            1u,
            0u,
            SIWA_CSR_MTVEC,
            1u));

    if (!siwa_minirv_core_step(core)
        || core->csr.mtvec !=
            0x00000120u)
    {
        fprintf(
            output,
            "[FAILED] mtvec 16-byte alignment mask failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "mtvec 16-byte alignment: SUCCESS\n");
    }

    core->cpu.regs[1] =
        0x00000023u;

    siwa_store_test_word(
        core,
        0x00000004u,
        siwa_encode_csr_instruction(
            1u,
            0u,
            SIWA_CSR_MEPC,
            1u));

    if (!siwa_minirv_core_step(core)
        || core->csr.mepc !=
            0x00000020u)
    {
        fprintf(
            output,
            "[FAILED] mepc 4-byte alignment mask failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "mepc 4-byte alignment: SUCCESS\n");
    }

    core->cpu.regs[1] =
        0x12345678u;

    siwa_store_test_word(
        core,
        0x00000008u,
        siwa_encode_csr_instruction(
            1u,
            0u,
            SIWA_CSR_MISA,
            1u));

    if (!siwa_minirv_core_step(core)
        || core->csr.misa !=
            0x12345678u)
    {
        fprintf(
            output,
            "[FAILED] Writable SIWA misa behavior failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "Writable misa behavior: SUCCESS\n");
    }

    /*
     * Unknown/legacy CSR addresses must not alias
     * the local SIWA MiniRV CSR bank.
     */

    siwa_minirv_core_reset(
        core);

    core->csr.mtval =
        0xA5A5A5A5u;

    siwa_store_test_word(
        core,
        0x00000000u,
        siwa_encode_csr_instruction(
            1u,
            1u,
            0xFFFu,
            0u));

    if (!siwa_expect_trap(
            output,
            "Unknown CSR Illegal Instruction",
            core,
            SIWA_MINIRV_TRAP_ILLEGAL_INSTRUCTION,
            0xA5A5A5A5u))
    {
        success =
            0;
    }

    /*
     * EBREAK and ECALL machine-mode trap behavior.
     */

    siwa_minirv_core_reset(
        core);

    siwa_store_test_word(
        core,
        0x00000000u,
        0x00100073u); /* ebreak */

    if (!siwa_expect_trap(
            output,
            "EBREAK breakpoint trap",
            core,
            SIWA_MINIRV_TRAP_BREAKPOINT,
            0x00000000u))
    {
        success =
            0;
    }

    siwa_minirv_core_reset(
        core);

    core->csr.mtval =
        0x13579BDFu;

    siwa_store_test_word(
        core,
        0x00000000u,
        0x00000073u); /* ecall */

    if (!siwa_expect_trap(
            output,
            "ECALL machine trap",
            core,
            SIWA_MINIRV_TRAP_ECALL_MACHINE,
            0x13579BDFu))
    {
        success =
            0;
    }

    /*
     * Full trap entry through mtvec followed by
     * the validated SIWA MRET behavior.
     */

    siwa_minirv_core_reset(
        core);

    siwa_minirv_csr_write(
        &core->csr,
        SIWA_CSR_MTVEC,
        0x00000100u);

    siwa_minirv_csr_write(
        &core->csr,
        SIWA_CSR_MSTATUS,
        SIWA_MSTATUS_MIE);

    siwa_store_test_word(
        core,
        0x00000000u,
        0x00100073u); /* ebreak */

    siwa_store_test_word(
        core,
        0x00000100u,
        0x30200073u); /* mret */

    if (siwa_minirv_core_step(core)
        || core->cpu.pc != 0x00000100u
        || core->csr.mepc != 0x00000000u
        || (core->csr.mstatus &
            SIWA_MSTATUS_MIE) != 0u
        || (core->csr.mstatus &
            SIWA_MSTATUS_MPIE) == 0u
        || (core->csr.mstatus &
            SIWA_MSTATUS_MPP_MASK)
            != SIWA_MSTATUS_MPP_M)
    {
        fprintf(
            output,
            "[FAILED] SIWA mtvec/mstatus trap entry failed.\n");

        success =
            0;
    }
    else if (!siwa_minirv_core_step(core)
             || core->cpu.pc != 0x00000000u
             || (core->csr.mstatus &
                 SIWA_MSTATUS_MIE) == 0u
             || (core->csr.mstatus &
                 SIWA_MSTATUS_MPIE) == 0u
             || (core->csr.mstatus &
                 SIWA_MSTATUS_MPP_MASK)
                 != SIWA_MSTATUS_MPP_M)
    {
        fprintf(
            output,
            "[FAILED] SIWA MRET transition failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "mtvec trap entry + MRET: SUCCESS\n");
    }

    /*
     * The validated SIWA baseline permits software writes
     * to both halves of mtime.
     */

    siwa_minirv_core_reset(
        core);

    siwa_minirv_csr_write(
        &core->csr,
        SIWA_CSR_MTIME_HIGH,
        0x12345678u);

    siwa_minirv_csr_write(
        &core->csr,
        SIWA_CSR_MTIME_LOW,
        0xFFFFFFFFu);

    siwa_minirv_csr_tick(
        &core->csr);

    if (siwa_minirv_csr_get_mtime(
            &core->csr)
        != UINT64_C(0x1234567900000000))
    {
        fprintf(
            output,
            "[FAILED] Writable mtime/carry behavior failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "Writable mtime + 64-bit carry: SUCCESS\n");
    }

    /*
     * Functional timer interrupt.
     *
     * SIWA MiniRV advances mtime by one functional
     * execution tick per step.
     *
     * This is NOT a cycle-accurate timing model.
     */

    siwa_minirv_core_reset(
        core);

    siwa_minirv_csr_write(
        &core->csr,
        SIWA_CSR_MTVEC,
        0x00000100u);

    siwa_minirv_csr_write(
        &core->csr,
        SIWA_CSR_MTIMECMP_HIGH,
        0x00000000u);

    siwa_minirv_csr_write(
        &core->csr,
        SIWA_CSR_MTIMECMP_LOW,
        0x00000003u);

    siwa_minirv_csr_write(
        &core->csr,
        SIWA_CSR_MIE,
        SIWA_MIE_MTIE);

    siwa_minirv_csr_write(
        &core->csr,
        SIWA_CSR_MSTATUS,
        SIWA_MSTATUS_MIE);

    siwa_store_test_word(
        core,
        0x00000000u,
        0x00108093u); /* addi x1, x1, 1 */

    siwa_store_test_word(
        core,
        0x00000004u,
        0x00108093u); /* addi x1, x1, 1 */

    siwa_store_test_word(
        core,
        0x00000008u,
        0x00108093u); /* must not retire */

    if (!siwa_minirv_core_step(core)
        || !siwa_minirv_core_step(core)
        || siwa_minirv_core_step(core)
        || core->stopReason !=
            SIWA_MINIRV_STOP_TRAP
        || !core->trapPending
        || core->csr.mcause !=
            SIWA_MCAUSE_TIMER_INT
        || core->csr.mepc !=
            0x00000008u
        || core->cpu.pc !=
            0x00000100u
        || core->cpu.regs[1] !=
            2u
        || siwa_minirv_csr_get_mtime(
            &core->csr) != 3u
        || (core->csr.mstatus &
            SIWA_MSTATUS_MIE) != 0u
        || (core->csr.mstatus &
            SIWA_MSTATUS_MPIE) == 0u)
    {
        fprintf(
            output,
            "[FAILED] SIWA functional timer interrupt failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "Timer MTIP/MTIE/MIE -> mcause 0x80000007: SUCCESS\n");
    }

    /*
     * Stage 20.15-E endpoint decoding.
     */

    if (siwa_minirv_peripherals_decode(
            SIWA_MINIRV_IO_SPI_START) !=
            SIWA_MINIRV_ENDPOINT_SPI
        ||
        siwa_minirv_peripherals_decode(
            SIWA_MINIRV_IO_UART_START) !=
            SIWA_MINIRV_ENDPOINT_UART
        ||
        siwa_minirv_peripherals_decode(
            SIWA_MINIRV_IO_SELF_FETCH_START) !=
            SIWA_MINIRV_ENDPOINT_SELF_FETCH
        ||
        siwa_minirv_peripherals_decode(
            0x02000000u) !=
            SIWA_MINIRV_ENDPOINT_INVALID_SINGLE_CORE)
    {
        fprintf(
            output,
            "[FAILED] Peripheral endpoint decode failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "Peripheral endpoint decode: SUCCESS\n");
    }

    /*
     * SPI WRITE_4BYTE and READ_4BYTE through real SW/LW execution.
     */

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        SIWA_MINIRV_IO_SPI_START;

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
        || core->cpu.regs[3] != 0x11223344u
        || core->peripherals.spiMainAddressPointer != 4u)
    {
        fprintf(
            output,
            "[FAILED] SPI WRITE_4BYTE / READ_4BYTE failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "SPI WRITE_4BYTE / READ_4BYTE: SUCCESS\n");
    }

    /*
     * LH maps to MEM_POINTER (opcode 010) for bus I/O.
     */

    siwa_store_test_word(
        core,
        0x00000008u,
        0x00009203u); /* lh x4, 0(x1) */

    if (!siwa_minirv_core_step(core)
        || core->cpu.regs[4] != 4u)
    {
        fprintf(
            output,
            "[FAILED] SPI memory pointer failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "SPI memory pointer: SUCCESS\n");
    }

    /*
     * Direct SPI erase checks. ERASE_4KB is opcode 001. In the current
     * RTL it does not return a response packet, so the command behavior is
     * verified directly instead of inventing a completed LB response.
     */

    core->peripherals.spiFlash[0x00000010u] =
        0x00u;

    core->peripherals.spiMainAddressPointer =
        0x00001000u;

    if (siwa_minirv_peripherals_spi_command(
            &core->peripherals,
            SIWA_MINIRV_BUS_ERASE_4KB,
            0u,
            0u,
            NULL,
            NULL) != SIWA_MINIRV_PERIPHERAL_OK
        || core->peripherals.spiFlash[0x00000010u] != 0xFFu
        || core->peripherals.spiMainAddressPointer != 0u)
    {
        fprintf(
            output,
            "[FAILED] SPI ERASE_4KB failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "SPI ERASE_4KB: SUCCESS\n");
    }

    core->peripherals.spiFlash[0x00000100u] =
        0x00u;

    core->peripherals.spiMainAddressPointer =
        0x00010000u;

    if (siwa_minirv_peripherals_spi_command(
            &core->peripherals,
            SIWA_MINIRV_BUS_ERASE_64KB,
            0u,
            0u,
            NULL,
            NULL) != SIWA_MINIRV_PERIPHERAL_OK
        || core->peripherals.spiFlash[0x00000100u] != 0xFFu
        || core->peripherals.spiMainAddressPointer != 0u)
    {
        fprintf(
            output,
            "[FAILED] SPI ERASE_64KB failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "SPI ERASE_64KB: SUCCESS\n");
    }

    core->peripherals.spiFlash[0x00080000u] =
        0x00u;

    core->peripherals.spiMainAddressPointer =
        0x00080000u;

    if (siwa_minirv_peripherals_spi_command(
            &core->peripherals,
            SIWA_MINIRV_BUS_ERASE_FULL_CHIP,
            0u,
            0u,
            NULL,
            NULL) != SIWA_MINIRV_PERIPHERAL_OK
        || core->peripherals.spiFlash[0x00080000u] != 0xFFu
        || core->peripherals.spiMainAddressPointer != 0u)
    {
        fprintf(
            output,
            "[FAILED] SPI ERASE_FULL_CHIP failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "SPI ERASE_FULL_CHIP: SUCCESS\n");
    }

    /*
     * UART is modeled as the current 66-bit SIWA bus-packet transport,
     * not as a byte-addressed register block.
     */

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        SIWA_MINIRV_IO_UART_START + 0x20u;

    core->cpu.regs[2] =
        0xAABBCCDDu;

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0020A023u); /* sw x2, 0(x1) */

    {
        SiwaMiniRVBusPacket txPacket;

        if (!siwa_minirv_core_step(core)
            || !siwa_minirv_core_get_last_uart_tx(
                core,
                &txPacket)
            || txPacket.destination != SIWA_MINIRV_BUS_DEST_UART
            || txPacket.source != SIWA_MINIRV_BUS_SOURCE_CORE0_DATA
            || txPacket.opcode != SIWA_MINIRV_BUS_WRITE_4BYTE
            || txPacket.address != 0x20u
            || txPacket.data != 0xAABBCCDDu)
        {
            fprintf(
                output,
                "[FAILED] UART TX packet model failed.\n");

            success =
                0;
        }
        else
        {
            fprintf(
                output,
                "UART functional TX packet: SUCCESS\n");
        }
    }

    /*
     * A UART read waits for an external response. Queue one deterministic
     * response to validate the resume/read-data path used by the later
     * machine-readable control protocol.
     */

    {
        SiwaMiniRVBusPacket rxPacket;

        memset(
            &rxPacket,
            0,
            sizeof(rxPacket));

        rxPacket.source =
            SIWA_MINIRV_BUS_DEST_UART;

        rxPacket.opcode =
            SIWA_MINIRV_BUS_WRITE_4BYTE;

        rxPacket.data =
            0x55667788u;

        siwa_minirv_core_queue_uart_rx(
            core,
            &rxPacket);
    }

    siwa_store_test_word(
        core,
        0x00000004u,
        0x0000A183u); /* lw x3, 0(x1) */

    if (!siwa_minirv_core_step(core)
        || core->cpu.regs[3] != 0x55667788u)
    {
        fprintf(
            output,
            "[FAILED] UART queued RX response failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "UART queued RX response: SUCCESS\n");
    }

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        SIWA_MINIRV_IO_UART_START;

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0000A183u); /* lw x3, 0(x1) */

    if (siwa_minirv_core_step(core)
        || core->stopReason != SIWA_MINIRV_STOP_WAITING_IO
        || core->retiredInstructions != 0u)
    {
        fprintf(
            output,
            "[FAILED] UART WAITING_IO behavior failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "UART external-response wait: SUCCESS\n");
    }

    /*
     * Self-FETCH routes destination selector 011 back to CORE_0_F.
     */

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        SIWA_MINIRV_IO_SELF_FETCH_START + 0x00000100u;

    core->cpu.regs[2] =
        0xDEADBEEFu;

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
        || siwa_minirv_memory_load4(
            core->image,
            0x00000100u) != 0xDEADBEEFu
        || core->cpu.regs[3] != 0xDEADBEEFu)
    {
        fprintf(
            output,
            "[FAILED] Self-FETCH read/write policy failed.\n");

        success =
            0;
    }
    else
    {
        fprintf(
            output,
            "Self-FETCH read/write policy: SUCCESS\n");
    }

    /*
     * Destination selector 100 starts the external-core space and is not
     * valid in the single-core MiniRV profile.
     */

    siwa_minirv_core_reset(
        core);

    core->cpu.regs[1] =
        0x02000000u;

    siwa_store_test_word(
        core,
        0x00000000u,
        0x0000A183u); /* lw x3, 0(x1) */

    if (!siwa_expect_trap(
            output,
            "Invalid single-core endpoint access",
            core,
            SIWA_MINIRV_TRAP_LOAD_ACCESS_FAULT,
            0x00000000u))
    {
        success =
            0;
    }

    fprintf(
        output,
        "RESULT: %s\n",
        success
            ? "SUCCESS"
            : "FAILED");

    fprintf(
        output,
        "NOTE: stage 20.15-E adds functional SPI, UART transport and "
        "Self-FETCH endpoint behavior while preserving the validated "
        "CSR/timer model. Peripheral timing is not RTL cycle accurate.\n");

    siwa_minirv_core_destroy(
        core);

    return
        success
        ? 0
        : 1;
}
