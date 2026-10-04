/*
 * SIWA MiniRV
 *
 *
 * Native functional/architectural execution backend.
 *
 * This stage adds a machine-readable JSON Lines control protocol on top
 * of the validated SIWA MiniRV execution backend.
 */

#include <errno.h>
#include <inttypes.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "siwa_minirv_core.h"
#include "siwa_minirv_protocol.h"

#ifndef SIWA_MINIRV_VERSION
#define SIWA_MINIRV_VERSION "unknown"
#endif

#ifndef SIWA_MINIRV_UPSTREAM_COMMIT
#define SIWA_MINIRV_UPSTREAM_COMMIT "unknown"
#endif

#define SIWA_MINIRV_DEFAULT_MAX_STEPS 1000u

static void
print_version(void)
{
    printf(
        "SIWA MiniRV %s\n",
        SIWA_MINIRV_VERSION);

    printf(
        "mini-rv32ima upstream: %s\n",
        SIWA_MINIRV_UPSTREAM_COMMIT);

    printf(
        "backend status: siwa-native-protocol-active\n");
}

static void
print_upstream(void)
{
    printf(
        "upstream repository: "
        "https://github.com/cnlohr/mini-rv32ima\n");

    printf(
        "upstream commit: %s\n",
        SIWA_MINIRV_UPSTREAM_COMMIT);

    printf(
        "upstream core: mini-rv32ima.h\n");

    printf(
        "license: MIT\n");

    printf(
        "SIWA adaptation: external wrapper + custom local "
        "memory/CSR/timer/peripheral policy + native JSONL control protocol\n");

    printf(
        "upstream source modified: no\n");
}

static void
print_help(
    const char *programName)
{
    printf("Usage:\n");

    printf(
        "  %s --help\n",
        programName);

    printf(
        "  %s --version\n",
        programName);

    printf(
        "  %s --upstream\n",
        programName);

    printf(
        "  %s --self-test\n",
        programName);

    printf(
        "  %s --protocol-self-test\n",
        programName);

    printf(
        "  %s --protocol\n",
        programName);

    printf(
        "  %s --run-bin <program.bin> [max-steps]\n",
        programName);

    printf("\n");

    printf(
        "Stage 20.15-F capabilities:\n");

    printf(
        "  - PC reset at 0x00000000\n");

    printf(
        "  - FETCH 0x00000000-0x000007FF\n");

    printf(
        "  - DATA  0x00000800-0x00001FFF\n");

    printf(
        "  - SPI endpoint 0x00800000-0x00FFFFFF\n");

    printf(
        "  - UART endpoint 0x01000000-0x017FFFFF\n");

    printf(
        "  - Self-FETCH endpoint 0x01800000-0x01FFFFFF\n");

    printf(
        "  - single-core rejection of external-core destinations\n");

    printf(
        "  - SPI READ_4BYTE / WRITE_4BYTE / MEM_POINTER\n");

    printf(
        "  - SPI ERASE_4KB / ERASE_64KB / ERASE_FULL_CHIP\n");

    printf(
        "  - UART functional SIWA bus-packet TX/RX transport\n");

    printf(
        "  - UART load WAITING_IO when no external response exists\n");

    printf(
        "  - Self-FETCH functional read/write routing\n");

    printf(
        "  - BYTE/HALF/WORD local DATA alignment validation\n");

    printf(
        "  - LOAD/STORE access-fault validation\n");

    printf(
        "  - current SIWA CSR whitelist and Zicsr operations\n");

    printf(
        "  - ECALL, EBREAK, MRET and mtvec trap entry\n");

    printf(
        "  - MTIP/MTIE/MIE functional machine timer interrupt\n");

    printf(
        "  - RV32M/RV32A/FENCE -> Illegal Instruction trap\n");

    printf(
        "  - WFI functional NOP\n");

    printf(
        "  - JSON Lines native control protocol over stdin/stdout\n");

    printf(
        "  - hello/capabilities, load, reset, step and bounded run\n");

    printf(
        "  - state/register/CSR inspection over the protocol\n");

    printf(
        "  - UART RX injection and last-TX inspection\n");

    printf(
        "  - explicit unsupported capabilities for pause/continue/breakpoints\n");

    printf("\n");

    printf(
        "Timing note: timer and peripheral activity are functional "
        "backend events, not RTL cycle-accurate timing.\n");

    printf(
        "UART note: the backend models SIWA bus-packet transport; "
        "serial baud/parity timing remains a VCS concern.\n");
}

static int
parse_max_steps(
    const char *text,
    uint64_t *value)
{
    char *end;

    unsigned long long parsed;

    errno =
        0;

    parsed =
        strtoull(
            text,
            &end,
            10);

    if (errno != 0
        || end == text
        || *end != '\0'
        || parsed == 0)
    {
        return 0;
    }

    *value =
        (uint64_t)parsed;

    return 1;
}

static void
print_register_summary(
    const SiwaMiniRVCore *core)
{
    unsigned int index;

    printf("\n");

    printf(
        "REGISTERS\n");

    printf(
        "---------\n");

    for (index = 0;
         index < 32;
         index++)
    {
        printf(
            "x%-2u = 0x%08X%s",
            index,
            siwa_minirv_core_get_register(
                core,
                index),
            ((index + 1) % 4 == 0)
                ? "\n"
                : "    ");
    }
}

static uint32_t
read_csr_for_summary(
    const SiwaMiniRVCore *core,
    uint32_t address)
{
    uint32_t value =
        0;

    if (siwa_minirv_core_read_csr(
            core,
            address,
            &value) != SIWA_CSR_RESULT_OK)
    {
        return 0;
    }

    return value;
}

static void
print_csr_timer_summary(
    const SiwaMiniRVCore *core)
{
    uint64_t mtime =
        siwa_minirv_core_get_mtime(
            core);

    uint64_t mtimecmp =
        siwa_minirv_core_get_mtimecmp(
            core);

    printf("\n");

    printf(
        "CSR/TIMER SUMMARY\n");

    printf(
        "-----------------\n");

    printf(
        "mstatus  = 0x%08X\n",
        read_csr_for_summary(
            core,
            SIWA_CSR_MSTATUS));

    printf(
        "misa     = 0x%08X\n",
        read_csr_for_summary(
            core,
            SIWA_CSR_MISA));

    printf(
        "mie      = 0x%08X\n",
        read_csr_for_summary(
            core,
            SIWA_CSR_MIE));

    printf(
        "mtvec    = 0x%08X\n",
        read_csr_for_summary(
            core,
            SIWA_CSR_MTVEC));

    printf(
        "mip      = 0x%08X\n",
        read_csr_for_summary(
            core,
            SIWA_CSR_MIP));

    printf(
        "mtime    = 0x%016" PRIX64 " (%" PRIu64 ")\n",
        mtime,
        mtime);

    printf(
        "mtimecmp = 0x%016" PRIX64 " (%" PRIu64 ")\n",
        mtimecmp,
        mtimecmp);
}

static void
print_peripheral_summary(
    const SiwaMiniRVCore *core)
{
    SiwaMiniRVBusPacket packet;

    printf("\n");

    printf(
        "PERIPHERAL SUMMARY\n");

    printf(
        "------------------\n");

    printf(
        "SPI pointer = 0x%06X\n",
        siwa_minirv_core_get_spi_pointer(
            core));

    if (siwa_minirv_core_get_last_uart_tx(
            core,
            &packet))
    {
        printf(
            "UART last TX: dest=%u source=%u opcode=%u "
            "address=0x%08X data=0x%08X\n",
            packet.destination,
            packet.source,
            packet.opcode,
            packet.address,
            packet.data);
    }
    else
    {
        printf(
            "UART last TX: none\n");
    }
}

static int
run_binary(
    const char *path,
    uint64_t maxSteps)
{
    SiwaMiniRVCore *core;

    SiwaMiniRVRunResult result;

    size_t loadedSize =
        0;

    char errorMessage[512];

    int exitCode =
        0;

    core =
        siwa_minirv_core_create();

    if (core == NULL)
    {
        fprintf(
            stderr,
            "Unable to create SIWA MiniRV core.\n");

        return 1;
    }

    if (!siwa_minirv_core_load_binary(
            core,
            path,
            &loadedSize,
            errorMessage,
            sizeof(errorMessage)))
    {
        fprintf(
            stderr,
            "Load failed: %s\n",
            errorMessage);

        siwa_minirv_core_destroy(
            core);

        return 1;
    }

    printf(
        "SIWA MiniRV execution\n");

    printf(
        "=====================\n");

    printf(
        "Stage: 20.15-F\n");

    printf(
        "Image: %s\n",
        path);

    printf(
        "Loaded bytes: %zu\n",
        loadedSize);

    printf(
        "Reset PC: 0x%08X\n",
        siwa_minirv_core_get_pc(
            core));

    printf(
        "FETCH: 0x%08X - 0x%08X\n",
        SIWA_MINIRV_FETCH_START,
        SIWA_MINIRV_FETCH_END);

    printf(
        "DATA:  0x%08X - 0x%08X\n",
        SIWA_MINIRV_DATA_START,
        SIWA_MINIRV_DATA_END);

    printf(
        "SPI:   0x%08X - 0x%08X\n",
        SIWA_MINIRV_IO_SPI_START,
        SIWA_MINIRV_IO_SPI_END);

    printf(
        "UART:  0x%08X - 0x%08X\n",
        SIWA_MINIRV_IO_UART_START,
        SIWA_MINIRV_IO_UART_END);

    printf(
        "SELF-FETCH: 0x%08X - 0x%08X\n",
        SIWA_MINIRV_IO_SELF_FETCH_START,
        SIWA_MINIRV_IO_SELF_FETCH_END);

    printf(
        "Max instructions: %" PRIu64 "\n",
        maxSteps);

    result =
        siwa_minirv_core_run(
            core,
            maxSteps);

    printf("\n");

    printf(
        "EXECUTION RESULT\n");

    printf(
        "----------------\n");

    printf(
        "Stop reason: %s\n",
        siwa_minirv_stop_reason_name(
            result.reason));

    printf(
        "Retired instructions: %" PRIu64 "\n",
        result.retiredInstructions);

    printf(
        "PC: 0x%08X\n",
        result.pc);

    printf(
        "Last instruction: 0x%08X\n",
        result.instruction);

    if (result.trapPending)
    {
        printf("\n");

        printf(
            "TRAP / INTERRUPT\n");

        printf(
            "----------------\n");

        printf(
            "mcause: 0x%08X\n",
            result.mcause);

        printf(
            "mepc:   0x%08X\n",
            result.mepc);

        printf(
            "mtval:  0x%08X\n",
            result.mtval);

        printf(
            "Trap entry: SIWA mtvec/mstatus architectural "
            "transition applied.\n");
    }

    print_register_summary(
        core);

    print_csr_timer_summary(
        core);

    print_peripheral_summary(
        core);

    printf("\n");

    switch (result.reason)
    {
        case SIWA_MINIRV_STOP_STEP_LIMIT:

        case SIWA_MINIRV_STOP_NONE:

            exitCode =
                0;

            break;

        case SIWA_MINIRV_STOP_WAITING_IO:

            fprintf(
                stderr,
                "Execution is waiting for an external SIWA I/O response.\n");

            exitCode =
                8;

            break;

        case SIWA_MINIRV_STOP_SYSTEM_PENDING:

            fprintf(
                stderr,
                "Execution reached a SYSTEM/CSR state that is "
                "not implemented by the current SIWA policy.\n");

            exitCode =
                3;

            break;

        case SIWA_MINIRV_STOP_UNSUPPORTED_INSTRUCTION:

            fprintf(
                stderr,
                "Execution reached an instruction outside the "
                "current SIWA execution policy.\n");

            exitCode =
                4;

            break;

        case SIWA_MINIRV_STOP_FETCH_ACCESS_FAULT:

        case SIWA_MINIRV_STOP_FETCH_MISALIGNED:

            fprintf(
                stderr,
                "Execution stopped after a SIWA instruction-fetch "
                "trap; CSR trap entry has been applied.\n");

            exitCode =
                5;

            break;

        case SIWA_MINIRV_STOP_TRAP:

            fprintf(
                stderr,
                "Execution stopped after a SIWA architectural "
                "trap or interrupt; mtvec/mstatus transition "
                "has been applied.\n");

            exitCode =
                7;

            break;

        default:

            fprintf(
                stderr,
                "Execution stopped because of an internal or "
                "upstream backend condition.\n");

            exitCode =
                6;

            break;
    }

    siwa_minirv_core_destroy(
        core);

    return exitCode;
}

int
main(
    int argc,
    char **argv)
{
    if (argc == 1)
    {
        print_help(
            argv[0]);

        return 0;
    }

    if (strcmp(
            argv[1],
            "--help") == 0)
    {
        print_help(
            argv[0]);

        return 0;
    }

    if (strcmp(
            argv[1],
            "--version") == 0)
    {
        print_version();

        return 0;
    }

    if (strcmp(
            argv[1],
            "--upstream") == 0)
    {
        print_upstream();

        return 0;
    }

    if (strcmp(
            argv[1],
            "--self-test") == 0)
    {
        return
            siwa_minirv_core_self_test(
                stdout);
    }

    if (strcmp(
            argv[1],
            "--protocol-self-test") == 0)
    {
        return
            siwa_minirv_protocol_self_test(
                stdout);
    }

    if (strcmp(
            argv[1],
            "--protocol") == 0)
    {
        return
            siwa_minirv_protocol_run(
                stdin,
                stdout);
    }

    if (strcmp(
            argv[1],
            "--run-bin") == 0)
    {
        uint64_t maxSteps =
            SIWA_MINIRV_DEFAULT_MAX_STEPS;

        if (argc != 3
            && argc != 4)
        {
            fprintf(
                stderr,
                "--run-bin requires a binary path and "
                "optionally max-steps.\n");

            return 2;
        }

        if (argc == 4)
        {
            if (!parse_max_steps(
                    argv[3],
                    &maxSteps))
            {
                fprintf(
                    stderr,
                    "Invalid max-steps value: %s\n",
                    argv[3]);

                return 2;
            }
        }

        return
            run_binary(
                argv[2],
                maxSteps);
    }

    fprintf(
        stderr,
        "Unknown option: %s\n",
        argv[1]);

    print_help(
        argv[0]);

    return 2;
}
