/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.toolchain;

import java.io.IOException;
import java.io.InputStream;

import java.nio.charset.StandardCharsets;

import java.nio.file.Files;
import java.nio.file.Path;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import java.time.Instant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;

import cr.ac.tec.siwa.eclipse.execution
        .SiwaExecutableArtifacts;

import cr.ac.tec.siwa.eclipse.execution
        .SiwaHexFormat;

import cr.ac.tec.siwa.eclipse.model
        .SiwaArchitectureProfile;

/**
 * Genera artefactos ejecutables independientes del backend a partir del
 * ELF autoritativo de SIWA.
 *
 * Artefacto autoritativo:
 *
 * program.elf
 *
 * Artefactos derivados:
 *
 * program.bin
 * program.lst
 * program.map
 * manifest.json
 *
 * IMPORTANTE:
 *
 * La representación hexadecimal específica de VCS no se genera aquí;
 * su producción corresponde al flujo que conoce el formato VCS requerido.
 */
public final class SiwaExecutableArtifactGenerator {

    /**
     * Tiempo máximo permitido para los comandos externos de binutils.
     */
    private static final long COMMAND_TIMEOUT_SECONDS =
            30;

    /**
     * Nombres canónicos de los artefactos derivados que acompañan
     * al program.elf autoritativo.
     */
    private static final String BIN_FILE_NAME =
            "program.bin";

    private static final String LISTING_FILE_NAME =
            "program.lst";

    private static final String MANIFEST_FILE_NAME =
            "manifest.json";

    private SiwaExecutableArtifactGenerator() {
        // Clase utilitaria; no debe instanciarse.
    }

    // =========================================================
    // GENERACIÓN
    // =========================================================

    /**
     * Genera los artefactos ejecutables comunes después de una construcción
     * exitosa del ELF de SIWA.
     *
     * @param projectName nombre del proyecto de Eclipse
     * @param compiler ejecutable RISC-V GCC configurado
     * @param elfFile program.elf autoritativo
     * @param mapFile program.map opcional
     * @return resultado de generación de artefactos
     */
    public static ArtifactGenerationResult generate(
            String projectName,
            Path compiler,
            Path elfFile,
            Path mapFile)
            throws InterruptedException {

        if (projectName == null
                || projectName.isBlank()) {

            return failure(
                    "SIWA executable artifact generation "
                            + "requires a project name.");
        }

        if (compiler == null) {

            return failure(
                    "The configured RISC-V GCC executable "
                            + "is unavailable.");
        }

        if (elfFile == null) {

            return failure(
                    "The authoritative SIWA ELF path "
                            + "is unavailable.");
        }

        Path normalizedElf =
                elfFile
                        .toAbsolutePath()
                        .normalize();

        if (!Files.isRegularFile(
                normalizedElf)) {

            return failure(
                    "The authoritative SIWA ELF does not "
                            + "exist: "
                            + normalizedElf);
        }

        Path buildDirectory =
                normalizedElf.getParent();

        if (buildDirectory == null) {

            return failure(
                    "Unable to determine the SIWA build "
                            + "directory.");
        }

        Path binFile =
                buildDirectory
                        .resolve(
                                BIN_FILE_NAME)
                        .toAbsolutePath()
                        .normalize();

        Path listingFile =
                buildDirectory
                        .resolve(
                                LISTING_FILE_NAME)
                        .toAbsolutePath()
                        .normalize();

        Path manifestFile =
                buildDirectory
                        .resolve(
                                MANIFEST_FILE_NAME)
                        .toAbsolutePath()
                        .normalize();

        /*
         * Elimina artefactos derivados obsoletos para evitar confundirlos con los correspondientes al ELF actual.
         */
        try {

            Files.deleteIfExists(
                    binFile);

            Files.deleteIfExists(
                    listingFile);

            Files.deleteIfExists(
                    manifestFile);

        } catch (IOException exception) {

            return failure(
                    "Unable to remove stale SIWA executable "
                            + "artifacts: "
                            + exception.getMessage());
        }

        Path objcopy;

        Path objdump;

        try {

            objcopy =
                    deriveSiblingTool(
                            compiler,
                            "objcopy");

            objdump =
                    deriveSiblingTool(
                            compiler,
                            "objdump");

        } catch (IOException exception) {

            return failure(
                    exception.getMessage());
        }

        // =====================================================
        // program.bin
        // =====================================================

        List<String> binaryCommand =
                List.of(
                        objcopy.toString(),
                        "-O",
                        "binary",
                        normalizedElf.toString(),
                        binFile.toString());

        CommandExecutionResult binaryExecution;

        try {

            binaryExecution =
                    executeCommand(
                            binaryCommand,
                            buildDirectory);

        } catch (IOException exception) {

            return new ArtifactGenerationResult(
                    true,
                    false,
                    null,
                    objcopy,
                    objdump,
                    new ToolGenerationResult(
                            true,
                            false,
                            objcopy,
                            binaryCommand,
                            -1,
                            exception.getMessage()),
                    null,
                    "Unable to execute objcopy.");
        }

        boolean binGenerated =
                binaryExecution.exitCode() == 0
                        && Files.isRegularFile(
                                binFile);

        ToolGenerationResult binaryResult =
                new ToolGenerationResult(
                        true,
                        binGenerated,
                        objcopy,
                        binaryCommand,
                        binaryExecution.exitCode(),
                        normalizeToolOutput(
                                binaryExecution.output(),
                                binGenerated
                                        ? "program.bin generated successfully."
                                        : "program.bin generation failed."));

        if (!binGenerated) {

            return new ArtifactGenerationResult(
                    true,
                    false,
                    buildPartialArtifacts(
                            normalizedElf,
                            null,
                            mapFile,
                            null,
                            null),
                    objcopy,
                    objdump,
                    binaryResult,
                    null,
                    "Unable to generate program.bin "
                            + "from the authoritative ELF.");
        }

        // =====================================================
        // program.lst
        // =====================================================

        List<String> listingCommand =
                List.of(
                        objdump.toString(),
                        "-d",
                        "-S",
                        "-M",
                        "no-aliases",
                        normalizedElf.toString());

        CommandExecutionResult listingExecution;

        try {

            listingExecution =
                    executeCommand(
                            listingCommand,
                            buildDirectory);

        } catch (IOException exception) {

            return new ArtifactGenerationResult(
                    true,
                    false,
                    buildPartialArtifacts(
                            normalizedElf,
                            binFile,
                            mapFile,
                            null,
                            null),
                    objcopy,
                    objdump,
                    binaryResult,
                    new ToolGenerationResult(
                            true,
                            false,
                            objdump,
                            listingCommand,
                            -1,
                            exception.getMessage()),
                    "Unable to execute objdump.");
        }

        boolean listingCommandSucceeded =
                listingExecution.exitCode() == 0;

        if (listingCommandSucceeded) {

            try {

                Files.writeString(
                        listingFile,
                        listingExecution.output(),
                        StandardCharsets.UTF_8);

            } catch (IOException exception) {

                return new ArtifactGenerationResult(
                        true,
                        false,
                        buildPartialArtifacts(
                                normalizedElf,
                                binFile,
                                mapFile,
                                null,
                                null),
                        objcopy,
                        objdump,
                        binaryResult,
                        new ToolGenerationResult(
                                true,
                                false,
                                objdump,
                                listingCommand,
                                listingExecution.exitCode(),
                                "objdump completed, but program.lst "
                                        + "could not be written: "
                                        + exception.getMessage()),
                        "Unable to write program.lst.");
            }
        }

        boolean listingGenerated =
                listingCommandSucceeded
                        && Files.isRegularFile(
                                listingFile);

        ToolGenerationResult listingResult =
                new ToolGenerationResult(
                        true,
                        listingGenerated,
                        objdump,
                        listingCommand,
                        listingExecution.exitCode(),
                        listingGenerated
                                ? "program.lst generated successfully."
                                : normalizeToolOutput(
                                        listingExecution.output(),
                                        "program.lst generation failed."));

        if (!listingGenerated) {

            return new ArtifactGenerationResult(
                    true,
                    false,
                    buildPartialArtifacts(
                            normalizedElf,
                            binFile,
                            mapFile,
                            null,
                            null),
                    objcopy,
                    objdump,
                    binaryResult,
                    listingResult,
                    "Unable to generate program.lst "
                            + "from the authoritative ELF.");
        }

        // =====================================================
        // manifest.json
        // =====================================================

        SiwaExecutableArtifacts artifactsWithoutManifest =
                buildPartialArtifacts(
                        normalizedElf,
                        binFile,
                        mapFile,
                        listingFile,
                        null);

        try {

            writeManifest(
                    projectName,
                    compiler,
                    objcopy,
                    objdump,
                    artifactsWithoutManifest,
                    manifestFile);

        } catch (IOException exception) {

            return new ArtifactGenerationResult(
                    true,
                    false,
                    artifactsWithoutManifest,
                    objcopy,
                    objdump,
                    binaryResult,
                    listingResult,
                    "Unable to generate manifest.json: "
                            + exception.getMessage());
        }

        if (!Files.isRegularFile(
                manifestFile)) {

            return new ArtifactGenerationResult(
                    true,
                    false,
                    artifactsWithoutManifest,
                    objcopy,
                    objdump,
                    binaryResult,
                    listingResult,
                    "manifest.json was not generated.");
        }

        SiwaExecutableArtifacts artifacts =
                SiwaExecutableArtifacts
                        .builder(
                                normalizedElf)
                        .binFile(
                                binFile)
                        .hexFile(
                                null,
                                SiwaHexFormat.NONE)
                        .mapFile(
                                existingOrNull(
                                        mapFile))
                        .listingFile(
                                listingFile)
                        .manifestFile(
                                manifestFile)
                        .build();

        return new ArtifactGenerationResult(
                true,
                true,
                artifacts,
                objcopy,
                objdump,
                binaryResult,
                listingResult,
                "SIWA executable artifacts generated "
                        + "successfully from program.elf.");
    }

    // =========================================================
    // MANIFIESTO
    // =========================================================

    private static void writeManifest(
            String projectName,
            Path compiler,
            Path objcopy,
            Path objdump,
            SiwaExecutableArtifacts artifacts,
            Path manifestFile)
            throws IOException {

        SiwaArchitecture architecture =
                SiwaArchitecture
                        .getInstance();

        SiwaArchitectureProfile profile =
                architecture
                        .getProfile();

        String gccMarch =
                "";

        if (profile != null
                && profile.getIsa() != null
                && profile
                        .getIsa()
                        .getGccMarch() != null) {

            gccMarch =
                    profile
                            .getIsa()
                            .getGccMarch();
        }

        String abi =
                profile == null
                        || profile.getAbi() == null
                                ? ""
                                : profile.getAbi();

        String endianness =
                profile == null
                        || profile.getEndianness() == null
                                ? ""
                                : profile
                                        .getEndianness()
                                        .name();

        int xlen =
                profile == null
                        ? 0
                        : profile.getXlen();

        StringBuilder json =
                new StringBuilder();

        json.append("{\n");

        appendJsonString(
                json,
                1,
                "schema",
                "siwa-executable-artifacts");

        appendJsonNumber(
                json,
                1,
                "schemaVersion",
                1);

        appendJsonString(
                json,
                1,
                "authoritativeArtifact",
                "ELF");

        appendJsonString(
                json,
                1,
                "project",
                projectName);

        appendJsonString(
                json,
                1,
                "generatedAt",
                Instant.now().toString());

        json.append("  \"architecture\": {\n");

        appendJsonNumber(
                json,
                2,
                "xlen",
                xlen);

        appendJsonString(
                json,
                2,
                "endianness",
                endianness);

        appendJsonString(
                json,
                2,
                "abi",
                abi);

        appendJsonString(
                json,
                2,
                "gccMarch",
                gccMarch);

        appendJsonNumberLast(
                json,
                2,
                "hardwareInstructionCount",
                architecture
                        .getInstructions()
                        .size());

        json.append("  },\n");

        json.append("  \"toolchain\": {\n");

        appendJsonString(
                json,
                2,
                "gcc",
                compiler
                        .toAbsolutePath()
                        .normalize()
                        .toString());

        appendJsonString(
                json,
                2,
                "objcopy",
                objcopy
                        .toAbsolutePath()
                        .normalize()
                        .toString());

        appendJsonStringLast(
                json,
                2,
                "objdump",
                objdump
                        .toAbsolutePath()
                        .normalize()
                        .toString());

        json.append("  },\n");

        json.append("  \"artifacts\": {\n");

        appendArtifact(
                json,
                2,
                "elf",
                artifacts.getElfFile(),
                true);

        appendArtifact(
                json,
                2,
                "bin",
                artifacts.getBinFile(),
                true);

        appendArtifact(
                json,
                2,
                "map",
                artifacts.getMapFile(),
                true);

        appendArtifact(
                json,
                2,
                "listing",
                artifacts.getListingFile(),
                true);

        /*
         * El HEX específico de VCS no se genera en este componente.
         */
        json.append("    \"hex\": {\n");
        json.append("      \"present\": false,\n");
        json.append("      \"format\": \"NONE\",\n");
        json.append(
                "      \"reason\": "
                        + "\"VCS SIWA hexadecimal format "
                        + "has not yet been confirmed.\"\n");
        json.append("    }\n");

        json.append("  }\n");

        json.append("}\n");

        Files.writeString(
                manifestFile,
                json.toString(),
                StandardCharsets.UTF_8);
    }

    private static void appendArtifact(
            StringBuilder json,
            int indent,
            String name,
            Path path,
            boolean comma)
            throws IOException {

        String prefix =
                "  ".repeat(
                        indent);

        json.append(
                prefix)
                .append("\"")
                .append(
                        escapeJson(
                                name))
                .append("\": ");

        if (path == null
                || !Files.isRegularFile(
                        path)) {

            json.append("null");

            if (comma) {

                json.append(",");
            }

            json.append("\n");

            return;
        }

        json.append("{\n");

        String nestedPrefix =
                "  ".repeat(
                        indent + 1);

        json.append(
                nestedPrefix)
                .append("\"file\": \"")
                .append(
                        escapeJson(
                                path
                                        .getFileName()
                                        .toString()))
                .append("\",\n");

        json.append(
                nestedPrefix)
                .append("\"sizeBytes\": ")
                .append(
                        Files.size(
                                path))
                .append(",\n");

        json.append(
                nestedPrefix)
                .append("\"sha256\": \"")
                .append(
                        sha256(
                                path))
                .append("\"\n");

        json.append(
                prefix)
                .append("}");

        if (comma) {

            json.append(",");
        }

        json.append("\n");
    }

    // =========================================================
    // MODELO DE ARTEFACTOS
    // =========================================================

    private static SiwaExecutableArtifacts buildPartialArtifacts(
            Path elfFile,
            Path binFile,
            Path mapFile,
            Path listingFile,
            Path manifestFile) {

        return SiwaExecutableArtifacts
                .builder(
                        elfFile)
                .binFile(
                        existingOrNull(
                                binFile))
                .hexFile(
                        null,
                        SiwaHexFormat.NONE)
                .mapFile(
                        existingOrNull(
                                mapFile))
                .listingFile(
                        existingOrNull(
                                listingFile))
                .manifestFile(
                        existingOrNull(
                                manifestFile))
                .build();
    }

    private static Path existingOrNull(
            Path path) {

        if (path == null) {

            return null;
        }

        Path normalized =
                path
                        .toAbsolutePath()
                        .normalize();

        return Files.isRegularFile(
                normalized)
                        ? normalized
                        : null;
    }

    // =========================================================
    // BINUTILS
    // =========================================================

    /**
     * Deriva un ejecutable hermano de GNU binutils a partir de la ruta del GCC configurado.
     *
     * Ejemplo:
     *
     * riscv64-unknown-elf-gcc
     * ->
     * riscv64-unknown-elf-objcopy
     */
    private static Path deriveSiblingTool(
            Path compiler,
            String tool)
            throws IOException {

        Path normalizedCompiler =
                compiler
                        .toAbsolutePath()
                        .normalize();

        Path fileNamePath =
                normalizedCompiler
                        .getFileName();

        if (fileNamePath == null) {

            throw new IOException(
                    "Unable to derive GNU "
                            + tool
                            + " from compiler path: "
                            + normalizedCompiler);
        }

        String compilerName =
                fileNamePath.toString();

        int gccIndex =
                compilerName.lastIndexOf(
                        "gcc");

        if (gccIndex < 0) {

            throw new IOException(
                    "Configured compiler filename does "
                            + "not contain 'gcc': "
                            + compilerName);
        }

        String toolName =
                compilerName.substring(
                        0,
                        gccIndex)
                        + tool
                        + compilerName.substring(
                                gccIndex
                                        + "gcc".length());

        Path candidate =
                normalizedCompiler
                        .resolveSibling(
                                toolName)
                        .toAbsolutePath()
                        .normalize();

        if (!Files.isRegularFile(
                candidate)
                || !Files.isExecutable(
                        candidate)) {

            throw new IOException(
                    "Required GNU tool is unavailable: "
                            + candidate);
        }

        return candidate;
    }

    // =========================================================
    // EJECUCIÓN DE PROCESOS
    // =========================================================

    private static CommandExecutionResult executeCommand(
            List<String> command,
            Path workingDirectory)
            throws IOException,
            InterruptedException {

        ProcessBuilder builder =
                new ProcessBuilder(
                        command);

        builder.redirectErrorStream(
                true);

        if (workingDirectory != null) {

            builder.directory(
                    workingDirectory
                            .toFile());
        }

        Process process =
                builder.start();

        String output;

        try (
            InputStream input =
                    process.getInputStream()
        ) {

            /*
             * objcopy normalmente produce poca o ninguna salida.
             *
             * objdump emite el listado completo por stdout; esa salida se conserva y
             * posteriormente se escribe en program.lst.
             */
            output =
                    new String(
                            input.readAllBytes(),
                            StandardCharsets.UTF_8);
        }

        boolean finished =
                process.waitFor(
                        COMMAND_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS);

        if (!finished) {

            process.destroyForcibly();

            process.waitFor();

            return new CommandExecutionResult(
                    -1,
                    appendMessage(
                            output,
                            "Command timed out after "
                                    + COMMAND_TIMEOUT_SECONDS
                                    + " seconds."));
        }

        return new CommandExecutionResult(
                process.exitValue(),
                output);
    }

    // =========================================================
    // CÁLCULO DE HASH
    // =========================================================

    private static String sha256(
            Path file)
            throws IOException {

        MessageDigest digest;

        try {

            digest =
                    MessageDigest.getInstance(
                            "SHA-256");

        } catch (NoSuchAlgorithmException exception) {

            throw new IOException(
                    "SHA-256 is unavailable.",
                    exception);
        }

        try (
            InputStream input =
                    Files.newInputStream(
                            file)
        ) {

            byte[] buffer =
                    new byte[8192];

            int read;

            while ((read =
                    input.read(
                            buffer)) >= 0) {

                if (read > 0) {

                    digest.update(
                            buffer,
                            0,
                            read);
                }
            }
        }

        return HexFormat
                .of()
                .formatHex(
                        digest.digest());
    }

    // =========================================================
    // JSON
    // =========================================================

    private static void appendJsonString(
            StringBuilder builder,
            int indent,
            String key,
            String value) {

        builder.append(
                "  ".repeat(
                        indent))
                .append("\"")
                .append(
                        escapeJson(
                                key))
                .append("\": \"")
                .append(
                        escapeJson(
                                value))
                .append("\",\n");
    }

    private static void appendJsonStringLast(
            StringBuilder builder,
            int indent,
            String key,
            String value) {

        builder.append(
                "  ".repeat(
                        indent))
                .append("\"")
                .append(
                        escapeJson(
                                key))
                .append("\": \"")
                .append(
                        escapeJson(
                                value))
                .append("\"\n");
    }

    private static void appendJsonNumber(
            StringBuilder builder,
            int indent,
            String key,
            long value) {

        builder.append(
                "  ".repeat(
                        indent))
                .append("\"")
                .append(
                        escapeJson(
                                key))
                .append("\": ")
                .append(
                        value)
                .append(",\n");
    }

    private static void appendJsonNumberLast(
            StringBuilder builder,
            int indent,
            String key,
            long value) {

        builder.append(
                "  ".repeat(
                        indent))
                .append("\"")
                .append(
                        escapeJson(
                                key))
                .append("\": ")
                .append(
                        value)
                .append("\n");
    }

    private static String escapeJson(
            String value) {

        if (value == null) {

            return "";
        }

        StringBuilder escaped =
                new StringBuilder();

        for (int index = 0;
                index < value.length();
                index++) {

            char character =
                    value.charAt(
                            index);

            switch (character) {

                case '"' ->
                        escaped.append(
                                "\\\"");

                case '\\' ->
                        escaped.append(
                                "\\\\");

                case '\b' ->
                        escaped.append(
                                "\\b");

                case '\f' ->
                        escaped.append(
                                "\\f");

                case '\n' ->
                        escaped.append(
                                "\\n");

                case '\r' ->
                        escaped.append(
                                "\\r");

                case '\t' ->
                        escaped.append(
                                "\\t");

                default -> {

                    if (character < 0x20) {

                        escaped.append(
                                String.format(
                                        "\\u%04x",
                                        (int) character));

                    } else {

                        escaped.append(
                                character);
                    }
                }
            }
        }

        return escaped.toString();
    }

    // =========================================================
    // SALIDA
    // =========================================================

    private static String normalizeToolOutput(
            String output,
            String fallback) {

        if (output == null
                || output.isBlank()) {

            return fallback;
        }

        return output.trim();
    }

    private static String appendMessage(
            String original,
            String message) {

        if (original == null
                || original.isBlank()) {

            return message == null
                    ? ""
                    : message;
        }

        if (message == null
                || message.isBlank()) {

            return original;
        }

        return original
                + System.lineSeparator()
                + message;
    }

    private static ArtifactGenerationResult failure(
            String message) {

        return new ArtifactGenerationResult(
                false,
                false,
                null,
                null,
                null,
                null,
                null,
                message);
    }

    // =========================================================
    // RESULTADOS
    // =========================================================

    private record CommandExecutionResult(
            int exitCode,
            String output) {

        private CommandExecutionResult {

            output =
                    output == null
                            ? ""
                            : output;
        }
    }

    public record ToolGenerationResult(
            boolean executed,
            boolean success,
            Path tool,
            List<String> command,
            int exitCode,
            String output) {

        public ToolGenerationResult {

            command =
                    command == null
                            ? List.of()
                            : Collections.unmodifiableList(
                                    new ArrayList<>(
                                            command));

            output =
                    output == null
                            ? ""
                            : output;
        }
    }

    public record ArtifactGenerationResult(
            boolean executed,
            boolean success,
            SiwaExecutableArtifacts artifacts,
            Path objcopy,
            Path objdump,
            ToolGenerationResult binaryResult,
            ToolGenerationResult listingResult,
            String message) {

        public ArtifactGenerationResult {

            message =
                    message == null
                            ? ""
                            : message;
        }
    }
}