/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Valida las instrucciones reales de máquina contenidas en el ELF final de SIWA.
 *
 * program.elf
 * ->
 * objdump -d -M no-aliases
 * ->
 * instrucciones reales decodificadas
 * ->
 * lista permitida por SiwaArchitecture
 *
 * La validación se realiza sobre el ELF final, no sobre Assembly a nivel
 * de fuente. Así se comprueba lo que recibe el procesador después de
 * compilar C, expandir Assembly, integrar libgcc y enlazar.
 *
 * La lista de instrucciones soportadas no se codifica en esta clase;
 * SiwaArchitecture se mantiene como fuente arquitectónica central.
 */
public final class SiwaElfInstructionValidator {

    /**
     * Límites temporales aplicados a objdump y a la lectura asíncrona
     * de su salida.
     */
    private static final long COMMAND_TIMEOUT_SECONDS =
            30L;

    private static final long OUTPUT_TIMEOUT_SECONDS =
            5L;

    /**
     * Reconoce encabezados de símbolos producidos por objdump.
     *
     * Ejemplo:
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
     * Reconoce una instrucción decodificada por GNU objdump.
     *
     * Ejemplos:
     *
     * 30: fe010113 addi sp,sp,-32
     * 34: 00112e23 sw ra,28(sp)
     * f8: 00050... ...
     *
     * El grupo del mnemónico también acepta entradas que empiezan con ".",
     * evitando que palabras sin decodificar superen silenciosamente la
     * lista permitida de SIWA.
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
        // Clase utilitaria; no debe instanciarse.
    }

    // =========================================================
    // API PÚBLICA
    // =========================================================

    /**
     * Valida un ELF final contra la lista actual de instrucciones de hardware
     * permitidas por SIWA.
     *
     * @param compiler ejecutable GCC configurado
     * @param elfFile ELF ejecutable final
     * @return resultado de validación de instrucciones del ELF
     * @throws InterruptedException si la ejecución es interrumpida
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
    // ANÁLISIS DE OBJDUMP
    // =========================================================

    /**
     * Analiza la salida de objdump y valida cada instrucción decodificada contra SiwaArchitecture.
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
                 * Una dirección malformada de objdump no debe convertirse silenciosamente en una instrucción válida.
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
             * SiwaArchitecture constituye la lista permitida y representa las 47 instrucciones públicas de hardware confirmadas para SIWA.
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
    // RESOLUCIÓN DE OBJDUMP
    // =========================================================

    /**
     * Resuelve objdump a partir de la ruta del GCC configurado.
     *
     * Ejemplo:
     *
     * /usr/bin/riscv64-unknown-elf-gcc
     *
     * se convierte en:
     *
     * /usr/bin/riscv64-unknown-elf-objdump
     *
     * También funciona con una cadena riscv32 cuando ese compilador está
     * configurado por el usuario.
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
         * Como alternativa, permite que ProcessBuilder resuelva el comando mediante el PATH del sistema operativo.
         */
        return Path.of(
                objdumpName);
    }

    // =========================================================
    // EJECUCIÓN DE PROCESOS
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
    // RESULTADOS
    // =========================================================

    /**
     * Representa una aparición de una instrucción del ELF no soportada por el perfil SIWA actual.
     */
    public record UnsupportedInstruction(
            long address,
            String encoding,
            String mnemonic,
            String symbol,
            String disassemblyLine) {

        /**
         * Devuelve la dirección hexadecimal con ancho fijo.
         */
        public String formattedAddress() {

            return String.format(
                    "0x%08X",
                    address);
        }
    }

    /**
     * Resultado completo de la validación de instrucciones posterior al enlazado.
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
    // RESULTADO INTERNO
    // =========================================================

    private record ProcessExecutionResult(
            int exitCode,
            String output) {
    }
}