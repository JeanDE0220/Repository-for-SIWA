/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import java.io.IOException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

/**
 * Reads normalized architectural snapshots from
 * supported SIWA execution-result schemas.
 */
public final class SiwaArchitecturalSnapshotReader {

    public static final String MINIRV_SCHEMA =
            "siwa-minirv-result";

    public static final String VCS_SCHEMA =
            "siwa-vcs-result";

    public static final int SUPPORTED_VERSION =
            1;

    private static final Gson GSON =
            new Gson();

    private SiwaArchitecturalSnapshotReader() {
    }

    public static SiwaArchitecturalSnapshot read(
            Path file)
            throws IOException {

        if (file == null
                || !Files.isRegularFile(
                        file)) {

            throw new IOException(
                    "No existe el archivo de resultado: "
                            + file);
        }

        String content =
                Files.readString(
                        file,
                        StandardCharsets.UTF_8);

        JsonObject root;

        try {

            root =
                    GSON
                            .fromJson(
                                    content,
                                    JsonObject.class);

        } catch (JsonParseException exception) {

            throw new IOException(
                    "El archivo no contiene JSON válido: "
                            + file,
                    exception);
        }

        if (root == null) {

            throw new IOException(
                    "El resultado JSON está vacío.");
        }

        String schema =
                getRequiredString(
                        root,
                        "schema");

        if (!MINIRV_SCHEMA.equals(
                schema)
                && !VCS_SCHEMA.equals(
                        schema)) {

            throw new IOException(
                    "Schema de resultado no soportado: "
                            + schema);
        }

        int version =
                getRequiredInt(
                        root,
                        "version");

        if (version != SUPPORTED_VERSION) {

            throw new IOException(
                    "Versión de resultado no soportada: "
                            + version);
        }

        String backend =
                getOptionalString(
                        root,
                        "backend");

        String project =
                getRequiredString(
                        root,
                        "project");

        String executionId =
                getOptionalString(
                        root,
                        "executionId");

        String status =
                getOptionalString(
                        root,
                        "status");

        String stopReason =
                getOptionalString(
                        root,
                        "stopReason");

        Long pc =
                getOptionalUnsigned32(
                        root,
                        "pc");

        Long lastInstruction =
                getOptionalUnsigned32(
                        root,
                        "lastInstruction");

        Long retiredInstructions =
                getOptionalLong(
                        root,
                        "retiredInstructions");

        Long mtime =
                getOptionalLong(
                        root,
                        "mtime");

        Boolean trapPending =
                getOptionalBoolean(
                        root,
                        "trapPending");

        Map<String, Long> csrs =
                readUnsigned32Map(
                        root,
                        "csrs");

        Map<String, Long> registers =
                readUnsigned32Map(
                        root,
                        "registers");

        return new SiwaArchitecturalSnapshot(
                schema,
                version,
                backend,
                project,
                executionId,
                status,
                stopReason,
                pc,
                lastInstruction,
                retiredInstructions,
                mtime,
                trapPending,
                csrs,
                registers);
    }

    private static String getRequiredString(
            JsonObject object,
            String name)
            throws IOException {

        String value =
                getOptionalString(
                        object,
                        name);

        if (value == null
                || value.isBlank()) {

            throw new IOException(
                    "Campo requerido ausente: "
                            + name);
        }

        return value;
    }

    private static String getOptionalString(
            JsonObject object,
            String name) {

        if (!object.has(
                name)
                || object.get(
                        name).isJsonNull()) {

            return null;
        }

        return object
                .get(
                        name)
                .getAsString();
    }

    private static int getRequiredInt(
            JsonObject object,
            String name)
            throws IOException {

        if (!object.has(
                name)
                || object.get(
                        name).isJsonNull()) {

            throw new IOException(
                    "Campo requerido ausente: "
                            + name);
        }

        try {

            return object
                    .get(
                            name)
                    .getAsInt();

        } catch (RuntimeException exception) {

            throw new IOException(
                    "Campo entero inválido: "
                            + name,
                    exception);
        }
    }

    private static Long getOptionalLong(
            JsonObject object,
            String name)
            throws IOException {

        if (!object.has(
                name)
                || object.get(
                        name).isJsonNull()) {

            return null;
        }

        JsonElement element =
                object.get(
                        name);

        try {

            if (element.isJsonPrimitive()
                    && element
                            .getAsJsonPrimitive()
                            .isNumber()) {

                return element.getAsLong();
            }

            String text =
                    element
                            .getAsString()
                            .trim();

            if (text.isEmpty()
                    || "UNKNOWN".equalsIgnoreCase(
                            text)
                    || "N/A".equalsIgnoreCase(
                            text)) {

                return null;
            }

            return Long.parseLong(
                    text);

        } catch (RuntimeException exception) {

            throw new IOException(
                    "Valor entero inválido para "
                            + name
                            + ".",
                    exception);
        }
    }

    private static Long getOptionalUnsigned32(
            JsonObject object,
            String name)
            throws IOException {

        if (!object.has(
                name)
                || object.get(
                        name).isJsonNull()) {

            return null;
        }

        return parseUnsigned32(
                object
                        .get(
                                name)
                        .getAsString(),
                name);
    }

    private static Boolean getOptionalBoolean(
            JsonObject object,
            String name)
            throws IOException {

        if (!object.has(
                name)
                || object.get(
                        name).isJsonNull()) {

            return null;
        }

        try {

            return object
                    .get(
                            name)
                    .getAsBoolean();

        } catch (RuntimeException exception) {

            throw new IOException(
                    "Valor booleano inválido para "
                            + name
                            + ".",
                    exception);
        }
    }

    private static Map<String, Long> readUnsigned32Map(
            JsonObject root,
            String name)
            throws IOException {

        Map<String, Long> result =
                new LinkedHashMap<>();

        if (!root.has(
                name)
                || root.get(
                        name).isJsonNull()) {

            return result;
        }

        JsonObject object;

        try {

            object =
                    root
                            .getAsJsonObject(
                                    name);

        } catch (RuntimeException exception) {

            throw new IOException(
                    "El campo "
                            + name
                            + " debe ser un objeto JSON.",
                    exception);
        }

        for (Map.Entry<String, JsonElement> entry
                : object.entrySet()) {

            if (entry
                    .getValue()
                    .isJsonNull()) {

                continue;
            }

            Long value =
                    parseUnsigned32(
                            entry
                                    .getValue()
                                    .getAsString(),
                            name
                                    + "."
                                    + entry.getKey());

            if (value != null) {

                result.put(
                        entry.getKey(),
                        value);
            }
        }

        return result;
    }

    private static Long parseUnsigned32(
            String text,
            String field)
            throws IOException {

        if (text == null) {

            return null;
        }

        String normalized =
                text.trim();

        if (normalized.isEmpty()
                || "UNKNOWN".equalsIgnoreCase(
                        normalized)
                || "N/A".equalsIgnoreCase(
                        normalized)) {

            return null;
        }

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

            if (Long.compareUnsigned(
                    value,
                    0xFFFFFFFFL) > 0) {

                throw new IOException(
                        "Valor fuera del rango RV32 para "
                                + field
                                + ": "
                                + text);
            }

            return value;

        } catch (NumberFormatException exception) {

            throw new IOException(
                    "Valor hexadecimal inválido para "
                            + field
                            + ": "
                            + text,
                    exception);
        }
    }
}