/*
 * SIWA MiniRV
 *
 * Stage 20.15-C.
 *
 * Native functional/architectural execution backend.
 */

#include <errno.h>
#include <inttypes.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "siwa_minirv_core.h"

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
        "backend status: local-memory-policy-active\n");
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
        "SIWA adaptation: external wrapper + custom local memory bus\n");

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
        "  %s --run-bin <program.bin> [max-steps]\n",
        programName);

    printf("\n");

    printf(
        "Stage 20.15-C capabilities:\n");

    printf(
        "  - PC reset at 0x00000000\n");

    printf(
        "  - FETCH 0x00000000-0x000007FF\n");

    printf(
        "  - DATA  0x00000800-0x00001FFF\n");

    printf(
        "  - BYTE/HALF/WORD alignment validation\n");

    printf(
        "  - LOAD/STORE access-fault validation\n");

    printf(
        "  - mcause/mepc/mtval trap capture\n");

    printf(
        "  - explicit little-endian local memory bus\n");

    printf(
        "  - RV32M/RV32A/FENCE rejection\n");

    printf(
        "  - WFI functional NOP\n");

    printf("\n");

    printf(
        "Full mtvec/mstatus trap entry and CSR semantics are "
        "intentionally pending.\n");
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
            "TRAP CAPTURE\n");

        printf(
            "------------\n");

        printf(
            "mcause: %u (0x%08X)\n",
            result.mcause,
            result.mcause);

        printf(
            "mepc:   0x%08X\n",
            result.mepc);

        printf(
            "mtval:  0x%08X\n",
            result.mtval);

        printf(
            "Trap entry: captured only; mtvec/mstatus transition "
            "pending later stage.\n");
    }

    print_register_summary(
        core);

    printf("\n");

    switch (result.reason)
    {
        case SIWA_MINIRV_STOP_STEP_LIMIT:
        case SIWA_MINIRV_STOP_NONE:
            exitCode =
                0;
            break;

        case SIWA_MINIRV_STOP_SYSTEM_PENDING:
            fprintf(
                stderr,
                "Execution reached a SYSTEM/CSR instruction whose "
                "SIWA semantics are pending a later stage.\n");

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
                "Execution violated the current SIWA FETCH policy.\n");

            exitCode =
                5;
            break;

        case SIWA_MINIRV_STOP_TRAP:
            fprintf(
                stderr,
                "Execution stopped after capturing a SIWA "
                "memory-access trap.\n");

            exitCode =
                7;
            break;

        default:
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
