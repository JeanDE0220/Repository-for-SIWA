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
import java.util.List;
import java.util.Locale;
import java.util.Map;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;

import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion.RegionType;

/**
 * Valida la distribución real de memoria contenida en el ELF final de SIWA.
 *
 * program.elf
 * ->
 * readelf -h
 * readelf -SW
 * nm -n
 * ->
 * punto de entrada final del ELF
 * secciones
 * símbolos
 * ->
 * regiones de memoria de SiwaArchitecture
 *
 * Las direcciones arquitectónicas no se codifican directamente aquí.
 * SiwaArchitecture permanece como fuente central del mapa de memoria.
 */
public final class SiwaElfMemoryValidator {

    /**
     * Límites temporales empleados al ejecutar readelf/nm y recuperar
     * su salida.
     */
    private static final long COMMAND_TIMEOUT_SECONDS =
            30L;

    private static final long OUTPUT_TIMEOUT_SECONDS =
            5L;

    /**
     * Ejemplo:
     *
     * Entry point address:               0x0
     */
    private static final Pattern ENTRY_POINT_PATTERN =
            Pattern.compile(
                    "^\\s*Entry point address:\\s*"
                            + "(0x[0-9A-Fa-f]+)"
                            + "\\s*$",
                    Pattern.MULTILINE);

    /**
     * Analiza una entrada de sección de readelf en formato ancho.
     *
     * Ejemplo:
     *
     * [ 1] .text PROGBITS 00000000 001000 0001ac
     * 00 AX 0 0 4
     */
    private static final Pattern SECTION_PATTERN =
            Pattern.compile(
                    "^\\s*"
                            + "\\[\\s*(\\d+)\\]"
                            + "\\s+"
                            + "(\\S+)"
                            + "\\s+"
                            + "(\\S+)"
                            + "\\s+"
                            + "([0-9A-Fa-f]+)"
                            + "\\s+"
                            + "([0-9A-Fa-f]+)"
                            + "\\s+"
                            + "([0-9A-Fa-f]+)"
                            + "\\s+"
                            + "([0-9A-Fa-f]+)"
                            + "\\s+"
                            + "([A-Z]*)"
                            + "\\s+"
                            + "(\\d+)"
                            + "\\s+"
                            + "(\\d+)"
                            + "\\s+"
                            + "(\\d+)"
                            + "\\s*$");

    /**
     * Analiza la salida de nm.
     *
     * Ejemplo:
     *
     * 00000000 T _start
     * 00002000 B __stack_top
     */
    private static final Pattern SYMBOL_PATTERN =
            Pattern.compile(
                    "^\\s*"
                            + "([0-9A-Fa-f]+)"
                            + "\\s+"
                            + "([A-Za-z?])"
                            + "\\s+"
                            + "(\\S+)"
                            + "\\s*$");

    private SiwaElfMemoryValidator() {
        // Clase utilitaria; no debe instanciarse.
    }

    // =========================================================
    // API PÚBLICA
    // =========================================================

    /**
     * Valida un ELF final contra el mapa de memoria arquitectónico actual de SIWA.
     *
     * @param compiler ejecutable RISC-V GCC configurado
     * @param elfFile ELF final de SIWA
     * @return resultado de validación
     * @throws InterruptedException si la ejecución es interrumpida
     */
    public static ValidationResult validate(
            Path compiler,
            Path elfFile)
            throws InterruptedException {

        if (compiler == null) {

            return failureNotExecuted(
                    elfFile,
                    "The configured RISC-V compiler "
                            + "is unavailable.");
        }

        if (elfFile == null
                || !Files.isRegularFile(
                        elfFile)) {

            return failureNotExecuted(
                    elfFile,
                    "The SIWA ELF file does not exist.");
        }

        Path readelf =
                resolveSiblingTool(
                        compiler,
                        "readelf");

        Path nm =
                resolveSiblingTool(
                        compiler,
                        "nm");

        if (readelf == null
                || nm == null) {

            return failureNotExecuted(
                    elfFile,
                    "Unable to resolve readelf or nm "
                            + "from the configured toolchain.");
        }

        Path workingDirectory =
                elfFile
                        .toAbsolutePath()
                        .normalize()
                        .getParent();

        // -----------------------------------------------------
        // ENCABEZADO ELF
        // -----------------------------------------------------

        List<String> headerCommand =
                List.of(
                        readelf.toString(),
                        "-h",
                        elfFile
                                .toAbsolutePath()
                                .normalize()
                                .toString());

        ProcessExecutionResult headerExecution =
                executeCommand(
                        headerCommand,
                        workingDirectory);

        if (headerExecution.exitCode() != 0) {

            return failureExecuted(
                    readelf,
                    nm,
                    elfFile,
                    headerCommand,
                    List.of(),
                    List.of(),
                    headerExecution.output(),
                    "readelf was unable to read the ELF header.");
        }

        // -----------------------------------------------------
        // SECCIONES ELF
        // -----------------------------------------------------

        List<String> sectionsCommand =
                List.of(
                        readelf.toString(),
                        "-SW",
                        elfFile
                                .toAbsolutePath()
                                .normalize()
                                .toString());

        ProcessExecutionResult sectionsExecution =
                executeCommand(
                        sectionsCommand,
                        workingDirectory);

        if (sectionsExecution.exitCode() != 0) {

            return failureExecuted(
                    readelf,
                    nm,
                    elfFile,
                    headerCommand,
                    sectionsCommand,
                    List.of(),
                    sectionsExecution.output(),
                    "readelf was unable to read ELF sections.");
        }

        // -----------------------------------------------------
        // TABLA DE SÍMBOLOS
        // -----------------------------------------------------

        List<String> symbolsCommand =
                List.of(
                        nm.toString(),
                        "-n",
                        elfFile
                                .toAbsolutePath()
                                .normalize()
                                .toString());

        ProcessExecutionResult symbolsExecution =
                executeCommand(
                        symbolsCommand,
                        workingDirectory);

        if (symbolsExecution.exitCode() != 0) {

            return failureExecuted(
                    readelf,
                    nm,
                    elfFile,
                    headerCommand,
                    sectionsCommand,
                    symbolsCommand,
                    symbolsExecution.output(),
                    "nm was unable to read ELF symbols.");
        }

        return analyze(
                readelf,
                nm,
                elfFile,
                headerCommand,
                sectionsCommand,
                symbolsCommand,
                headerExecution.output(),
                sectionsExecution.output(),
                symbolsExecution.output());
    }

    // =========================================================
    // ANÁLISIS
    // =========================================================

    private static ValidationResult analyze(
            Path readelf,
            Path nm,
            Path elfFile,
            List<String> headerCommand,
            List<String> sectionsCommand,
            List<String> symbolsCommand,
            String headerOutput,
            String sectionsOutput,
            String symbolsOutput) {

        List<MemoryIssue> issues =
                new ArrayList<>();

        Long entryPoint =
                parseEntryPoint(
                        headerOutput);

        List<ElfSection> sections =
                parseSections(
                        sectionsOutput);

        Map<String, ElfSymbol> symbols =
                parseSymbols(
                        symbolsOutput);

        SiwaMemoryRegion instructionRegion =
                findRegion(
                        RegionType.INSTRUCTION_LOCAL);

        SiwaMemoryRegion dataRegion =
                findRegion(
                        RegionType.DATA_LOCAL);

        if (instructionRegion == null) {

            issues.add(
                    new MemoryIssue(
                            Severity.ERROR,
                            "ARCHITECTURE",
                            "INSTRUCTION_LOCAL",
                            null,
                            null,
                            "The current SIWA architecture does not "
                                    + "define INSTRUCTION_LOCAL."));
        }

        if (dataRegion == null) {

            issues.add(
                    new MemoryIssue(
                            Severity.ERROR,
                            "ARCHITECTURE",
                            "DATA_LOCAL",
                            null,
                            null,
                            "The current SIWA architecture does not "
                                    + "define DATA_LOCAL."));
        }

        // -----------------------------------------------------
        // PUNTO DE ENTRADA / _start
        // -----------------------------------------------------

        ElfSymbol startSymbol =
                symbols.get(
                        "_start");

        if (entryPoint == null) {

            issues.add(
                    new MemoryIssue(
                            Severity.ERROR,
                            "ENTRY_POINT",
                            "_start",
                            null,
                            null,
                            "Unable to determine the ELF entry point."));
        }

        if (startSymbol == null) {

            issues.add(
                    new MemoryIssue(
                            Severity.ERROR,
                            "SYMBOL",
                            "_start",
                            null,
                            null,
                            "The final ELF does not define _start."));
        }

        if (entryPoint != null
                && startSymbol != null
                && entryPoint.longValue()
                        != startSymbol.address()) {

            issues.add(
                    new MemoryIssue(
                            Severity.ERROR,
                            "ENTRY_POINT",
                            "_start",
                            entryPoint,
                            startSymbol.address(),
                            "The ELF entry point does not match "
                                    + "the _start symbol."));
        }

        if (startSymbol != null
                && instructionRegion != null
                && !containsAddress(
                        instructionRegion,
                        startSymbol.address())) {

            issues.add(
                    new MemoryIssue(
                            Severity.ERROR,
                            "SYMBOL",
                            "_start",
                            startSymbol.address(),
                            null,
                            "_start is outside INSTRUCTION_LOCAL."));
        }

        // -----------------------------------------------------
        // SECCIONES ASIGNADAS
        // -----------------------------------------------------

        int allocatedSections =
                0;

        int validAllocatedSections =
                0;

        for (ElfSection section : sections) {

            if (!section.isAllocated()) {

                continue;
            }

            allocatedSections++;

            /*
             * Las secciones de longitud cero no ocupan un rango de direcciones.
             *
             * Aun así, cuando es posible, se verifica su dirección inicial contra la
             * región esperada.
             */
            boolean sectionValid =
                    validateAllocatedSection(
                            section,
                            instructionRegion,
                            dataRegion,
                            issues);

            if (sectionValid) {

                validAllocatedSections++;
            }
        }

        // -----------------------------------------------------
        // SÍMBOLOS DE PILA
        // -----------------------------------------------------

        validateStack(
                symbols,
                dataRegion,
                issues);

        // -----------------------------------------------------
        // DATOS ESTÁTICOS VS PILA
        // -----------------------------------------------------

        validateStaticDataVsStack(
                symbols,
                issues);

        boolean success =
                issues.stream()
                        .noneMatch(
                                issue ->
                                        issue.severity()
                                                == Severity.ERROR);

        String message =
                success
                        ? "ELF memory-map validation completed "
                                + "successfully. All allocated sections "
                                + "and critical runtime symbols satisfy "
                                + "the current SIWA memory profile."
                        : "ELF memory-map validation failed. "
                                + issues.size()
                                + " memory-layout issue(s) were found.";

        return new ValidationResult(
                true,
                success,
                readelf,
                nm,
                elfFile,
                Collections.unmodifiableList(
                        new ArrayList<>(
                                headerCommand)),
                Collections.unmodifiableList(
                        new ArrayList<>(
                                sectionsCommand)),
                Collections.unmodifiableList(
                        new ArrayList<>(
                                symbolsCommand)),
                entryPoint,
                allocatedSections,
                validAllocatedSections,
                Collections.unmodifiableList(
                        new ArrayList<>(
                                sections)),
                Collections.unmodifiableMap(
                        new LinkedHashMap<>(
                                symbols)),
                Collections.unmodifiableList(
                        new ArrayList<>(
                                issues)),
                message,
                headerOutput,
                sectionsOutput,
                symbolsOutput);
    }

    // =========================================================
    // VALIDACIÓN DE SECCIONES
    // =========================================================

    private static boolean validateAllocatedSection(
            ElfSection section,
            SiwaMemoryRegion instructionRegion,
            SiwaMemoryRegion dataRegion,
            List<MemoryIssue> issues) {

        /*
         * Las secciones asignadas ejecutables pertenecen a INSTRUCTION_LOCAL.
         *
         * Las secciones asignadas no ejecutables pertenecen a DATA_LOCAL.
         *
         * Esto incluye:
         *
         * .rodata
         * .data
         * .sdata
         * .bss
         * .sbss
         */
        SiwaMemoryRegion expectedRegion =
                section.isExecutable()
                        ? instructionRegion
                        : dataRegion;

        if (expectedRegion == null) {

            return false;
        }

        long start =
                section.address();

        if (section.size() == 0L) {

            if (!containsAddressOrEndBoundary(
                    expectedRegion,
                    start)) {

                issues.add(
                        new MemoryIssue(
                                Severity.ERROR,
                                "SECTION",
                                section.name(),
                                start,
                                null,
                                "Zero-length allocated section is "
                                        + "positioned outside its expected "
                                        + "SIWA memory region "
                                        + expectedRegion.getRegionType()
                                        + "."));

                return false;
            }

            return true;
        }

        long end;

        try {

            end =
                    Math.addExact(
                            start,
                            section.size() - 1L);

        } catch (ArithmeticException exception) {

            issues.add(
                    new MemoryIssue(
                            Severity.ERROR,
                            "SECTION",
                            section.name(),
                            start,
                            null,
                            "Section address range overflowed."));

            return false;
        }

        if (!containsRange(
                expectedRegion,
                start,
                end)) {

            issues.add(
                    new MemoryIssue(
                            Severity.ERROR,
                            "SECTION",
                            section.name(),
                            start,
                            end,
                            "Allocated section is outside or crosses "
                                    + "its expected SIWA region "
                                    + expectedRegion.getRegionType()
                                    + "."));

            return false;
        }

        /*
         * Las secciones ejecutables nunca deben ser escribibles.
         */
        if (section.isExecutable()
                && section.isWritable()) {

            issues.add(
                    new MemoryIssue(
                            Severity.ERROR,
                            "SECTION",
                            section.name(),
                            start,
                            end,
                            "Executable ELF section is also writable."));

            return false;
        }

        return true;
    }

    // =========================================================
    // VALIDACIÓN DE PILA
    // =========================================================

    private static void validateStack(
            Map<String, ElfSymbol> symbols,
            SiwaMemoryRegion dataRegion,
            List<MemoryIssue> issues) {

        if (dataRegion == null) {

            return;
        }

        ElfSymbol stackTop =
                symbols.get(
                        "__stack_top");

        ElfSymbol stackLimit =
                symbols.get(
                        "__stack_limit");

        ElfSymbol stackSize =
                symbols.get(
                        "__stack_size");

        long expectedStackTop =
                dataRegion
                        .getDeclaredEnd()
                        + 1L;

        if (stackTop == null) {

            issues.add(
                    new MemoryIssue(
                            Severity.ERROR,
                            "SYMBOL",
                            "__stack_top",
                            null,
                            expectedStackTop,
                            "The final ELF does not define "
                                    + "__stack_top."));

        } else {

            if (stackTop.address()
                    != expectedStackTop) {

                issues.add(
                        new MemoryIssue(
                                Severity.ERROR,
                                "SYMBOL",
                                "__stack_top",
                                stackTop.address(),
                                expectedStackTop,
                                "__stack_top does not match the "
                                        + "upper DATA boundary + 1."));
            }

            /*
             * Alineamiento de pila requerido por la ABI RISC-V ILP32.
             */
            if ((stackTop.address() & 0xFL) != 0L) {

                issues.add(
                        new MemoryIssue(
                                Severity.ERROR,
                                "SYMBOL",
                                "__stack_top",
                                stackTop.address(),
                                null,
                                "__stack_top is not aligned to "
                                        + "16 bytes."));
            }
        }

        if (stackLimit == null) {

            issues.add(
                    new MemoryIssue(
                            Severity.ERROR,
                            "SYMBOL",
                            "__stack_limit",
                            null,
                            null,
                            "The final ELF does not define "
                                    + "__stack_limit."));

        } else if (!containsAddress(
                dataRegion,
                stackLimit.address())) {

            issues.add(
                    new MemoryIssue(
                            Severity.ERROR,
                            "SYMBOL",
                            "__stack_limit",
                            stackLimit.address(),
                            null,
                            "__stack_limit is outside DATA_LOCAL."));
        }

        /*
         * Verifica la relación:
         *
         * stack_limit = stack_top - stack_size
         */
        if (stackTop != null
                && stackLimit != null
                && stackSize != null) {

            long expectedLimit =
                    stackTop.address()
                            - stackSize.address();

            if (stackLimit.address()
                    != expectedLimit) {

                issues.add(
                        new MemoryIssue(
                                Severity.ERROR,
                                "STACK",
                                "__stack_limit",
                                stackLimit.address(),
                                expectedLimit,
                                "__stack_limit does not match "
                                        + "__stack_top - __stack_size."));
            }
        }
    }

    // =========================================================
    // COLISIÓN DATOS ESTÁTICOS / PILA
    // =========================================================

    private static void validateStaticDataVsStack(
            Map<String, ElfSymbol> symbols,
            List<MemoryIssue> issues) {

        ElfSymbol bssEnd =
                symbols.get(
                        "__bss_end");

        ElfSymbol stackLimit =
                symbols.get(
                        "__stack_limit");

        if (bssEnd == null
                || stackLimit == null) {

            return;
        }

        if (bssEnd.address()
                > stackLimit.address()) {

            issues.add(
                    new MemoryIssue(
                            Severity.ERROR,
                            "STACK",
                            ".bss / stack",
                            bssEnd.address(),
                            stackLimit.address(),
                            "Static data collides with the reserved "
                                    + "SIWA stack area."));
        }
    }

    // =========================================================
    // ARQUITECTURA
    // =========================================================

    private static SiwaMemoryRegion findRegion(
            RegionType regionType) {

        return SiwaArchitecture
                .getInstance()
                .getMemoryRegions()
                .stream()
                .filter(
                        region ->
                                region.getRegionType()
                                        == regionType)
                .findFirst()
                .orElse(
                        null);
    }

    private static boolean containsAddress(
            SiwaMemoryRegion region,
            long address) {

        return address
                >= region.getStartAddress()
                && address
                        <= region.getDeclaredEnd();
    }

    /**
     * Las secciones de longitud cero se permiten exactamente en el límite posterior al final, ya que no ocupan ningún byte.
     */
    private static boolean containsAddressOrEndBoundary(
            SiwaMemoryRegion region,
            long address) {

        long onePastEnd =
                region.getDeclaredEnd()
                        + 1L;

        return address
                >= region.getStartAddress()
                && address
                        <= onePastEnd;
    }

    private static boolean containsRange(
            SiwaMemoryRegion region,
            long start,
            long end) {

        return start
                >= region.getStartAddress()
                && end
                        <= region.getDeclaredEnd()
                && end >= start;
    }

    // =========================================================
    // ANÁLISIS SINTÁCTICO
    // =========================================================

    private static Long parseEntryPoint(
            String output) {

        Matcher matcher =
                ENTRY_POINT_PATTERN.matcher(
                        output);

        if (!matcher.find()) {

            return null;
        }

        return parseHex(
                matcher.group(
                        1));
    }

    private static List<ElfSection> parseSections(
            String output) {

        List<ElfSection> sections =
                new ArrayList<>();

        for (String line
                : output.split(
                        "\\R",
                        -1)) {

            Matcher matcher =
                    SECTION_PATTERN.matcher(
                            line);

            if (!matcher.matches()) {

                continue;
            }

            try {

                int index =
                        Integer.parseInt(
                                matcher.group(
                                        1));

                String name =
                        matcher.group(
                                2);

                String type =
                        matcher.group(
                                3);

                long address =
                        Long.parseUnsignedLong(
                                matcher.group(
                                        4),
                                16);

                long fileOffset =
                        Long.parseUnsignedLong(
                                matcher.group(
                                        5),
                                16);

                long size =
                        Long.parseUnsignedLong(
                                matcher.group(
                                        6),
                                16);

                long entrySize =
                        Long.parseUnsignedLong(
                                matcher.group(
                                        7),
                                16);

                String flags =
                        matcher.group(
                                8);

                int link =
                        Integer.parseInt(
                                matcher.group(
                                        9));

                int info =
                        Integer.parseInt(
                                matcher.group(
                                        10));

                long alignment =
                        Long.parseUnsignedLong(
                                matcher.group(
                                        11));

                sections.add(
                        new ElfSection(
                                index,
                                name,
                                type,
                                address,
                                fileOffset,
                                size,
                                entrySize,
                                flags,
                                link,
                                info,
                                alignment));

            } catch (NumberFormatException exception) {

                /*
                 * Ignora líneas malformadas de readelf en lugar de inventar metadatos de sección.
                 */
            }
        }

        return sections;
    }

    private static Map<String, ElfSymbol> parseSymbols(
            String output) {

        Map<String, ElfSymbol> symbols =
                new LinkedHashMap<>();

        for (String line
                : output.split(
                        "\\R",
                        -1)) {

            Matcher matcher =
                    SYMBOL_PATTERN.matcher(
                            line);

            if (!matcher.matches()) {

                continue;
            }

            try {

                long address =
                        Long.parseUnsignedLong(
                                matcher.group(
                                        1),
                                16);

                String type =
                        matcher.group(
                                2);

                String name =
                        matcher.group(
                                3);

                symbols.put(
                        name,
                        new ElfSymbol(
                                name,
                                address,
                                type));

            } catch (NumberFormatException exception) {

                /*
                 * Ignora líneas malformadas de la salida de nm.
                 */
            }
        }

        return symbols;
    }

    private static Long parseHex(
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
    // RESOLUCIÓN DE HERRAMIENTAS
    // =========================================================

    private static Path resolveSiblingTool(
            Path compiler,
            String toolName) {

        if (compiler == null
                || compiler.getFileName() == null) {

            return null;
        }

        String compilerName =
                compiler
                        .getFileName()
                        .toString();

        String suffix;

        if (compilerName.endsWith(
                "gcc.exe")) {

            suffix =
                    ".exe";

            compilerName =
                    compilerName.substring(
                            0,
                            compilerName.length() - 7);

        } else if (compilerName.endsWith(
                "gcc")) {

            suffix =
                    "";

            compilerName =
                    compilerName.substring(
                            0,
                            compilerName.length() - 3);

        } else {

            return null;
        }

        String executableName =
                compilerName
                        + toolName
                        + suffix;

        Path parent =
                compiler
                        .toAbsolutePath()
                        .normalize()
                        .getParent();

        if (parent != null) {

            Path sibling =
                    parent.resolve(
                            executableName);

            if (Files.isRegularFile(
                    sibling)) {

                return sibling;
            }
        }

        /*
         * Como alternativa, utiliza el PATH del sistema operativo.
         */
        return Path.of(
                executableName);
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
                    "Unable to start external ELF tool: "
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

            return new ProcessExecutionResult(
                    -1,
                    appendMessage(
                            getProcessOutput(
                                    outputFuture),
                            "ELF inspection command timed out."));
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

                                return "Unable to read ELF tool output: "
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

            return "ELF tool output reading was interrupted.";

        } catch (ExecutionException
                | TimeoutException exception) {

            return "Unable to retrieve ELF tool output.";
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
    // UTILIDADES PARA FALLOS
    // =========================================================

    private static ValidationResult failureNotExecuted(
            Path elfFile,
            String message) {

        return new ValidationResult(
                false,
                false,
                null,
                null,
                elfFile,
                List.of(),
                List.of(),
                List.of(),
                null,
                0,
                0,
                List.of(),
                Map.of(),
                List.of(),
                message,
                "",
                "",
                "");
    }

    private static ValidationResult failureExecuted(
            Path readelf,
            Path nm,
            Path elfFile,
            List<String> headerCommand,
            List<String> sectionsCommand,
            List<String> symbolsCommand,
            String rawOutput,
            String message) {

        return new ValidationResult(
                true,
                false,
                readelf,
                nm,
                elfFile,
                headerCommand == null
                        ? List.of()
                        : List.copyOf(
                                headerCommand),
                sectionsCommand == null
                        ? List.of()
                        : List.copyOf(
                                sectionsCommand),
                symbolsCommand == null
                        ? List.of()
                        : List.copyOf(
                                symbolsCommand),
                null,
                0,
                0,
                List.of(),
                Map.of(),
                List.of(
                        new MemoryIssue(
                                Severity.ERROR,
                                "TOOL",
                                "ELF inspection",
                                null,
                                null,
                                message)),
                message,
                rawOutput,
                "",
                "");
    }

    // =========================================================
    // RESULTADOS
    // =========================================================

    public enum Severity {

        INFO,
        WARNING,
        ERROR
    }

    /**
     * Representa una sección ELF obtenida mediante readelf -SW.
     */
    public record ElfSection(
            int index,
            String name,
            String type,
            long address,
            long fileOffset,
            long size,
            long entrySize,
            String flags,
            int link,
            int info,
            long alignment) {

        public boolean isAllocated() {

            return flags != null
                    && flags.contains(
                            "A");
        }

        public boolean isExecutable() {

            return flags != null
                    && flags.contains(
                            "X");
        }

        public boolean isWritable() {

            return flags != null
                    && flags.contains(
                            "W");
        }

        public long endAddress() {

            if (size == 0L) {

                return address;
            }

            return address
                    + size
                    - 1L;
        }

        public String formattedStart() {

            return formatAddress(
                    address);
        }

        public String formattedEnd() {

            return formatAddress(
                    endAddress());
        }
    }

    /**
     * Representa un símbolo obtenido mediante nm.
     */
    public record ElfSymbol(
            String name,
            long address,
            String type) {

        public String formattedAddress() {

            return formatAddress(
                    address);
        }
    }

    /**
     * Representa un problema detectado en la distribución de memoria.
     */
    public record MemoryIssue(
            Severity severity,
            String category,
            String element,
            Long actualAddress,
            Long expectedAddress,
            String message) {

        public String formattedActualAddress() {

            return actualAddress == null
                    ? "-"
                    : formatAddress(
                            actualAddress);
        }

        public String formattedExpectedAddress() {

            return expectedAddress == null
                    ? "-"
                    : formatAddress(
                            expectedAddress);
        }
    }

    /**
     * Resultado completo de la validación de memoria de SIWA posterior al enlazado.
     */
    public record ValidationResult(
            boolean executed,
            boolean success,
            Path readelf,
            Path nm,
            Path elfFile,
            List<String> headerCommand,
            List<String> sectionsCommand,
            List<String> symbolsCommand,
            Long entryPoint,
            int allocatedSections,
            int validAllocatedSections,
            List<ElfSection> sections,
            Map<String, ElfSymbol> symbols,
            List<MemoryIssue> issues,
            String message,
            String headerOutput,
            String sectionsOutput,
            String symbolsOutput) {

        public int issueCount() {

            return issues.size();
        }

        public int errorCount() {

            return (int) issues
                    .stream()
                    .filter(
                            issue ->
                                    issue.severity()
                                            == Severity.ERROR)
                    .count();
        }

        public String formattedEntryPoint() {

            return entryPoint == null
                    ? "-"
                    : formatAddress(
                            entryPoint);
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

    private static String formatAddress(
            long address) {

        return String.format(
                "0x%08X",
                address);
    }
}