/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.vcs;

import java.io.IOException;
import java.io.InputStream;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IProject;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/**
 * Creates a manually transferable package for the
 * SIWA VCS/RTL reference environment.
 *
 * This class does not launch VCS, use SSH or export
 * private RTL/Verification sources.
 */
public final class SiwaVcsPackageExporter {

    public static final int SCHEMA_VERSION =
            1;

    public static final String REQUEST_SCHEMA =
            "siwa-vcs-request";

    public static final String RESULT_SCHEMA =
            "siwa-vcs-result";

    private static final DateTimeFormatter EXECUTION_ID_FORMAT =
            DateTimeFormatter.ofPattern(
                    "yyyyMMdd-HHmmss");

    private static final Gson GSON =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .serializeNulls()
                    .create();

    private SiwaVcsPackageExporter() {
    }

    public static ExportResult export(
            IProject project)
            throws IOException {

        validateProject(
                project);

        Path projectDirectory =
                project
                        .getLocation()
                        .toFile()
                        .toPath()
                        .toAbsolutePath()
                        .normalize();

        Path buildDirectory =
                projectDirectory
                        .resolve(".siwa")
                        .resolve("build");

        Path elfFile =
                buildDirectory.resolve(
                        "program.elf");

        Path binaryFile =
                buildDirectory.resolve(
                        "program.bin");

        requireFile(
                elfFile,
                "program.elf");

        requireFile(
                binaryFile,
                "program.bin");

        String executionId =
                createExecutionId();

        Path exportRoot =
                projectDirectory
                        .resolve(".siwa")
                        .resolve("vcs")
                        .resolve("export");

        Files.createDirectories(
                exportRoot);

        Path packageDirectory =
                createUniqueDirectory(
                        exportRoot,
                        executionId);

        List<ArtifactInfo> artifacts =
                new ArrayList<>();

        copyArtifact(
                "elf",
                elfFile,
                packageDirectory,
                artifacts,
                true);

        copyArtifact(
                "binary",
                binaryFile,
                packageDirectory,
                artifacts,
                true);

        copyArtifact(
                "map",
                buildDirectory.resolve(
                        "program.map"),
                packageDirectory,
                artifacts,
                false);

        copyArtifact(
                "listing",
                buildDirectory.resolve(
                        "program.lst"),
                packageDirectory,
                artifacts,
                false);

        copyArtifact(
                "manifest",
                buildDirectory.resolve(
                        "manifest.json"),
                packageDirectory,
                artifacts,
                false);

        copyArtifact(
                "startup",
                buildDirectory.resolve(
                        "startup.S"),
                packageDirectory,
                artifacts,
                false);

        copyArtifact(
                "linker",
                buildDirectory.resolve(
                        "linker.ld"),
                packageDirectory,
                artifacts,
                false);

        Path requestFile =
                packageDirectory.resolve(
                        "siwa-vcs-request.json");

        writeRequest(
                project,
                packageDirectory
                        .getFileName()
                        .toString(),
                artifacts,
                requestFile);

        Path resultTemplateFile =
                packageDirectory.resolve(
                        "siwa-vcs-result-template.json");

        writeResultTemplate(
                project,
                packageDirectory
                        .getFileName()
                        .toString(),
                artifacts,
                resultTemplateFile);

        return new ExportResult(
                packageDirectory,
                requestFile,
                resultTemplateFile,
                List.copyOf(
                        artifacts));
    }

    private static void validateProject(
            IProject project)
            throws IOException {

        if (project == null) {

            throw new IOException(
                    "No se seleccionó un proyecto.");
        }

        if (!project.isAccessible()) {

            throw new IOException(
                    "El proyecto no está accesible: "
                            + project.getName());
        }

        if (project.getLocation() == null) {

            throw new IOException(
                    "No fue posible resolver la ruta "
                            + "del proyecto "
                            + project.getName()
                            + ".");
        }
    }

    private static void requireFile(
            Path file,
            String name)
            throws IOException {

        if (!Files.isRegularFile(
                file)) {

            throw new IOException(
                    "No existe "
                            + name
                            + ". Ejecute primero "
                            + "`Build SIWA ELF`. Ruta esperada: "
                            + file);
        }
    }

    private static void copyArtifact(
            String logicalName,
            Path source,
            Path destinationDirectory,
            List<ArtifactInfo> artifacts,
            boolean required)
            throws IOException {

        if (!Files.isRegularFile(
                source)) {

            if (required) {

                throw new IOException(
                        "Artefacto requerido no encontrado: "
                                + source);
            }

            return;
        }

        Path destination =
                destinationDirectory.resolve(
                        source
                                .getFileName()
                                .toString());

        Files.copy(
                source,
                destination,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.COPY_ATTRIBUTES);

        artifacts.add(
                new ArtifactInfo(
                        logicalName,
                        destination
                                .getFileName()
                                .toString(),
                        Files.size(
                                destination),
                        sha256(
                                destination)));
    }

    private static void writeRequest(
            IProject project,
            String executionId,
            List<ArtifactInfo> artifacts,
            Path destination)
            throws IOException {

        Map<String, Object> root =
                new LinkedHashMap<>();

        root.put(
                "schema",
                REQUEST_SCHEMA);

        root.put(
                "version",
                SCHEMA_VERSION);

        root.put(
                "backend",
                "vcs-rtl");

        root.put(
                "transferMode",
                "manual");

        root.put(
                "project",
                project.getName());

        root.put(
                "executionId",
                executionId);

        root.put(
                "generatedAt",
                OffsetDateTime
                        .now()
                        .toString());

        root.put(
                "authoritativeArtifact",
                "program.elf");

        root.put(
                "artifactIdentity",
                createArtifactIdentity(
                        artifacts));

        Map<String, Object> architecture =
                new LinkedHashMap<>();

        architecture.put(
                "xlen",
                32);

        architecture.put(
                "endianness",
                "little-endian");

        architecture.put(
                "gccMarch",
                "rv32i_zicsr");

        architecture.put(
                "gccAbi",
                "ilp32");

        root.put(
                "architecture",
                architecture);

        List<Map<String, Object>> artifactEntries =
                new ArrayList<>();

        for (ArtifactInfo artifact
                : artifacts) {

            Map<String, Object> entry =
                    new LinkedHashMap<>();

            entry.put(
                    "logicalName",
                    artifact.logicalName());

            entry.put(
                    "fileName",
                    artifact.fileName());

            entry.put(
                    "sizeBytes",
                    artifact.sizeBytes());

            entry.put(
                    "sha256",
                    artifact.sha256());

            artifactEntries.add(
                    entry);
        }

        root.put(
                "artifacts",
                artifactEntries);

        List<String> notes =
                new ArrayList<>();

        notes.add(
                "program.elf is the authoritative executable.");

        notes.add(
                "The package does not contain SIWA RTL or Verification sources.");

        notes.add(
                "This package does not imply automatic VCS execution.");

        notes.add(
                "Transfer to the VCS environment is manual.");

        notes.add(
                "artifactIdentity must be preserved in the returned VCS result.");

        root.put(
                "notes",
                notes);

        Files.writeString(
                destination,
                GSON.toJson(
                        root),
                StandardCharsets.UTF_8);
    }

    private static void writeResultTemplate(
            IProject project,
            String executionId,
            List<ArtifactInfo> artifacts,
            Path destination)
            throws IOException {

        Map<String, Object> root =
                new LinkedHashMap<>();

        root.put(
                "schema",
                RESULT_SCHEMA);

        root.put(
                "version",
                SCHEMA_VERSION);

        root.put(
                "backend",
                "vcs-rtl");

        root.put(
                "project",
                project.getName());

        root.put(
                "executionId",
                executionId);

        /*
         * This block must remain unchanged when the
         * VCS environment fills the architectural result.
         */
        root.put(
                "artifactIdentity",
                createArtifactIdentity(
                        artifacts));

        root.put(
                "status",
                "PENDING");

        root.put(
                "stopReason",
                null);

        root.put(
                "pc",
                null);

        root.put(
                "lastInstruction",
                null);

        root.put(
                "retiredInstructions",
                null);

        root.put(
                "mtime",
                null);

        root.put(
                "trapPending",
                null);

        Map<String, String> csrs =
                new LinkedHashMap<>();

        csrs.put(
                "mstatus",
                null);

        csrs.put(
                "misa",
                null);

        csrs.put(
                "mie",
                null);

        csrs.put(
                "mtvec",
                null);

        csrs.put(
                "mscratch",
                null);

        csrs.put(
                "mepc",
                null);

        csrs.put(
                "mcause",
                null);

        csrs.put(
                "mtval",
                null);

        csrs.put(
                "mip",
                null);

        root.put(
                "csrs",
                csrs);

        Map<String, String> registers =
                new LinkedHashMap<>();

        for (int index = 0;
             index < 32;
             index++) {

            registers.put(
                    "x"
                            + index,
                    null);
        }

        root.put(
                "registers",
                registers);

        Files.writeString(
                destination,
                GSON.toJson(
                        root),
                StandardCharsets.UTF_8);
    }

    private static Map<String, String> createArtifactIdentity(
            List<ArtifactInfo> artifacts)
            throws IOException {

        ArtifactInfo elf =
                findArtifact(
                        artifacts,
                        "elf");

        ArtifactInfo binary =
                findArtifact(
                        artifacts,
                        "binary");

        if (elf == null
                || binary == null) {

            throw new IOException(
                    "No fue posible construir la identidad "
                            + "de los artefactos VCS.");
        }

        Map<String, String> identity =
                new LinkedHashMap<>();

        identity.put(
                "authoritativeArtifact",
                "program.elf");

        identity.put(
                "elfSha256",
                elf.sha256());

        identity.put(
                "binarySha256",
                binary.sha256());

        return identity;
    }

    private static ArtifactInfo findArtifact(
            List<ArtifactInfo> artifacts,
            String logicalName) {

        for (ArtifactInfo artifact
                : artifacts) {

            if (logicalName.equals(
                    artifact.logicalName())) {

                return artifact;
            }
        }

        return null;
    }

    private static String createExecutionId() {

        return LocalDateTime
                .now()
                .format(
                        EXECUTION_ID_FORMAT);
    }

    private static Path createUniqueDirectory(
            Path parent,
            String preferredName)
            throws IOException {

        Path candidate =
                parent.resolve(
                        preferredName);

        int suffix =
                2;

        while (Files.exists(
                candidate)) {

            candidate =
                    parent.resolve(
                            preferredName
                                    + "-"
                                    + suffix);

            suffix++;
        }

        return Files.createDirectories(
                candidate);
    }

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
                    "SHA-256 no está disponible.",
                    exception);
        }

        try (InputStream input =
                Files.newInputStream(
                        file)) {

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

    public record ArtifactInfo(
            String logicalName,
            String fileName,
            long sizeBytes,
            String sha256) {
    }

    public record ExportResult(
            Path packageDirectory,
            Path requestFile,
            Path resultTemplateFile,
            List<ArtifactInfo> artifacts) {
    }
}