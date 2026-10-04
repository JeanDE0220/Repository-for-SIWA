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
 * Java-side JSON Lines client for the native
 * SIWA MiniRV control protocol.
 *
 * Stage 20.15-H keeps protocol version 1.
 *
 * Important:
 *
 * - The native process remains independent from Eclipse.
 * - stdout is reserved for JSON Lines.
 * - stderr is consumed separately.
 * - Only one request is outstanding at a time.
 * - Native pause/continue/breakpoints remain unsupported.
 * - Eclipse implements those higher-level controls using step/state.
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

    private final StringBuilder standardError =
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
                        this::drainStandardError,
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

    /**
     * Performs the protocol handshake and verifies
     * exactly the native capabilities implemented
     * by Stage 20.15-F.
     *
     * Pause, continue and breakpoints remain false
     * at native protocol level. Stage 20.15-H
     * implements them in the Eclipse layer.
     */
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
                requireInt(
                        response,
                        "protocol_version");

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

        requireCapability(
                capabilities,
                "read_csr",
                true);

        /*
         * These are deliberately false in the
         * native process.
         *
         * Stage 20.15-H implements them in Java
         * by orchestrating repeated step/state
         * operations.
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

    /**
     * Loads the raw program.bin image into the
     * persistent native SIWA MiniRV process.
     */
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

    /**
     * Resets the already loaded image.
     */
    synchronized JsonObject reset()
            throws SiwaExecutionException {

        return request(
                "reset",
                null);
    }

    /**
     * Executes exactly one architectural step.
     */
    synchronized JsonObject step()
            throws SiwaExecutionException {

        return request(
                "step",
                null);
    }

    /**
     * Executes a bounded native run.
     *
     * Stage 20.15-G uses this for the simple
     * "Ejecutar con SIWA MiniRV" command.
     *
     * Stage 20.15-H controlled Continue instead
     * uses repeated step() calls in Java.
     */
    synchronized JsonObject run(
            long maxInstructions)
            throws SiwaExecutionException {

        if (maxInstructions <= 0L) {

            throw new SiwaExecutionException(
                    "El límite de instrucciones "
                            + "debe ser mayor que cero.");
        }

        return request(
                "run",
                json ->
                        json.addProperty(
                                "max_instructions",
                                maxInstructions));
    }

    /**
     * Returns the current architectural state.
     */
    synchronized JsonObject state()
            throws SiwaExecutionException {

        return request(
                "state",
                null);
    }

    /**
     * Reads all 32 architectural integer registers.
     */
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

            throw malformedResponse(
                    "La respuesta 'registers' "
                            + "no contiene un arreglo.");
        }

        JsonArray array =
                element.getAsJsonArray();

        if (array.size() != 32) {

            throw malformedResponse(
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

    /**
     * Reads one architectural integer register.
     *
     * The native protocol already implemented
     * this command in Stage 20.15-F.
     */
    synchronized long readRegister(
            int index)
            throws SiwaExecutionException {

        if (index < 0
                || index >= 32) {

            throw new SiwaExecutionException(
                    "Índice de registro inválido: "
                            + index
                            + ". Debe estar entre 0 y 31.");
        }

        JsonObject response =
                request(
                        "read_register",
                        json ->
                                json.addProperty(
                                        "index",
                                        index));

        return requireLong(
                response,
                "value");
    }

    /**
     * Reads a SIWA CSR through the native
     * protocol command:
     *
     * {
     *   "command":"read_csr",
     *   "address":...
     * }
     *
     * This method is required by Stage 20.15-H.
     */
    synchronized long readCsr(
            int address)
            throws SiwaExecutionException {

        if (address < 0
                || address > 0x0FFF) {

            throw new SiwaExecutionException(
                    String.format(
                            "Dirección CSR inválida: 0x%X. "
                                    + "Debe ser una dirección "
                                    + "de 12 bits.",
                            address));
        }

        JsonObject response =
                request(
                        "read_csr",
                        json ->
                                json.addProperty(
                                        "address",
                                        address));

        return requireLong(
                response,
                "value");
    }

    /**
     * Returns the last functional UART packet
     * emitted by SIWA MiniRV.
     */
    synchronized JsonObject uartTx()
            throws SiwaExecutionException {

        return request(
                "uart_tx",
                null);
    }

    /**
     * Queues a functional UART response.
     *
     * Kept here because the native protocol
     * already supports it, although the debug
     * UI does not expose it yet.
     */
    synchronized JsonObject queueUartRx(
            int destination,
            int source,
            int opcode,
            long address,
            long data)
            throws SiwaExecutionException {

        return request(
                "queue_uart_rx",
                json -> {

                    json.addProperty(
                            "destination",
                            destination);

                    json.addProperty(
                            "source",
                            source);

                    json.addProperty(
                            "opcode",
                            opcode);

                    json.addProperty(
                            "address",
                            address);

                    json.addProperty(
                            "data",
                            data);
                });
    }

    /**
     * Sends one request and waits synchronously
     * for the corresponding JSONL response.
     */
    synchronized JsonObject request(
            String command,
            Consumer<JsonObject> customizer)
            throws SiwaExecutionException {

        ensureOpen();

        if (command == null
                || command.isBlank()) {

            throw new SiwaExecutionException(
                    "El comando SIWA MiniRV "
                            + "no puede estar vacío.");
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
                        "SIWA MiniRV cerró stdout "
                                + "inesperadamente."
                                + stderrSuffix());
            }

            JsonElement parsed =
                    JsonParser.parseString(
                            line);

            if (!parsed.isJsonObject()) {

                throw malformedResponse(
                        "La respuesta no es un objeto JSON: "
                                + line);
            }

            JsonObject response =
                    parsed.getAsJsonObject();

            long responseId =
                    requireLong(
                            response,
                            "id");

            if (responseId != id) {

                throw malformedResponse(
                        "El id de respuesta "
                                + responseId
                                + " no coincide con el id solicitado "
                                + id
                                + ".");
            }

            JsonElement okElement =
                    response.get(
                            "ok");

            if (okElement == null
                    || !okElement.isJsonPrimitive()) {

                throw malformedResponse(
                        "La respuesta no contiene "
                                + "el campo booleano 'ok'.");
            }

            boolean ok =
                    okElement.getAsBoolean();

            if (!ok) {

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

            throw malformedResponse(
                    "No fue posible decodificar "
                            + "la respuesta JSON: "
                            + exception.getMessage());
        }
    }

    /**
     * Returns the stderr accumulated so far.
     */
    String getStandardErrorSnapshot() {

        synchronized (standardError) {

            return standardError.toString();
        }
    }

    /**
     * True while the protocol client and native
     * process are both still active.
     */
    boolean isAlive() {

        return !closed
                && process.isAlive();
    }

    /**
     * Closes the protocol session.
     *
     * Whenever possible, `quit` is sent before
     * destroying the native process.
     */
    @Override
    public synchronized void close()
            throws SiwaExecutionException {

        if (closed) {

            return;
        }

        SiwaExecutionException failure =
                null;

        if (process.isAlive()) {

            try {

                request(
                        "quit",
                        null);

            } catch (SiwaExecutionException exception) {

                failure =
                        exception;
            }
        }

        closed =
                true;

        try {

            writer.close();

        } catch (IOException ignored) {

            /*
             * Native process teardown continues.
             */
        }

        try {

            reader.close();

        } catch (IOException ignored) {

            /*
             * Native process teardown continues.
             */
        }

        if (process.isAlive()) {

            process.destroy();
        }

        if (failure != null) {

            throw failure;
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

    /**
     * Reads native stderr independently from
     * stdout so that stdout remains valid JSONL.
     */
    private void drainStandardError() {

        try (BufferedReader errorReader =
                new BufferedReader(
                        new InputStreamReader(
                                process.getErrorStream(),
                                StandardCharsets.UTF_8))) {

            String line;

            while ((line =
                    errorReader.readLine())
                    != null) {

                synchronized (standardError) {

                    if (standardError.length() > 0) {

                        standardError.append(
                                System.lineSeparator());
                    }

                    standardError.append(
                            line);
                }
            }

        } catch (IOException ignored) {

            /*
             * The native process may close stderr
             * during normal shutdown.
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

    private SiwaExecutionException malformedResponse(
            String detail) {

        return new SiwaExecutionException(
                "Respuesta SIWA MiniRV mal formada: "
                        + detail
                        + stderrSuffix());
    }

    private String stderrSuffix() {

        String stderr =
                getStandardErrorSnapshot();

        if (stderr.isBlank()) {

            return "";
        }

        return " stderr nativo: "
                + stderr;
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
                            + "no contiene el campo string '"
                            + field
                            + "'.");
        }

        return element.getAsString();
    }

    private static int requireInt(
            JsonObject object,
            String field)
            throws SiwaExecutionException {

        return Math.toIntExact(
                requireLong(
                        object,
                        field));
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
                            + "no contiene el campo numérico '"
                            + field
                            + "'.");
        }

        try {

            return element.getAsLong();

        } catch (RuntimeException exception) {

            throw new SiwaExecutionException(
                    "El campo '"
                            + field
                            + "' no contiene "
                            + "un entero válido.",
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

    /**
     * Validates one capability returned by hello.
     */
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
                    "La capacidad nativa '"
                            + name
                            + "' fue reportada como "
                            + actual
                            + ", pero esta integración esperaba "
                            + expected
                            + ".");
        }
    }

    /**
     * Immutable result of the native hello
     * handshake.
     */
    record HelloInfo(
            String protocol,
            int protocolVersion,
            String backendVersion,
            String upstreamCommit) {
    }
}