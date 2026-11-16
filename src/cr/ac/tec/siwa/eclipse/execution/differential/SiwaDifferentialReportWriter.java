/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import java.io.IOException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

import java.util.LinkedHashMap;
import java.util.Map;

import org.eclipse.core.resources.IProject;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import cr.ac.tec.siwa.eclipse.execution.differential.SiwaDifferentialComparator.ComparisonEntry;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaDifferentialComparator.DifferentialReport;

/**
 * Persiste en disco los informes de comparación diferencial entre backends
 * SIWA.
 *
 * <p>Cada ejecución crea un directorio único dentro de
 * {@code .siwa/differential} y escribe un archivo
 * {@code siwa-differential-report.json} con el resumen y las entradas del
 * informe.
 */
public final class SiwaDifferentialReportWriter {

    /** Formato base utilizado para nombrar directorios de resultados. */
    private static final DateTimeFormatter DIRECTORY_FORMAT =
            DateTimeFormatter.ofPattern(
                    "yyyyMMdd-HHmmss");

    /** Serializador JSON utilizado para escribir los informes. */
    private static final Gson GSON =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .serializeNulls()
                    .create();

    private SiwaDifferentialReportWriter() {
    }

    /**
     * Escribe un informe diferencial asociado con un proyecto Eclipse.
     *
     * @param project proyecto propietario del resultado
     * @param report informe que se desea persistir
     * @return ruta del archivo JSON generado
     * @throws IOException si no puede resolverse el proyecto o escribirse el
     *         informe
     */
    public static Path write(
            IProject project,
            DifferentialReport report)
            throws IOException {

        if (project == null
                || !project.isAccessible()
                || project.getLocation() == null) {

            throw new IOException(
                    "No fue posible resolver el proyecto.");
        }

        Path root =
                project
                        .getLocation()
                        .toFile()
                        .toPath()
                        .resolve(".siwa")
                        .resolve("differential");

        Files.createDirectories(
                root);

        String preferredName =
                LocalDateTime
                        .now()
                        .format(
                                DIRECTORY_FORMAT);

        Path directory =
                createUniqueDirectory(
                        root,
                        preferredName);

        Path output =
                directory.resolve(
                        "siwa-differential-report.json");

        Map<String, Object> json =
                new LinkedHashMap<>();

        json.put(
                "schema",
                "siwa-differential-report");

        json.put(
                "version",
                1);

        json.put(
                "generatedAt",
                OffsetDateTime
                        .now()
                        .toString());

        json.put(
                "project",
                report.project());

        json.put(
                "miniRvExecutionId",
                report.miniRvExecutionId());

        json.put(
                "vcsExecutionId",
                report.vcsExecutionId());

        json.put(
                "overallStatus",
                report
                        .overallStatus()
                        .name());

        /*
         * DifferentialReport utiliza contadores de tipo long.
         */
        Map<String, Long> summary =
                new LinkedHashMap<>();

        summary.put(
                "match",
                report.matchCount());

        summary.put(
                "mismatch",
                report.mismatchCount());

        summary.put(
                "notComparable",
                report.notComparableCount());

        json.put(
                "summary",
                summary);

        json.put(
                "entries",
                report
                        .entries()
                        .stream()
                        .map(
                                SiwaDifferentialReportWriter::toJsonEntry)
                        .toList());

        Files.writeString(
                output,
                GSON.toJson(
                        json),
                StandardCharsets.UTF_8);

        return output;
    }

    /**
     * Convierte una entrada del informe al modelo utilizado para serializar
     * el JSON.
     */
    private static Map<String, Object> toJsonEntry(
            ComparisonEntry entry) {

        Map<String, Object> value =
                new LinkedHashMap<>();

        value.put(
                "field",
                entry.field());

        value.put(
                "status",
                entry
                        .status()
                        .name());

        value.put(
                "miniRv",
                entry.miniRvValue());

        value.put(
                "vcs",
                entry.vcsValue());

        value.put(
                "note",
                entry.note());

        return value;
    }

    /**
     * Crea un directorio de resultado evitando colisiones de nombre mediante
     * sufijos numéricos.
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
}