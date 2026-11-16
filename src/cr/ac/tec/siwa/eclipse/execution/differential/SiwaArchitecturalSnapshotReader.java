/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import java.io.IOException;
import java.io.Reader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.JsonElement;

/**
 * Lee y normaliza archivos JSON de estado arquitectónico producidos por
 * SIWA MiniRV o VCS.
 *
 * <p>El lector valida el esquema y la versión del documento antes de crear
 * un {@link SiwaArchitecturalSnapshot}. También interpreta valores numéricos
 * expresados como números JSON, texto decimal o texto hexadecimal y trata
 * los marcadores {@code UNKNOWN}, {@code N/A} y {@code NULL} como datos no
 * disponibles.
 */
public final class SiwaArchitecturalSnapshotReader {

    /** Esquema JSON esperado para resultados producidos por SIWA MiniRV. */
    public static final String MINIRV_SCHEMA =
            "siwa-minirv-result";

    /** Esquema JSON esperado para resultados producidos por VCS. */
    public static final String VCS_SCHEMA =
            "siwa-vcs-result";

    /** Versión del formato de snapshot soportada por este lector. */
    public static final int SUPPORTED_VERSION =
            1;

    /** Deserializador utilizado para leer los documentos JSON. */
    private static final Gson GSON =
            new Gson();

    private SiwaArchitecturalSnapshotReader() {
    }

    /**
     * Lee un archivo de resultado y lo convierte al modelo arquitectónico
     * común de SIWA.
     *
     * @param file archivo JSON que se desea cargar
     * @return snapshot arquitectónico normalizado
     * @throws IOException si el archivo no existe, está vacío o contiene un
     *         esquema, versión o valor numérico no soportado
     */
    public static SiwaArchitecturalSnapshot read(
            Path file)
            throws IOException {

        if (file == null) {

            throw new IOException(
                    "No se indicó un archivo de resultado.");
        }

        if (!Files.isRegularFile(
                file)) {

            throw new IOException(
                    "No existe el archivo de resultado: "
                            + file);
        }

        SnapshotJson json;

        try (Reader reader =
                Files.newBufferedReader(
                        file,
                        StandardCharsets.UTF_8)) {

            json =
                    GSON.fromJson(
                            reader,
                            SnapshotJson.class);
        }

        if (json == null) {

            throw new IOException(
                    "El archivo JSON está vacío: "
                            + file);
        }

        validateSchema(
                json.schema);

        validateVersion(
                json.version);

        if (json.project == null
                || json.project.isBlank()) {

            throw new IOException(
                    "El resultado no define el proyecto.");
        }

        String authoritativeArtifact =
                null;

        String elfSha256 =
                null;

        String binarySha256 =
                null;

        if (json.artifactIdentity != null) {

            authoritativeArtifact =
                    normalizeText(
                            json
                                    .artifactIdentity
                                    .authoritativeArtifact);

            elfSha256 =
                    normalizeText(
                            json
                                    .artifactIdentity
                                    .elfSha256);

            binarySha256 =
                    normalizeText(
                            json
                                    .artifactIdentity
                                    .binarySha256);
        }

        return new SiwaArchitecturalSnapshot(
                json.schema,
                json.version,
                normalizeText(
                        json.backend),
                json.project,
                normalizeText(
                        json.executionId),
                normalizeText(
                        json.status),
                normalizeText(
                        json.stopReason),
                authoritativeArtifact,
                elfSha256,
                binarySha256,
                parseOptionalLong(
                        json.pc),
                parseOptionalLong(
                        json.lastInstruction),
                parseOptionalLong(
                        json.retiredInstructions),
                parseOptionalLong(
                        json.mtime),
                json.trapPending,
                parseLongMap(
                        json.csrs),
                parseLongMap(
                        json.registers));
    }

    /**
     * Verifica que el esquema corresponda a un resultado MiniRV o VCS.
     *
     * @param schema identificador de esquema
     * @throws IOException si el esquema no es soportado
     */
    private static void validateSchema(
            String schema)
            throws IOException {

        if (!MINIRV_SCHEMA.equals(
                schema)
                && !VCS_SCHEMA.equals(
                        schema)) {

            throw new IOException(
                    "Schema de resultado no soportado: "
                            + schema);
        }
    }

    /**
     * Verifica que la versión del documento sea compatible con el lector.
     *
     * @param version versión declarada
     * @throws IOException si está ausente o no es soportada
     */
    private static void validateVersion(
            Integer version)
            throws IOException {

        if (version == null) {

            throw new IOException(
                    "El resultado no define version.");
        }

        if (version
                != SUPPORTED_VERSION) {

            throw new IOException(
                    "Versión de resultado no soportada: "
                            + version);
        }
    }

    /**
     * Convierte un mapa de elementos JSON en valores {@code long} opcionales.
     *
     * @param source mapa JSON de origen
     * @return mapa con los valores numéricos interpretados
     * @throws IOException si alguna entrada contiene un número inválido
     */
    private static Map<String, Long> parseLongMap(
            Map<String, JsonElement> source)
            throws IOException {

        Map<String, Long> values =
                new LinkedHashMap<>();

        if (source == null) {

            return values;
        }

        for (Map.Entry<String, JsonElement> entry
                : source.entrySet()) {

            Long value =
                    parseOptionalLong(
                            entry.getValue());

            if (value != null) {

                values.put(
                        entry.getKey(),
                        value);
            }
        }

        return values;
    }

    /**
     * Interpreta un valor numérico opcional en formato JSON numérico, decimal
     * o hexadecimal.
     *
     * @param element elemento que se desea interpretar
     * @return valor convertido o {@code null} si se considera no disponible
     * @throws IOException si el valor no puede convertirse
     */
    private static Long parseOptionalLong(
            JsonElement element)
            throws IOException {

        if (element == null
                || element.isJsonNull()) {

            return null;
        }

        if (element.isJsonPrimitive()
                && element
                        .getAsJsonPrimitive()
                        .isNumber()) {

            return element.getAsLong();
        }

        String text =
                element.getAsString();

        if (text == null) {

            return null;
        }

        text =
                text.trim();

        if (text.isEmpty()
                || "UNKNOWN".equalsIgnoreCase(
                        text)
                || "N/A".equalsIgnoreCase(
                        text)
                || "NULL".equalsIgnoreCase(
                        text)) {

            return null;
        }

        try {

            if (text.startsWith(
                    "0x")
                    || text.startsWith(
                            "0X")) {

                return Long.parseUnsignedLong(
                        text.substring(
                                2),
                        16);
            }

            return Long.parseLong(
                    text);

        } catch (NumberFormatException exception) {

            throw new IOException(
                    "Valor numérico inválido en resultado: "
                            + text,
                    exception);
        }
    }

    /**
     * Normaliza un texto opcional eliminando espacios exteriores.
     *
     * @param value texto original
     * @return texto normalizado o {@code null}
     */
    private static String normalizeText(
            String value) {

        if (value == null) {

            return null;
        }

        String normalized =
                value.trim();

        return normalized.isEmpty()
                ? null
                : normalized;
    }

    /**
     * Modelo interno utilizado exclusivamente para deserializar el documento
     * JSON antes de construir el snapshot normalizado.
     */
    private static final class SnapshotJson {

        String schema;

        Integer version;

        String backend;

        String project;

        String executionId;

        String status;

        String stopReason;

        ArtifactIdentityJson artifactIdentity;

        JsonElement pc;

        JsonElement lastInstruction;

        JsonElement retiredInstructions;

        JsonElement mtime;

        Boolean trapPending;

        Map<String, JsonElement> csrs;

        Map<String, JsonElement> registers;
    }

    /**
     * Modelo interno de la identidad de artefactos incluida en el resultado.
     */
    private static final class ArtifactIdentityJson {

        String authoritativeArtifact;

        String elfSha256;

        String binarySha256;
    }
}