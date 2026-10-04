/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.minirv;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionException;

/**
 * Java client for the SIWA MiniRV JSON Lines
 * protocol implemented in Stage 20.15-F.
 *
 * Only one request is outstanding at a time.
 *
 * Interactive asynchronous execution belongs
 * to Stage 20.15-H.
 */
final class SiwaMiniRvProtocolClient
        implements AutoCloseable {

    static final String EXPECTED_PROTOCOL =
            "siwa-minirv-jsonl";

    static final int EXPECTED_PROTOCOL_VERSION =
            1;

    private final Process process;

    private final BufferedWriter writer;

    private final BufferedReader reader;

    private final StringBuilder stderr =
            new StringBuilder();

    private final Thread stderrThread;

    private long nextId =
            1L;

    private boolean closed;

    private SiwaMiniRvProtocolClient(
            Process process) {

        this.process =
                process;

        this.writer =
                new BufferedWriter(
                        new OutputStreamWriter(
                                process.getOutputStream(),
                                StandardCharsets.UTF_8));

        this.reader =
                new BufferedReader(
                        new InputStreamReader(
                                process.getInputStream(),
                                StandardCharsets.UTF_8));

        this.stderrThread =
                new Thread(
                        this::drainStderr,
                        "SIWA-MiniRV-stderr");

        this.stderrThread.setDaemon(
                true);

        this.stderrThread.start();
    }

    static SiwaMiniRvProtocolClient start(
            Path executable,
            Path workingDirectory)
            throws SiwaExecutionException {

        if (executable == null) {

            throw new SiwaExecutionException(
                    "La ruta del ejecutable "
                            + "SIWA MiniRV no está disponible.");
        }

        ProcessBuilder builder =
                new ProcessBuilder(
                        executable
                                .toAbsolutePath()
                                .normalize()
                                .toString(),
                        "--protocol");

        if (workingDirectory != null) {

            builder.directory(
                    workingDirectory
                            .toAbsolutePath()
                            .normalize()
                            .toFile());
        }

        try {

            return new SiwaMiniRvProtocolClient(
                    builder.start());

        } catch (IOException exception) {

            throw new SiwaExecutionException(
                    "No fue posible iniciar el proceso "
                            + "nativo SIWA MiniRV: "
                            + executable,
                    exception);
        }
    }

    synchronized HelloInfo hello()
            throws SiwaExecutionException {

        JsonObject response =
                request(
                        "hello",
                        null);

        String protocol =
                requireString(
                        response,
                        "protocol");

        int protocolVersion =
                Math.toIntExact(
                        requireLong(
                                response,
                                "protocol_version"));

        String backendVersion =
                requireString(
                        response,
                        "backend_version");

        String upstreamCommit =
                requireString(
                        response,
                        "upstream_commit");

        if (!EXPECTED_PROTOCOL.equals(
                protocol)) {

            throw new SiwaExecutionException(
                    "Protocolo SIWA MiniRV inesperado: '"
                            + protocol
                            + "'. Se esperaba '"
                            + EXPECTED_PROTOCOL
                            + "'.");
        }

        if (protocolVersion
                != EXPECTED_PROTOCOL_VERSION) {

            throw new SiwaExecutionException(
                    "Versión de protocolo SIWA MiniRV "
                            + "no soportada: "
                            + protocolVersion
                            + ". Se esperaba "
                            + EXPECTED_PROTOCOL_VERSION
                            + ".");
        }

        JsonObject capabilities =
                requireObject(
                        response,
                        "capabilities");

        requireCapability(
                capabilities,
                "load_binary",
                true);

        requireCapability(
                capabilities,
                "reset",
                true);

        requireCapability(
                capabilities,
                "step",
                true);

        requireCapability(
                capabilities,
                "run_bounded",
                true);

        requireCapability(
                capabilities,
                "read_registers",
                true);

        /*
         * Estas capacidades pertenecen a
         * Stage 20.15-H.
         */
        requireCapability(
                capabilities,
                "pause",
                false);

        requireCapability(
                capabilities,
                "continue",
                false);

        requireCapability(
                capabilities,
                "breakpoints",
                false);

        requireCapability(
                capabilities,
                "read_memory",
                false);

        return new HelloInfo(
                protocol,
                protocolVersion,
                backendVersion,
                upstreamCommit);
    }

    synchronized JsonObject load(
            Path binary)
            throws SiwaExecutionException {

        if (binary == null) {

            throw new SiwaExecutionException(
                    "program.bin no está disponible.");
        }

        return request(
                "load",
                json ->
                        json.addProperty(
                                "path",
                                binary
                                        .toAbsolutePath()
                                        .normalize()
                                        .toString()));
    }

    synchronized JsonObject reset()
            throws SiwaExecutionException {

        return request(
                "reset",
                null);
    }

    synchronized JsonObject step()
            throws SiwaExecutionException {

        return request(
                "step",
                null);
    }

    synchronized JsonObject run(
            long maxInstructions)
            throws SiwaExecutionException {

        if (maxInstructions <= 0L) {

            throw new SiwaExecutionException(
                    "El límite de instrucciones "
                            + "debe ser positivo.");
        }

        return request(
                "run",
                json ->
                        json.addProperty(
                                "max_instructions",
                                maxInstructions));
    }

    synchronized JsonObject state()
            throws SiwaExecutionException {

        return request(
                "state",
                null);
    }

    synchronized List<Long> registers()
            throws SiwaExecutionException {

        JsonObject response =
                request(
                        "registers",
                        null);

        JsonElement element =
                response.get(
                        "registers");

        if (element == null
                || !element.isJsonArray()) {

            throw malformed(
                    "La respuesta 'registers' "
                            + "no contiene un arreglo.");
        }

        JsonArray array =
                element.getAsJsonArray();

        if (array.size() != 32) {

            throw malformed(
                    "La respuesta 'registers' contiene "
                            + array.size()
                            + " registros en lugar de 32.");
        }

        List<Long> values =
                new ArrayList<>(32);

        for (JsonElement value
                : array) {

            values.add(
                    value.getAsLong());
        }

        return List.copyOf(
                values);
    }

    boolean isAlive() {

        return !closed
                && process.isAlive();
    }

    synchronized JsonObject request(
            String command,
            Consumer<JsonObject> customizer)
            throws SiwaExecutionException {

        ensureOpen();

        if (command == null
                || command.isBlank()) {

            throw new SiwaExecutionException(
                    "El comando del protocolo "
                            + "SIWA MiniRV no puede estar vacío.");
        }

        long id =
                nextId++;

        JsonObject request =
                new JsonObject();

        request.addProperty(
                "id",
                id);

        request.addProperty(
                "command",
                command);

        if (customizer != null) {

            customizer.accept(
                    request);
        }

        try {

            writer.write(
                    request.toString());

            writer.newLine();

            writer.flush();

            String line =
                    reader.readLine();

            if (line == null) {

                throw new SiwaExecutionException(
                        "SIWA MiniRV cerró stdout inesperadamente."
                                + stderrSuffix());
            }

            JsonElement parsed =
                    JsonParser.parseString(
                            line);

            if (!parsed.isJsonObject()) {

                throw malformed(
                        "La respuesta no es "
                                + "un objeto JSON: "
                                + line);
            }

            JsonObject response =
                    parsed.getAsJsonObject();

            long responseId =
                    requireLong(
                            response,
                            "id");

            if (responseId != id) {

                throw malformed(
                        "El id de respuesta "
                                + responseId
                                + " no coincide con "
                                + "el id solicitado "
                                + id
                                + ".");
            }

            JsonElement okElement =
                    response.get(
                            "ok");

            if (okElement == null
                    || !okElement.isJsonPrimitive()) {

                throw malformed(
                        "La respuesta no contiene "
                                + "el campo booleano 'ok'.");
            }

            if (!okElement.getAsBoolean()) {

                throw protocolError(
                        response);
            }

            return response;

        } catch (IOException exception) {

            throw new SiwaExecutionException(
                    "Fallo de E/S al comunicarse "
                            + "con SIWA MiniRV."
                            + stderrSuffix(),
                    exception);

        } catch (SiwaExecutionException exception) {

            throw exception;

        } catch (RuntimeException exception) {

            throw malformed(
                    "No fue posible decodificar "
                            + "la respuesta JSON: "
                            + exception.getMessage());
        }
    }

    @Override
    public synchronized void close()
            throws SiwaExecutionException {

        if (closed) {

            return;
        }

        SiwaExecutionException quitFailure =
                null;

        if (process.isAlive()) {

            try {

                request(
                        "quit",
                        null);

            } catch (SiwaExecutionException exception) {

                quitFailure =
                        exception;
            }
        }

        closed =
                true;

        try {

            writer.close();

        } catch (IOException ignored) {
        }

        try {

            reader.close();

        } catch (IOException ignored) {
        }

        if (process.isAlive()) {

            process.destroy();
        }

        if (quitFailure != null) {

            throw quitFailure;
        }
    }

    private void ensureOpen()
            throws SiwaExecutionException {

        if (closed) {

            throw new SiwaExecutionException(
                    "La sesión de protocolo "
                            + "SIWA MiniRV ya está cerrada.");
        }

        if (!process.isAlive()) {

            throw new SiwaExecutionException(
                    "El proceso nativo SIWA MiniRV "
                            + "ya no está activo."
                            + stderrSuffix());
        }
    }

    private void drainStderr() {

        try (BufferedReader errorReader =
                new BufferedReader(
                        new InputStreamReader(
                                process.getErrorStream(),
                                StandardCharsets.UTF_8))) {

            String line;

            while ((line =
                    errorReader.readLine())
                    != null) {

                synchronized (stderr) {

                    if (stderr.length() > 0) {

                        stderr.append(
                                System.lineSeparator());
                    }

                    stderr.append(
                            line);
                }
            }

        } catch (IOException ignored) {

            /*
             * Es normal durante el cierre del
             * proceso nativo.
             */
        }
    }

    private SiwaExecutionException protocolError(
            JsonObject response) {

        JsonObject error =
                response.has(
                        "error")
                        && response
                                .get("error")
                                .isJsonObject()
                                ? response
                                        .getAsJsonObject(
                                                "error")
                                : null;

        String code =
                error != null
                        && error.has(
                                "code")
                                ? error
                                        .get("code")
                                        .getAsString()
                                : "unknown_error";

        String message =
                error != null
                        && error.has(
                                "message")
                                ? error
                                        .get("message")
                                        .getAsString()
                                : "SIWA MiniRV devolvió "
                                        + "un error sin descripción.";

        return new SiwaExecutionException(
                "Error de protocolo SIWA MiniRV ["
                        + code
                        + "]: "
                        + message
                        + stderrSuffix());
    }

    private SiwaExecutionException malformed(
            String detail) {

        return new SiwaExecutionException(
                "Respuesta SIWA MiniRV "
                        + "mal formada: "
                        + detail
                        + stderrSuffix());
    }

    private String stderrSuffix() {

        synchronized (stderr) {

            if (stderr.length() == 0) {

                return "";
            }

            return " stderr nativo: "
                    + stderr;
        }
    }

    private static String requireString(
            JsonObject object,
            String field)
            throws SiwaExecutionException {

        JsonElement element =
                object.get(
                        field);

        if (element == null
                || !element.isJsonPrimitive()) {

            throw new SiwaExecutionException(
                    "La respuesta SIWA MiniRV "
                            + "no contiene el campo '"
                            + field
                            + "'.");
        }

        return element.getAsString();
    }

    private static long requireLong(
            JsonObject object,
            String field)
            throws SiwaExecutionException {

        JsonElement element =
                object.get(
                        field);

        if (element == null
                || !element.isJsonPrimitive()) {

            throw new SiwaExecutionException(
                    "La respuesta SIWA MiniRV "
                            + "no contiene el campo "
                            + "numérico '"
                            + field
                            + "'.");
        }

        try {

            return element.getAsLong();

        } catch (RuntimeException exception) {

            throw new SiwaExecutionException(
                    "El campo '"
                            + field
                            + "' no es un entero válido.",
                    exception);
        }
    }

    private static JsonObject requireObject(
            JsonObject object,
            String field)
            throws SiwaExecutionException {

        JsonElement element =
                object.get(
                        field);

        if (element == null
                || !element.isJsonObject()) {

            throw new SiwaExecutionException(
                    "La respuesta SIWA MiniRV "
                            + "no contiene el objeto '"
                            + field
                            + "'.");
        }

        return element.getAsJsonObject();
    }

    private static void requireCapability(
            JsonObject capabilities,
            String name,
            boolean expected)
            throws SiwaExecutionException {

        JsonElement element =
                capabilities.get(
                        name);

        if (element == null
                || !element.isJsonPrimitive()) {

            throw new SiwaExecutionException(
                    "SIWA MiniRV no reportó "
                            + "la capacidad '"
                            + name
                            + "'.");
        }

        boolean actual =
                element.getAsBoolean();

        if (actual != expected) {

            throw new SiwaExecutionException(
                    "La capacidad '"
                            + name
                            + "' fue reportada como "
                            + actual
                            + ", pero 20.15-G espera "
                            + expected
                            + ".");
        }
    }

    record HelloInfo(
            String protocol,
            int protocolVersion,
            String backendVersion,
            String upstreamCommit) {
    }
}