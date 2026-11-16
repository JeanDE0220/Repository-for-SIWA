/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.toolchain;

import java.io.IOException;
import java.io.InputStream;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lee la información de líneas DWARF del ELF final de SIWA y construye
 * un mapeo:
 *
 * archivo fuente + línea fuente
 * ->
 * una o más direcciones de PC
 *
 * Ejemplo:
 *
 * main.c : 6
 * ->
 * 0x00000040
 * 0x00000050
 *
 * IMPORTANTE:
 *
 * Una línea fuente puede corresponder legítimamente a varias direcciones
 * de código máquina. Por ello no se presupone una relación 1:1 entre
 * líneas fuente y valores de PC.
 */
public final class SiwaDwarfLineMapper {

    /**
     * Límites temporales para la ejecución de readelf y la recuperación
     * asíncrona de su salida.
     */
    private static final long COMMAND_TIMEOUT_SECONDS =
            30L;

    private static final long OUTPUT_TIMEOUT_SECONDS =
            5L;

    /**
     * Reconoce las filas producidas por:
     *
     * readelf --debug-dump=decodedline program.elf
     *
     * Ejemplos:
     *
     * main.c        5        0x30        x
     * main.c        6        0x40    1   x
     * startup.S    27        0           x
     *
     * Las filas cuyo número de línea es "-" representan marcadores de fin
     * de secuencia y se ignoran.
     */
    private static final Pattern LINE_ENTRY_PATTERN =
            Pattern.compile(
                    "^\\s*"
                            + "(.+?)"
                            + "\\s+"
                            + "(\\d+|-)"
                            + "\\s+"
                            + "(0x[0-9A-Fa-f]+|[0-9A-Fa-f]+)"
                            + "(?:\\s+.*)?$");

    private SiwaDwarfLineMapper() {
        // Clase utilitaria; no debe instanciarse.
    }

    // =========================================================
    // API PÚBLICA
    // =========================================================

    /**
     * Lee e indexa la tabla de líneas DWARF decodificadas contenida en
     * un ELF final.
     *
     * @param compiler ejecutable RISC-V GCC configurado
     * @param elfFile ELF final de SIWA
     * @return resultado completo del mapeo de líneas DWARF
     * @throws InterruptedException si la ejecución es interrumpida
     */
    public static MappingResult map(
            Path compiler,
            Path elfFile)
            throws InterruptedException {

        if (compiler == null) {

            return failure(
                    null,
                    elfFile,
                    List.of(),
                    -1,
                    "The configured RISC-V compiler "
                            + "is unavailable.",
                    "");
        }

        if (elfFile == null
                || !Files.isRegularFile(
                        elfFile)) {

            return failure(
                    null,
                    elfFile,
                    List.of(),
                    -1,
                    "The SIWA ELF file does not exist.",
                    "");
        }

        Path readelf =
                resolveReadelfExecutable(
                        compiler);

        if (readelf == null) {

            return failure(
                    null,
                    elfFile,
                    List.of(),
                    -1,
                    "Unable to resolve readelf from "
                            + "the configured RISC-V toolchain.",
                    "");
        }

        List<String> command =
                List.of(
                        readelf.toString(),
                        "--debug-dump=decodedline",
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

            return failure(
                    readelf,
                    elfFile,
                    command,
                    execution.exitCode(),
                    "readelf was unable to decode "
                            + "DWARF line information.",
                    execution.output());
        }

        return analyzeDecodedLineOutput(
                readelf,
                elfFile,
                command,
                execution);
    }

    // =========================================================
    // ANÁLISIS DWARF
    // =========================================================

    private static MappingResult analyzeDecodedLineOutput(
            Path readelf,
            Path elfFile,
            List<String> command,
            ProcessExecutionResult execution) {

        List<LineEntry> entries =
                new ArrayList<>();

        Map<SourceLineKey, LinkedHashSet<Long>>
                temporaryIndex =
                        new LinkedHashMap<>();

        for (String line
                : execution
                        .output()
                        .split(
                                "\\R",
                                -1)) {

            Matcher matcher =
                    LINE_ENTRY_PATTERN.matcher(
                            line);

            if (!matcher.matches()) {

                continue;
            }

            String sourceFile =
                    normalizeSourceName(
                            matcher.group(
                                    1));

            String lineText =
                    matcher.group(
                            2);

            /*
             * readelf emite "-" al final de cada secuencia del programa de líneas.
             * Ese valor no representa una línea real del código fuente.
             */
            if ("-".equals(
                    lineText)) {

                continue;
            }

            int lineNumber;

            try {

                lineNumber =
                        Integer.parseInt(
                                lineText);

            } catch (NumberFormatException exception) {

                continue;
            }

            if (lineNumber <= 0) {

                continue;
            }

            Long address =
                    parseHexAddress(
                            matcher.group(
                                    3));

            if (address == null) {

                continue;
            }

            LineEntry entry =
                    new LineEntry(
                            sourceFile,
                            lineNumber,
                            address);

            entries.add(
                    entry);

            SourceLineKey key =
                    new SourceLineKey(
                            sourceFile,
                            lineNumber);

            temporaryIndex
                    .computeIfAbsent(
                            key,
                            ignored ->
                                    new LinkedHashSet<>())
                    .add(
                            address);
        }

        Map<SourceLineKey, List<Long>> index =
                new LinkedHashMap<>();

        for (Map.Entry<
                SourceLineKey,
                LinkedHashSet<Long>> entry
                : temporaryIndex.entrySet()) {

            index.put(
                    entry.getKey(),
                    Collections.unmodifiableList(
                            new ArrayList<>(
                                    entry.getValue())));
        }

        boolean success =
                !entries.isEmpty();

        String message =
                success
                        ? "DWARF line mapping completed "
                                + "successfully."
                        : "No usable DWARF source-line "
                                + "entries were found in the ELF.";

        return new MappingResult(
                true,
                success,
                readelf,
                elfFile,
                Collections.unmodifiableList(
                        new ArrayList<>(
                                command)),
                execution.exitCode(),
                Collections.unmodifiableList(
                        new ArrayList<>(
                                entries)),
                Collections.unmodifiableMap(
                        new LinkedHashMap<>(
                                index)),
                message,
                execution.output());
    }

    // =========================================================
    // UTILIDADES DE BÚSQUEDA
    // =========================================================

    /**
     * Devuelve todas las direcciones de PC asociadas con un archivo y una
     * línea fuente.
     *
     * Primero intenta una coincidencia exacta del nombre normalizado; si no
     * existe, compara únicamente el nombre base del archivo.
     */
    public static List<Long> findAddresses(
            MappingResult result,
            String sourceFile,
            int lineNumber) {

        if (result == null
                || sourceFile == null
                || sourceFile.isBlank()
                || lineNumber <= 0) {

            return List.of();
        }

        String normalized =
                normalizeSourceName(
                        sourceFile);

        SourceLineKey exactKey =
                new SourceLineKey(
                        normalized,
                        lineNumber);

        List<Long> exact =
                result.mapping()
                        .get(
                                exactKey);

        if (exact != null) {

            return exact;
        }

        /*
         * decodedline suele mostrar solo el nombre base, por ejemplo:
         *
         * main.c
         *
         * en lugar de:
         *
         * src/application/main.c
         *
         * Por ello se utiliza una búsqueda alternativa conservadora por nombre base.
         */
        String requestedBaseName =
                baseName(
                        normalized);

        Set<Long> matches =
                new LinkedHashSet<>();

        for (Map.Entry<
                SourceLineKey,
                List<Long>> entry
                : result
                        .mapping()
                        .entrySet()) {

            SourceLineKey key =
                    entry.getKey();

            if (key.lineNumber()
                    != lineNumber) {

                continue;
            }

            if (!baseName(
                    key.sourceFile())
                    .equals(
                            requestedBaseName)) {

                continue;
            }

            matches.addAll(
                    entry.getValue());
        }

        return Collections.unmodifiableList(
                new ArrayList<>(
                        matches));
    }

    /**
     * Devuelve todas las líneas mapeadas que pertenecen al archivo fuente solicitado.
     */
    public static Map<Integer, List<Long>>
            findFileMappings(
                    MappingResult result,
                    String sourceFile) {

        if (result == null
                || sourceFile == null
                || sourceFile.isBlank()) {

            return Map.of();
        }

        String normalized =
                normalizeSourceName(
                        sourceFile);

        String requestedBaseName =
                baseName(
                        normalized);

        Map<Integer, LinkedHashSet<Long>> temporary =
                new LinkedHashMap<>();

        for (Map.Entry<
                SourceLineKey,
                List<Long>> entry
                : result
                        .mapping()
                        .entrySet()) {

            SourceLineKey key =
                    entry.getKey();

            boolean exact =
                    key.sourceFile()
                            .equals(
                                    normalized);

            boolean sameBaseName =
                    baseName(
                            key.sourceFile())
                            .equals(
                                    requestedBaseName);

            if (!exact
                    && !sameBaseName) {

                continue;
            }

            temporary
                    .computeIfAbsent(
                            key.lineNumber(),
                            ignored ->
                                    new LinkedHashSet<>())
                    .addAll(
                            entry.getValue());
        }

        Map<Integer, List<Long>> resultMap =
                new LinkedHashMap<>();

        for (Map.Entry<
                Integer,
                LinkedHashSet<Long>> entry
                : temporary.entrySet()) {

            resultMap.put(
                    entry.getKey(),
                    Collections.unmodifiableList(
                            new ArrayList<>(
                                    entry.getValue())));
        }

        return Collections.unmodifiableMap(
                resultMap);
    }

    // =========================================================
    // RESOLUCIÓN DE HERRAMIENTAS
    // =========================================================

    /**
     * Resuelve readelf a partir de la ruta del GCC configurado.
     *
     * Ejemplo:
     *
     * riscv64-unknown-elf-gcc
     *
     * se convierte en:
     *
     * riscv64-unknown-elf-readelf
     */
    private static Path resolveReadelfExecutable(
            Path compiler) {

        if (compiler == null
                || compiler.getFileName() == null) {

            return null;
        }

        String compilerName =
                compiler
                        .getFileName()
                        .toString();

        String readelfName;

        if (compilerName.endsWith(
                "gcc.exe")) {

            readelfName =
                    compilerName.substring(
                            0,
                            compilerName.length() - 7)
                            + "readelf.exe";

        } else if (compilerName.endsWith(
                "gcc")) {

            readelfName =
                    compilerName.substring(
                            0,
                            compilerName.length() - 3)
                            + "readelf";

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
                            readelfName);

            if (Files.isRegularFile(
                    sibling)) {

                return sibling;
            }
        }

        /*
         * Permite que ProcessBuilder resuelva el comando mediante PATH cuando no existe un ejecutable hermano.
         */
        return Path.of(
                readelfName);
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
                    "Unable to start readelf: "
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
                            "DWARF inspection command timed out."));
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

                                return "Unable to read readelf output: "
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

            return "DWARF output reading was interrupted.";

        } catch (ExecutionException
                | TimeoutException exception) {

            return "Unable to retrieve DWARF output.";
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
    // NORMALIZACIÓN
    // =========================================================

    private static String normalizeSourceName(
            String sourceName) {

        if (sourceName == null) {

            return "";
        }

        return sourceName
                .trim()
                .replace(
                        '\\',
                        '/');
    }

    private static String baseName(
            String sourceName) {

        String normalized =
                normalizeSourceName(
                        sourceName);

        int separator =
                normalized.lastIndexOf(
                        '/');

        if (separator >= 0
                && separator
                        < normalized.length() - 1) {

            return normalized.substring(
                    separator + 1);
        }

        return normalized;
    }

    private static Long parseHexAddress(
            String text) {

        if (text == null
                || text.isBlank()) {

            return null;
        }

        String normalized =
                text
                        .trim()
                        .toLowerCase(
                                Locale.ROOT);

        if (normalized.startsWith(
                "0x")) {

            normalized =
                    normalized.substring(
                            2);
        }

        try {

            return Long.parseUnsignedLong(
                    normalized,
                    16);

        } catch (NumberFormatException exception) {

            return null;
        }
    }

    // =========================================================
    // FALLOS
    // =========================================================

    private static MappingResult failure(
            Path readelf,
            Path elfFile,
            List<String> command,
            int exitCode,
            String message,
            String rawOutput) {

        return new MappingResult(
                false,
                false,
                readelf,
                elfFile,
                command == null
                        ? List.of()
                        : List.copyOf(
                                command),
                exitCode,
                List.of(),
                Map.of(),
                message,
                rawOutput == null
                        ? ""
                        : rawOutput);
    }

    // =========================================================
    // RESULTADOS
    // =========================================================

    /**
     * Identifica una línea del código fuente.
     */
    public record SourceLineKey(
            String sourceFile,
            int lineNumber) {
    }

    /**
     * Representa una entrada de línea DWARF decodificada.
     */
    public record LineEntry(
            String sourceFile,
            int lineNumber,
            long address) {

        public String formattedAddress() {

            return formatAddress(
                    address);
        }
    }

    /**
     * Representa el mapeo completo de líneas decodificadas.
     */
    public record MappingResult(
            boolean executed,
            boolean success,
            Path readelf,
            Path elfFile,
            List<String> command,
            int exitCode,
            List<LineEntry> entries,
            Map<SourceLineKey, List<Long>> mapping,
            String message,
            String rawOutput) {

        public int entryCount() {

            return entries.size();
        }

        public int sourceLineCount() {

            return mapping.size();
        }

        /**
         * Devuelve la cantidad de nombres de archivo distintos presentes en la tabla de líneas decodificadas.
         */
        public int sourceFileCount() {

            Set<String> files =
                    new LinkedHashSet<>();

            for (SourceLineKey key
                    : mapping.keySet()) {

                files.add(
                        key.sourceFile());
            }

            return files.size();
        }

        /**
         * Búsqueda auxiliar de direcciones por archivo y línea.
         */
        public List<Long> addressesFor(
                String sourceFile,
                int lineNumber) {

            return findAddresses(
                    this,
                    sourceFile,
                    lineNumber);
        }

        /**
         * Búsqueda auxiliar de todas las líneas correspondientes a un archivo fuente.
         */
        public Map<Integer, List<Long>> mappingsFor(
                String sourceFile) {

            return findFileMappings(
                    this,
                    sourceFile);
        }
    }

    // =========================================================
    // RESULTADO INTERNO
    // =========================================================

    private record ProcessExecutionResult(
            int exitCode,
            String output) {
    }

    // =========================================================
    // FORMATO
    // =========================================================

    public static String formatAddress(
            long address) {

        return String.format(
                "0x%08X",
                address);
    }
}