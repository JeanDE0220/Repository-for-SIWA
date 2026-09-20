/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.toolchain;

import java.io.IOException;
import java.io.InputStream;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;

/**
 * Validates the real machine instructions contained
 * in a final SIWA ELF executable.
 *
 * Stage 20.11:
 *
 * program.elf
 *      ->
 * objdump -d -M no-aliases
 *      ->
 * real decoded instructions
 *      ->
 * SiwaArchitecture hardware whitelist
 *
 * IMPORTANT:
 *
 * This validator works on the FINAL ELF rather than
 * on source-level Assembly.
 *
 * Therefore it validates what the processor would
 * actually receive after:
 *
 * - C compilation
 * - Assembly expansion
 * - libgcc integration
 * - linking
 *
 * The supported instruction list is NOT hardcoded
 * here.
 *
 * SiwaArchitecture remains the single source of
 * architectural truth.
 */
public final class SiwaElfInstructionValidator {

    private static final long COMMAND_TIMEOUT_SECONDS =
            30L;

    private static final long OUTPUT_TIMEOUT_SECONDS =
            5L;

    /**
     * Matches objdump symbol headers.
     *
     * Example:
     *
     * 00000030 <main>:
     */
    private static final Pattern SYMBOL_PATTERN =
            Pattern.compile(
                    "^\\s*"
                            + "([0-9A-Fa-f]+)"
                            + "\\s+"
                            + "<([^>]+)>:"
                            + "\\s*$");

    /**
     * Matches one decoded instruction from GNU objdump.
     *
     * Examples:
     *
     * 30: fe010113 addi sp,sp,-32
     * 34: 00112e23 sw ra,28(sp)
     * f8: 00050... ...
     *
     * The mnemonic group also accepts entries beginning
     * with '.' so undecoded/raw words can never silently
     * pass the SIWA whitelist.
     */
    private static final Pattern INSTRUCTION_PATTERN =
            Pattern.compile(
                    "^\\s*"
                            + "([0-9A-Fa-f]+)"
                            + ":"
                            + "\\s+"
                            + "([0-9A-Fa-f]{4,16})"
                            + "\\s+"
                            + "([.A-Za-z_][A-Za-z0-9_.]*)"
                            + "(?:\\s+.*)?$");

    private SiwaElfInstructionValidator() {
        // Utility class.
    }

    // =========================================================
    // PUBLIC API
    // =========================================================

    /**
     * Validates one final ELF against the current
     * SIWA hardware instruction whitelist.
     *
     * @param compiler configured GCC executable
     * @param elfFile final executable ELF
     * @return ELF instruction validation result
     * @throws InterruptedException if execution is interrupted
     */
    public static ValidationResult validate(
            Path compiler,
            Path elfFile)
            throws InterruptedException {

        if (compiler == null) {

            return new ValidationResult(
                    false,
                    false,
                    null,
                    elfFile,
                    List.of(),
                    -1,
                    0,
                    0,
                    List.of(),
                    "Unable to locate objdump because the "
                            + "configured GCC executable is unavailable.",
                    "");
        }

        if (elfFile == null
                || !Files.isRegularFile(
                        elfFile)) {

            return new ValidationResult(
                    false,
                    false,
                    null,
                    elfFile,
                    List.of(),
                    -1,
                    0,
                    0,
                    List.of(),
                    "The SIWA ELF file does not exist.",
                    "");
        }

        Path objdump =
                resolveObjdumpExecutable(
                        compiler);

        if (objdump == null) {

            return new ValidationResult(
                    false,
                    false,
                    null,
                    elfFile,
                    List.of(),
                    -1,
                    0,
                    0,
                    List.of(),
                    "Unable to determine the RISC-V objdump executable.",
                    "");
        }

        List<String> command =
                List.of(
                        objdump.toString(),
                        "-d",
                        "-M",
                        "no-aliases",
                        elfFile
                                .toAbsolutePath()
                                .normalize()
                                .toString());

        ProcessExecutionResult execution =
                executeCommand(
                        command,
                        elfFile
                                .toAbsolutePath()
                                .normalize()
                                .getParent());

        if (execution.exitCode() != 0) {

            return new ValidationResult(
                    true,
                    false,
                    objdump,
                    elfFile,
                    Collections.unmodifiableList(
                            new ArrayList<>(
                                    command)),
                    execution.exitCode(),
                    0,
                    0,
                    List.of(),
                    "objdump was unable to analyze the SIWA ELF.",
                    execution.output());
        }

        return analyzeObjdumpOutput(
                objdump,
                elfFile,
                command,
                execution);
    }

    // =========================================================
    // OBJDUMP ANALYSIS
    // =========================================================

    /**
     * Parses objdump output and validates every decoded
     * instruction against SiwaArchitecture.
     */
    private static ValidationResult analyzeObjdumpOutput(
            Path objdump,
            Path elfFile,
            List<String> command,
            ProcessExecutionResult execution) {

        String output =
                execution.output();

        String[] lines =
                output.split(
                        "\\R",
                        -1);

        String currentSymbol =
                "";

        int totalInstructions =
                0;

        int supportedInstructions =
                0;

        List<UnsupportedInstruction> unsupported =
                new ArrayList<>();

        for (String line : lines) {

            Matcher symbolMatcher =
                    SYMBOL_PATTERN.matcher(
                            line);

            if (symbolMatcher.matches()) {

                currentSymbol =
                        symbolMatcher.group(
                                2);

                continue;
            }

            Matcher instructionMatcher =
                    INSTRUCTION_PATTERN.matcher(
                            line);

            if (!instructionMatcher.matches()) {

                continue;
            }

            long address;

            try {

                address =
                        Long.parseUnsignedLong(
                                instructionMatcher.group(
                                        1),
                                16);

            } catch (NumberFormatException exception) {

                /*
                 * A malformed objdump address should not
                 * silently become a valid instruction.
                 */
                continue;
            }

            String encoding =
                    instructionMatcher.group(
                            2);

            String mnemonic =
                    instructionMatcher.group(
                            3)
                            .toLowerCase(
                                    Locale.ROOT);

            totalInstructions++;

            /*
             * SiwaArchitecture is the whitelist.
             *
             * It currently represents the 47 confirmed
             * public SIWA hardware instructions.
             */
            boolean supported =
                    SiwaArchitecture
                            .getInstance()
                            .getInstructionByName(
                                    mnemonic) != null;

            if (supported) {

                supportedInstructions++;

                continue;
            }

            unsupported.add(
                    new UnsupportedInstruction(
                            address,
                            encoding,
                            mnemonic,
                            currentSymbol,
                            line.trim()));
        }

        if (totalInstructions == 0) {

            return new ValidationResult(
                    true,
                    false,
                    objdump,
                    elfFile,
                    Collections.unmodifiableList(
                            new ArrayList<>(
                                    command)),
                    execution.exitCode(),
                    0,
                    0,
                    List.of(),
                    "No executable instructions were found "
                            + "in the final SIWA ELF.",
                    output);
        }

        boolean success =
                unsupported.isEmpty();

        String message =
                success
                        ? "ELF instruction validation completed successfully. "
                                + "All decoded instructions belong to the "
                                + "current SIWA hardware profile."
                        : "ELF instruction validation failed. "
                                + unsupported.size()
                                + " unsupported instruction occurrence(s) "
                                + "were found.";

        return new ValidationResult(
                true,
                success,
                objdump,
                elfFile,
                Collections.unmodifiableList(
                        new ArrayList<>(
                                command)),
                execution.exitCode(),
                totalInstructions,
                supportedInstructions,
                Collections.unmodifiableList(
                        unsupported),
                message,
                output);
    }

    // =========================================================
    // OBJDUMP RESOLUTION
    // =========================================================

    /**
     * Resolves objdump from the configured GCC path.
     *
     * Example:
     *
     * /usr/bin/riscv64-unknown-elf-gcc
     *
     * becomes:
     *
     * /usr/bin/riscv64-unknown-elf-objdump
     *
     * This also works with a riscv32 toolchain when
     * that compiler is configured by the user.
     */
    private static Path resolveObjdumpExecutable(
            Path compiler) {

        if (compiler == null
                || compiler.getFileName() == null) {

            return null;
        }

        String compilerName =
                compiler
                        .getFileName()
                        .toString();

        String objdumpName;

        if (compilerName.endsWith(
                "gcc")) {

            objdumpName =
                    compilerName.substring(
                            0,
                            compilerName.length() - 3)
                            + "objdump";

        } else if (compilerName.endsWith(
                "gcc.exe")) {

            objdumpName =
                    compilerName.substring(
                            0,
                            compilerName.length() - 7)
                            + "objdump.exe";

        } else {

            return null;
        }

        Path parent =
                compiler
                        .toAbsolutePath()
                        .normalize()
                        .getParent();

        if (parent != null) {

            Path sibling =
                    parent.resolve(
                            objdumpName);

            if (Files.isRegularFile(
                    sibling)) {

                return sibling;
            }
        }

        /*
         * Fallback:
         *
         * Allow ProcessBuilder to resolve the command
         * through the operating-system PATH.
         */
        return Path.of(
                objdumpName);
    }

    // =========================================================
    // PROCESS EXECUTION
    // =========================================================

    private static ProcessExecutionResult executeCommand(
            List<String> command,
            Path workingDirectory)
            throws InterruptedException {

        ProcessBuilder builder =
                new ProcessBuilder(
                        command);

        if (workingDirectory != null) {

            builder.directory(
                    workingDirectory
                            .toFile());
        }

        builder.redirectErrorStream(
                true);

        Process process;

        try {

            process =
                    builder.start();

        } catch (IOException exception) {

            return new ProcessExecutionResult(
                    -1,
                    "Unable to start objdump: "
                            + exception.getMessage());
        }

        CompletableFuture<String> outputFuture =
                readOutputAsync(
                        process);

        boolean finished =
                process.waitFor(
                        COMMAND_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS);

        if (!finished) {

            process.destroyForcibly();

            String output =
                    getProcessOutput(
                            outputFuture);

            return new ProcessExecutionResult(
                    -1,
                    appendMessage(
                            output,
                            "objdump command timed out."));
        }

        return new ProcessExecutionResult(
                process.exitValue(),
                getProcessOutput(
                        outputFuture));
    }

    private static CompletableFuture<String> readOutputAsync(
            Process process) {

        return CompletableFuture
                .supplyAsync(
                        () -> {

                            try (
                                InputStream input =
                                        process
                                                .getInputStream()
                            ) {

                                return new String(
                                        input.readAllBytes(),
                                        StandardCharsets.UTF_8)
                                        .trim();

                            } catch (IOException exception) {

                                return "Unable to read objdump output: "
                                        + exception.getMessage();
                            }
                        });
    }

    private static String getProcessOutput(
            CompletableFuture<String> outputFuture) {

        try {

            return outputFuture.get(
                    OUTPUT_TIMEOUT_SECONDS,
                    TimeUnit.SECONDS);

        } catch (InterruptedException exception) {

            Thread.currentThread()
                    .interrupt();

            return "objdump output reading was interrupted.";

        } catch (ExecutionException
                | TimeoutException exception) {

            return "Unable to retrieve objdump output.";
        }
    }

    private static String appendMessage(
            String current,
            String additional) {

        if (current == null
                || current.isBlank()) {

            return additional;
        }

        return current
                + System.lineSeparator()
                + additional;
    }

    // =========================================================
    // RESULTS
    // =========================================================

    /**
     * One instruction occurrence in the ELF that is
     * not supported by the current SIWA profile.
     */
    public record UnsupportedInstruction(
            long address,
            String encoding,
            String mnemonic,
            String symbol,
            String disassemblyLine) {

        /**
         * Returns a fixed-width hexadecimal address.
         */
        public String formattedAddress() {

            return String.format(
                    "0x%08X",
                    address);
        }
    }

    /**
     * Complete post-link instruction validation result.
     */
    public record ValidationResult(
            boolean executed,
            boolean success,
            Path objdump,
            Path elfFile,
            List<String> command,
            int exitCode,
            int totalInstructions,
            int supportedInstructions,
            List<UnsupportedInstruction> unsupportedInstructions,
            String message,
            String rawOutput) {

        public int unsupportedInstructionCount() {

            return unsupportedInstructions.size();
        }
    }

    // =========================================================
    // INTERNAL RESULT
    // =========================================================

    private record ProcessExecutionResult(
            int exitCode,
            String output) {
    }
}
