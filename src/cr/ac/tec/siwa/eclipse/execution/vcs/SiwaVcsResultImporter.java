/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.vcs;

import java.io.IOException;
import java.io.Reader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import java.util.LinkedHashMap;
import java.util.Map;

import org.eclipse.core.resources.IProject;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/**
 * Importa y normaliza un resultado arquitectónico estructurado generado por
 * el entorno externo VCS/RTL.
 *
 * <p>El importador valida el proyecto, el esquema y la versión del resultado,
 * convierte los valores RV32 disponibles y conserva una copia del archivo
 * importado dentro de {@code .siwa/vcs/import}.
 */
public final class SiwaVcsResultImporter {

    public static final String RESULT_FILE_NAME =
            "siwa-vcs-result.json";

    private static final DateTimeFormatter IMPORT_ID_FORMAT =
            DateTimeFormatter.ofPattern(
                    "yyyyMMdd-HHmmss");

    private static final Gson GSON =
            new GsonBuilder()
                    .create();

    private SiwaVcsResultImporter() {
    }

    /**
     * Importa un resultado VCS desde un directorio externo y conserva una
     * copia versionada dentro del proyecto SIWA.
     *
     * @param project proyecto que recibirá el resultado
     * @param sourceDirectory directorio que contiene siwa-vcs-result.json
     * @return información de la importación y resultado normalizado
     * @throws IOException si el resultado no puede validarse, leerse o copiarse
     */
    public static ImportResult importResult(
            IProject project,
            Path sourceDirectory)
            throws IOException {

        validateProject(
                project);

        if (sourceDirectory == null
                || !Files.isDirectory(
                        sourceDirectory)) {

            throw new IOException(
                    "La carpeta de resultados VCS "
                            + "no es válida.");
        }

        Path sourceResult =
                sourceDirectory.resolve(
                        RESULT_FILE_NAME);

        if (!Files.isRegularFile(
                sourceResult)) {

            throw new IOException(
                    "No se encontró "
                            + RESULT_FILE_NAME
                            + " en "
                            + sourceDirectory);
        }

        RawResult raw;

        try (Reader reader =
                Files.newBufferedReader(
                        sourceResult,
                        StandardCharsets.UTF_8)) {

            raw =
                    GSON.fromJson(
                            reader,
                            RawResult.class);
        }

        if (raw == null) {

            throw new IOException(
                    "El resultado VCS está vacío.");
        }

        validateRawResult(
                project,
                raw);

        SiwaVcsResult result =
                normalize(
                        raw);

        Path projectDirectory =
                project
                        .getLocation()
                        .toFile()
                        .toPath()
                        .toAbsolutePath()
                        .normalize();

        Path importRoot =
                projectDirectory
                        .resolve(".siwa")
                        .resolve("vcs")
                        .resolve("import");

        Files.createDirectories(
                importRoot);

        String importId =
                LocalDateTime
                        .now()
                        .format(
                                IMPORT_ID_FORMAT);

        Path importDirectory =
                createUniqueDirectory(
                        importRoot,
                        importId);

        Path importedResultFile =
                importDirectory.resolve(
                        RESULT_FILE_NAME);

        Files.copy(
                sourceResult,
                importedResultFile,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.COPY_ATTRIBUTES);

        return new ImportResult(
                importDirectory,
                importedResultFile,
                result);
    }

    /**
     * Verifica que el proyecto seleccionado exista, sea accesible y posea
     * una ubicación local resoluble.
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
                    "No fue posible resolver la ruta "
                            + "del proyecto.");
        }
    }

    /**
     * Valida los metadatos mínimos del resultado antes de normalizarlo.
     *
     * <p>Se comprueban esquema, versión, identidad del proyecto y presencia
     * del estado textual.
     */
    private static void validateRawResult(
            IProject project,
            RawResult raw)
            throws IOException {

        if (!SiwaVcsPackageExporter.RESULT_SCHEMA
                .equals(
                        raw.schema)) {

            throw new IOException(
                    "Schema VCS no soportado: "
                            + raw.schema);
        }

        if (raw.version
                != SiwaVcsPackageExporter.SCHEMA_VERSION) {

            throw new IOException(
                    "Versión de resultado VCS no soportada: "
                            + raw.version);
        }

        if (raw.project == null
                || raw.project.isBlank()) {

            throw new IOException(
                    "El resultado no identifica "
                            + "el proyecto.");
        }

        if (!project.getName()
                .equals(
                        raw.project)) {

            throw new IOException(
                    "El resultado VCS pertenece al proyecto `"
                            + raw.project
                            + "` y no al proyecto seleccionado `"
                            + project.getName()
                            + "`.");
        }

        if (raw.status == null
                || raw.status.isBlank()) {

            throw new IOException(
                    "El resultado VCS no contiene status.");
        }
    }

    /**
     * Convierte la representación JSON cruda al modelo normalizado
     * {@link SiwaVcsResult}.
     */
    private static SiwaVcsResult normalize(
            RawResult raw)
            throws IOException {

        Map<String, Long> normalizedCsrs =
                new LinkedHashMap<>();

        if (raw.csrs != null) {

            for (Map.Entry<String, String> entry
                    : raw.csrs.entrySet()) {

                Long value =
                        parseUnsigned32(
                                entry.getValue());

                if (value != null) {

                    normalizedCsrs.put(
                            entry.getKey(),
                            value);
                }
            }
        }

        Map<String, Long> normalizedRegisters =
                new LinkedHashMap<>();

        if (raw.registers != null) {

            for (int index = 0;
                 index < 32;
                 index++) {

                String name =
                        "x" + index;

                Long value =
                        parseUnsigned32(
                                raw.registers.get(
                                        name));

                if (value != null) {

                    normalizedRegisters.put(
                            name,
                            value);
                }
            }
        }

        return new SiwaVcsResult(
                raw.backend,
                raw.project,
                raw.executionId,
                raw.status,
                raw.stopReason,
                parseUnsigned32(
                        raw.pc),
                parseUnsigned32(
                        raw.lastInstruction),
                raw.retiredInstructions,
                raw.mtime,
                raw.trapPending,
                normalizedCsrs,
                normalizedRegisters);
    }

    /**
     * Convierte un texto hexadecimal opcional en un valor RV32 sin signo.
     *
     * <p>Los valores ausentes, {@code UNKNOWN} y {@code N/A} se interpretan
     * como no disponibles.
     */
    private static Long parseUnsigned32(
            String text)
            throws IOException {

        if (text == null
                || text.isBlank()
                || "UNKNOWN".equalsIgnoreCase(
                        text)
                || "N/A".equalsIgnoreCase(
                        text)) {

            return null;
        }

        String normalized =
                text.trim();

        if (normalized.startsWith(
                "0x")
                || normalized.startsWith(
                        "0X")) {

            normalized =
                    normalized.substring(
                            2);
        }

        try {

            long value =
                    Long.parseUnsignedLong(
                            normalized,
                            16);

            if ((value
                    & 0xFFFFFFFF00000000L) != 0L) {

                throw new IOException(
                        "Valor fuera de rango RV32: "
                                + text);
            }

            return value
                    & 0xFFFFFFFFL;

        } catch (NumberFormatException exception) {

            throw new IOException(
                    "Valor hexadecimal inválido: "
                            + text,
                    exception);
        }
    }

    /**
     * Crea un directorio de importación único y agrega un sufijo numérico
     * cuando ya existe el nombre preferido.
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
     * Describe los archivos y el resultado producidos por una importación.
     */
    public record ImportResult(
            Path importDirectory,
            Path importedResultFile,
            SiwaVcsResult result) {
    }

    /**
     * Modelo interno utilizado exclusivamente para deserializar el JSON VCS
     * antes de su validación y normalización.
     */
    private static final class RawResult {

        String schema;

        int version;

        String backend;

        String project;

        String executionId;

        String status;

        String stopReason;

        String pc;

        String lastInstruction;

        Long retiredInstructions;

        Long mtime;

        Boolean trapPending;

        Map<String, String> csrs;

        Map<String, String> registers;
    }
}