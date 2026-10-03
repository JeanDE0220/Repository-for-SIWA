/*
 * SIWA MiniRV
 *
 * Created by: Jean Paul Dobrosky Espinoza
 *
 * Bootstrap executable for the future SIWA
 * functional/architectural execution backend.
 *
 * Stage 20.15-A.
 *
 * IMPORTANT:
 *
 * This stage does NOT execute RISC-V instructions.
 *
 * mini-rv32ima is incorporated only as an upstream
 * core baseline.
 *
 * SIWA-specific ISA, memory, CSR, trap and peripheral
 * behavior will be introduced in later stages.
 */

#include <stdint.h>
#include <stdio.h>
#include <string.h>

/*
 * mini-rv32ima uses static linkage by default.
 *
 * During the bootstrap stage the execution implementation is not
 * enabled yet, so use external linkage for the upstream prototype
 * to avoid declaring an unused static function.
 */
#define MINIRV32_DECORATE extern
#include "mini-rv32ima.h"

#ifndef SIWA_MINIRV_VERSION
#define SIWA_MINIRV_VERSION "unknown"
#endif

#ifndef SIWA_MINIRV_UPSTREAM_COMMIT
#define SIWA_MINIRV_UPSTREAM_COMMIT "unknown"
#endif

static void print_version(void)
{
    printf(
        "SIWA MiniRV %s\n",
        SIWA_MINIRV_VERSION);

    printf(
        "mini-rv32ima upstream: %s\n",
        SIWA_MINIRV_UPSTREAM_COMMIT);

    printf(
        "backend status: bootstrap-only\n");
}

static void print_upstream(void)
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
}

static void print_help(
    const char *program_name)
{
    printf(
        "Usage: %s [option]\n",
        program_name);

    printf("\n");

    printf(
        "SIWA MiniRV bootstrap executable.\n");

    printf("\n");

    printf(
        "This stage does not execute SIWA programs yet.\n");

    printf("\n");

    printf(
        "Options:\n");

    printf(
        "  --help       Show this help message\n");

    printf(
        "  --version    Show SIWA MiniRV version\n");

    printf(
        "  --upstream   Show imported upstream information\n");

    printf(
        "  --self-test  Run bootstrap integration checks\n");
}

static int run_self_test(void)
{
    struct MiniRV32IMAState state = {0};

    size_t register_count =
        sizeof(state.regs)
        / sizeof(state.regs[0]);

    int success = 1;

    printf(
        "SIWA MiniRV bootstrap self-test\n");

    printf(
        "--------------------------------\n");

    printf(
        "uint32_t width: %zu bytes\n",
        sizeof(uint32_t));

    printf(
        "upstream register count: %zu\n",
        register_count);

    printf(
        "initial PC: 0x%08X\n",
        state.pc);

    /*
     * These checks validate only integration of the
     * upstream data structure.
     *
     * They do NOT validate SIWA execution behavior.
     */

    if (sizeof(uint32_t) != 4)
    {
        fprintf(
            stderr,
            "[FAILED] uint32_t is not 32 bits.\n");

        success = 0;
    }

    if (register_count != 32)
    {
        fprintf(
            stderr,
            "[FAILED] upstream state does not expose "
            "32 general-purpose registers.\n");

        success = 0;
    }

    if (state.pc != 0)
    {
        fprintf(
            stderr,
            "[FAILED] zero-initialized bootstrap PC "
            "is not zero.\n");

        success = 0;
    }

    if (!success)
    {
        printf(
            "RESULT: FAILED\n");

        return 1;
    }

    printf(
        "RESULT: SUCCESS\n");

    printf(
        "NOTE: instruction execution is intentionally "
        "disabled in stage 20.15-A.\n");

    return 0;
}

int main(
    int argc,
    char **argv)
{
    if (argc == 1)
    {
        print_help(
            argv[0]);

        return 0;
    }

    if (argc != 2)
    {
        fprintf(
            stderr,
            "Invalid number of arguments.\n");

        print_help(
            argv[0]);

        return 2;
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
        return run_self_test();
    }

    fprintf(
        stderr,
        "Unknown option: %s\n",
        argv[1]);

    print_help(
        argv[0]);

    return 2;
}
