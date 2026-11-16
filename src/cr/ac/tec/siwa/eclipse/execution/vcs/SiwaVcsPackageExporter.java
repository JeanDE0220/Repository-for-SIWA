/* Creado por: Jean Paul Dobrosky Espinoza */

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
import java.util.Locale;
import java.util.Map;

import org.eclipse.core.resources.IProject;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Construye un paquete transferible manualmente para el entorno de referencia
 * SIWA VCS/RTL.
 *
 * <p>{@code program.elf} permanece como ejecutable autoritativo. El paquete
 * incorpora los artefactos derivados disponibles, su identidad SHA-256, el
 * objetivo de comparación obtenido del último snapshot MiniRV y plantillas
 * JSON para el intercambio con VCS.
 *
 * <p>Esta clase no inicia VCS, no utiliza SSH y no exporta fuentes RTL ni de
 * Verification; la transferencia y la ejecución externa permanecen manuales.
 */
public final class SiwaVcsPackageExporter {

    public static final int SCHEMA_VERSION = 1;

    public static final String REQUEST_SCHEMA =
            "siwa-vcs-request";

    public static final String RESULT_SCHEMA =
            "siwa-vcs-result";

    private static final String MINIRV_RESULT_SCHEMA =
            "siwa-minirv-result";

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

    /**
     * Crea un nuevo paquete VCS a partir de los artefactos actuales del
     * proyecto.
     *
     * @param project proyecto SIWA que se desea exportar
     * @return rutas y metadatos del paquete generado
     * @throws IOException si falta un artefacto obligatorio o no puede
     *         construirse el paquete
     */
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

        String packageExecutionId =
                packageDirectory
                        .getFileName()
                        .toString();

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

        Map<String, Object> artifactIdentity =
                createArtifactIdentity(
                        artifacts);

        ComparisonTarget comparisonTarget =
                readLatestMiniRvTarget(
                        projectDirectory);

        Path requestFile =
                packageDirectory.resolve(
                        "siwa-vcs-request.json");

        writeRequest(
                project,
                packageExecutionId,
                artifacts,
                artifactIdentity,
                comparisonTarget,
                requestFile);

        Path resultTemplateFile =
                packageDirectory.resolve(
                        "siwa-vcs-result-template.json");

        writeResultTemplate(
                project,
                packageExecutionId,
                artifactIdentity,
                comparisonTarget,
                resultTemplateFile);

        return new ExportResult(
                packageDirectory,
                requestFile,
                resultTemplateFile,
                List.copyOf(
                        artifacts));
    }

    /**
     * Verifica que el proyecto seleccionado sea accesible y posea una
     * ubicación local resoluble.
     */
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
                    "No fue posible resolver la ruta del proyecto "
                            + project.getName()
                            + ".");
        }
    }

    /**
     * Exige la existencia de un artefacto obligatorio antes de exportarlo.
     */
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

    /**
     * Copia un artefacto al paquete y registra nombre lógico, tamaño y
     * SHA-256. Los artefactos opcionales ausentes se omiten.
     */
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

    /**
     * Construye la identidad común del ejecutable utilizando los hashes del
     * ELF autoritativo y de la imagen binaria.
     */
    private static Map<String, Object> createArtifactIdentity(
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

        Map<String, Object> identity =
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

    /**
     * Busca un artefacto por su nombre lógico dentro del conjunto exportado.
     */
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

    /**
     * Lee el último snapshot MiniRV, cuando existe, y extrae el objetivo de
     * comparación que debe preservarse en el resultado VCS.
     */
    private static ComparisonTarget readLatestMiniRvTarget(
            Path projectDirectory)
            throws IOException {

        Path snapshot =
                projectDirectory
                        .resolve(".siwa")
                        .resolve("minirv")
                        .resolve("latest")
                        .resolve("siwa-minirv-result.json");

        if (!Files.isRegularFile(
                snapshot)) {

            return null;
        }

        JsonObject root;

        try {

            root =
                    GSON.fromJson(
                            Files.readString(
                                    snapshot,
                                    StandardCharsets.UTF_8),
                            JsonObject.class);

        } catch (RuntimeException exception) {

            throw new IOException(
                    "El último snapshot MiniRV no contiene "
                            + "JSON válido: "
                            + snapshot,
                    exception);
        }

        if (root == null) {

            throw new IOException(
                    "El último snapshot MiniRV está vacío: "
                            + snapshot);
        }

        String schema =
                optionalString(
                        root,
                        "schema");

        if (!MINIRV_RESULT_SCHEMA.equals(
                schema)) {

            throw new IOException(
                    "El último snapshot MiniRV utiliza un schema "
                            + "inesperado: "
                            + text(
                                    schema));
        }

        String sourceExecutionId =
                requiredString(
                        root,
                        "executionId",
                        snapshot);

        String stopReason =
                normalizeStopReason(
                        requiredString(
                                root,
                                "stopReason",
                                snapshot));

        String pc =
                normalizeHex32(
                        requiredString(
                                root,
                                "pc",
                                snapshot),
                        "pc");

        String lastInstruction =
                optionalString(
                        root,
                        "lastInstruction");

        if (lastInstruction != null
                && !lastInstruction.isBlank()) {

            lastInstruction =
                    normalizeHex32(
                            lastInstruction,
                            "lastInstruction");
        } else {

            lastInstruction =
                    null;
        }

        return new ComparisonTarget(
                "siwa-minirv",
                sourceExecutionId,
                stopReason,
                pc,
                lastInstruction);
    }

    /**
     * Escribe el archivo de solicitud VCS con identidad de artefactos,
     * arquitectura, objetivo de comparación, política y lista de artefactos.
     */
    private static void writeRequest(
            IProject project,
            String executionId,
            List<ArtifactInfo> artifacts,
            Map<String, Object> artifactIdentity,
            ComparisonTarget comparisonTarget,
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
                artifactIdentity);

        root.put(
                "comparisonTarget",
                comparisonTarget == null
                        ? null
                        : comparisonTarget.toMap());

        root.put(
                "comparisonPolicy",
                createComparisonPolicy());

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
                "artifactIdentity must be preserved in the VCS result.");

        notes.add(
                "comparisonTarget must be preserved in the VCS result "
                        + "when it is present.");

        notes.add(
                "The requested PC represents the architectural "
                        + "comparison point.");

        notes.add(
                "lastInstruction in comparisonTarget is auxiliary.");

        notes.add(
                "Stop-reason equivalence is intentionally strict.");

        notes.add(
                "mtime is not considered cycle-equivalent between "
                        + "MiniRV and RTL.");

        notes.add(
                "The package does not contain SIWA RTL "
                        + "or Verification sources.");

        notes.add(
                "This package does not imply automatic VCS execution.");

        notes.add(
                "Transfer to the VCS environment is manual.");

        root.put(
                "notes",
                notes);

        writeJson(
                destination,
                root);
    }

    /**
     * Genera la plantilla estructurada que deberá completar el entorno VCS
     * con el estado arquitectónico capturado.
     */
    private static void writeResultTemplate(
            IProject project,
            String executionId,
            Map<String, Object> artifactIdentity,
            ComparisonTarget comparisonTarget,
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

        root.put(
                "artifactIdentity",
                artifactIdentity);

        root.put(
                "comparisonTarget",
                comparisonTarget == null
                        ? null
                        : comparisonTarget.toMap());

        root.put(
                "comparisonPolicy",
                createComparisonPolicy());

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
                    "x" + index,
                    null);
        }

        root.put(
                "registers",
                registers);

        writeJson(
                destination,
                root);
    }

    /**
     * Define la política contractual utilizada para comparar MiniRV con VCS.
     *
     * <p>La razón de parada debe coincidir exactamente, el PC objetivo es
     * obligatorio, {@code lastInstruction} es auxiliar y {@code mtime} no se
     * considera comparable entre tiempo funcional y RTL.
     */
    private static Map<String, Object> createComparisonPolicy() {

        Map<String, Object> policy =
                new LinkedHashMap<>();

        policy.put(
                "version",
                1);

        policy.put(
                "stopReasonEquivalence",
                "EXACT");

        policy.put(
                "requireTargetPcMatch",
                true);

        policy.put(
                "lastInstructionRole",
                "AUXILIARY");

        policy.put(
                "mtimeComparable",
                false);

        return policy;
    }

    /**
     * Serializa un objeto de datos como JSON UTF-8 con el formato configurado.
     */
    private static void writeJson(
            Path destination,
            Map<String, Object> root)
            throws IOException {

        Files.writeString(
                destination,
                GSON.toJson(
                        root),
                StandardCharsets.UTF_8);
    }

    /**
     * Obtiene una propiedad textual obligatoria del snapshot MiniRV.
     */
    private static String requiredString(
            JsonObject object,
            String property,
            Path source)
            throws IOException {

        String value =
                optionalString(
                        object,
                        property);

        if (value == null
                || value.isBlank()) {

            throw new IOException(
                    "El snapshot MiniRV no contiene `"
                            + property
                            + "`: "
                            + source);
        }

        return value;
    }

    /**
     * Obtiene una propiedad textual opcional sin propagar errores de tipo.
     */
    private static String optionalString(
            JsonObject object,
            String property) {

        if (object == null
                || property == null
                || !object.has(
                        property)) {

            return null;
        }

        JsonElement element =
                object.get(
                        property);

        if (element == null
                || element.isJsonNull()) {

            return null;
        }

        try {

            return element
                    .getAsString()
                    .trim();

        } catch (RuntimeException exception) {

            return null;
        }
    }

    /**
     * Normaliza una razón de parada a mayúsculas para el contrato VCS.
     */
    private static String normalizeStopReason(
            String value) {

        return value
                .trim()
                .toUpperCase(
                        Locale.ROOT);
    }

    /**
     * Normaliza un valor hexadecimal al formato canónico RV32
     * {@code 0xXXXXXXXX}.
     */
    private static String normalizeHex32(
            String value,
            String field)
            throws IOException {

        if (value == null) {

            return null;
        }

        String normalized =
                value
                        .trim()
                        .toLowerCase(
                                Locale.ROOT);

        if (normalized.startsWith(
                "0x")) {

            normalized =
                    normalized.substring(
                            2);
        }

        if (normalized.isBlank()) {

            throw new IOException(
                    "Valor hexadecimal vacío para "
                            + field
                            + ".");
        }

        try {

            long parsed =
                    Long.parseUnsignedLong(
                            normalized,
                            16);

            if ((parsed
                    & 0xFFFFFFFF00000000L) != 0) {

                throw new NumberFormatException(
                        "outside 32-bit range");
            }

            return String.format(
                    Locale.ROOT,
                    "0x%08X",
                    parsed);

        } catch (NumberFormatException exception) {

            throw new IOException(
                    "Valor hexadecimal inválido para "
                            + field
                            + ": "
                            + value,
                    exception);
        }
    }

    /**
     * Sustituye textos ausentes por {@code UNKNOWN} en mensajes de diagnóstico.
     */
    private static String text(
            String value) {

        return value == null
                || value.isBlank()
                        ? "UNKNOWN"
                        : value;
    }

    /**
     * Genera el identificador base de una nueva exportación.
     */
    private static String createExecutionId() {

        return LocalDateTime
                .now()
                .format(
                        EXECUTION_ID_FORMAT);
    }

    /**
     * Crea un directorio único para el paquete y agrega sufijos numéricos
     * cuando existe una colisión.
     */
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

    /**
     * Calcula el hash SHA-256 de un artefacto exportado.
     */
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

    /**
     * Objetivo de comparación derivado del último snapshot MiniRV.
     */
    private record ComparisonTarget(
            String sourceBackend,
            String sourceExecutionId,
            String stopReason,
            String pc,
            String lastInstruction) {

        /**
         * Convierte el objetivo de comparación a una representación apta para
         * serialización JSON.
         */
        private Map<String, Object> toMap() {

            Map<String, Object> map =
                    new LinkedHashMap<>();

            map.put(
                    "sourceBackend",
                    sourceBackend);

            map.put(
                    "sourceExecutionId",
                    sourceExecutionId);

            map.put(
                    "stopReason",
                    stopReason);

            map.put(
                    "pc",
                    pc);

            map.put(
                    "lastInstruction",
                    lastInstruction);

            return map;
        }
    }

    /**
     * Metadatos de un artefacto incluido en el paquete VCS.
     */
    public record ArtifactInfo(
            String logicalName,
            String fileName,
            long sizeBytes,
            String sha256) {
    }

    /**
     * Resultado de construir un paquete de exportación VCS.
     */
    public record ExportResult(
            Path packageDirectory,
            Path requestFile,
            Path resultTemplateFile,
            List<ArtifactInfo> artifacts) {
    }
}