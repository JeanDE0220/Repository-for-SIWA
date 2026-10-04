/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.minirv;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionBackend;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionException;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionRequest;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionResult;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionSession;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionState;

/**
 * One persistent SIWA MiniRV native
 * execution session.
 */
public final class SiwaMiniRvSession
        implements SiwaExecutionSession {

    public static final long DEFAULT_RUN_INSTRUCTIONS =
            1000L;

    public static final String OPTION_MAX_INSTRUCTIONS =
            "minirv.maxInstructions";

    private final SiwaMiniRvBackend backend;

    private final SiwaExecutionRequest request;

    private final SiwaMiniRvProtocolClient client;

    private final SiwaMiniRvExecutableLocator.Resolution
            executableResolution;

    private final SiwaMiniRvProtocolClient.HelloInfo hello;

    private final long runInstructionLimit;

    private SiwaExecutionState state =
            SiwaExecutionState.READY;

    private NativeState lastNativeState;

    private boolean closed;

    SiwaMiniRvSession(
            SiwaMiniRvBackend backend,
            SiwaExecutionRequest request,
            SiwaMiniRvProtocolClient client,
            SiwaMiniRvExecutableLocator.Resolution executableResolution,
            SiwaMiniRvProtocolClient.HelloInfo hello)
            throws SiwaExecutionException {

        this.backend =
                backend;

        this.request =
                request;

        this.client =
                client;

        this.executableResolution =
                executableResolution;

        this.hello =
                hello;

        this.runInstructionLimit =
                resolveRunInstructionLimit(
                        request);

        this.lastNativeState =
                parseState(
                        client.state());
    }

    @Override
    public String getId() {

        return request
                .getExecutionId();
    }

    @Override
    public SiwaExecutionBackend getBackend() {

        return backend;
    }

    @Override
    public SiwaExecutionRequest getRequest() {

        return request;
    }

    @Override
    public synchronized SiwaExecutionState
            getState() {

        return state;
    }

    public String getProtocolName() {

        return hello.protocol();
    }

    public int getProtocolVersion() {

        return hello.protocolVersion();
    }

    public String getBackendVersion() {

        return hello.backendVersion();
    }

    public String getUpstreamCommit() {

        return hello.upstreamCommit();
    }

    public java.nio.file.Path
            getNativeExecutable() {

        return executableResolution
                .executable();
    }

    public long getRunInstructionLimit() {

        return runInstructionLimit;
    }

    public synchronized NativeState
            getLastNativeState() {

        return lastNativeState;
    }

    @Override
    public synchronized SiwaExecutionResult run()
            throws SiwaExecutionException,
            InterruptedException {

        ensureUsable();

        state =
                SiwaExecutionState.RUNNING;

        JsonObject response;

        try {

            response =
                    client.run(
                            runInstructionLimit);

        } catch (SiwaExecutionException exception) {

            state =
                    SiwaExecutionState.FAILED;

            throw exception;
        }

        lastNativeState =
                parseState(
                        response);

        String reason =
                getString(
                        response,
                        "run_reason",
                        lastNativeState.reason());

        boolean success =
                isNonFailureStopReason(
                        reason);

        /*
         * STEP_LIMIT y WAITING_IO no cierran
         * la sesión.
         *
         * El proceso sigue disponible para
         * recibir más comandos.
         */
        state =
                success
                        ? SiwaExecutionState.READY
                        : SiwaExecutionState.STOPPED;

        long executed =
                getLong(
                        response,
                        "executed_instructions",
                        0L);

        String message =
                "SIWA MiniRV ejecutó "
                        + executed
                        + " instrucción(es); "
                        + "razón de parada: "
                        + reason
                        + ".";

        return new SiwaExecutionResult(
                backend.getId(),
                getId(),
                true,
                success,
                state,
                success ? 0 : 1,
                message,
                response.toString(),
                null,
                Map.of());
    }

    @Override
    public synchronized void reset()
            throws SiwaExecutionException,
            InterruptedException {

        ensureUsable();

        lastNativeState =
                parseState(
                        client.reset());

        state =
                SiwaExecutionState.READY;
    }

    @Override
    public synchronized void step()
            throws SiwaExecutionException,
            InterruptedException {

        ensureUsable();

        lastNativeState =
                parseState(
                        client.step());

        state =
                isNonFailureStopReason(
                        lastNativeState.reason())
                                ? SiwaExecutionState.READY
                                : SiwaExecutionState.STOPPED;
    }

    @Override
    public synchronized Map<Integer, Long>
            readRegisters()
            throws SiwaExecutionException,
            InterruptedException {

        ensureUsable();

        List<Long> values =
                client.registers();

        LinkedHashMap<Integer, Long> registers =
                new LinkedHashMap<>();

        for (int index = 0;
             index < values.size();
             index++) {

            registers.put(
                    index,
                    values.get(index));
        }

        return Map.copyOf(
                registers);
    }

    @Override
    public synchronized void close()
            throws SiwaExecutionException {

        if (closed) {

            return;
        }

        closed =
                true;

        try {

            client.close();

        } finally {

            state =
                    SiwaExecutionState.CLOSED;
        }
    }

    private void ensureUsable()
            throws SiwaExecutionException {

        if (closed
                || state
                        == SiwaExecutionState.CLOSED) {

            throw new SiwaExecutionException(
                    "La sesión SIWA MiniRV "
                            + "está cerrada.");
        }

        if (!client.isAlive()) {

            state =
                    SiwaExecutionState.FAILED;

            throw new SiwaExecutionException(
                    "El proceso nativo SIWA MiniRV "
                            + "ya no está activo.");
        }
    }

    private static long
            resolveRunInstructionLimit(
                    SiwaExecutionRequest request)
                    throws SiwaExecutionException {

        String text =
                request
                        .getOptions()
                        .get(
                                OPTION_MAX_INSTRUCTIONS);

        if (text == null
                || text.isBlank()) {

            return DEFAULT_RUN_INSTRUCTIONS;
        }

        try {

            long value =
                    Long.parseLong(
                            text.trim());

            if (value <= 0L) {

                throw new NumberFormatException(
                        "non-positive");
            }

            return value;

        } catch (NumberFormatException exception) {

            throw new SiwaExecutionException(
                    "Valor inválido para '"
                            + OPTION_MAX_INSTRUCTIONS
                            + "': "
                            + text,
                    exception);
        }
    }

    private static NativeState parseState(
            JsonObject response)
            throws SiwaExecutionException {

        JsonElement stateElement =
                response.get(
                        "state");

        if (stateElement == null
                || !stateElement.isJsonObject()) {

            throw new SiwaExecutionException(
                    "La respuesta SIWA MiniRV "
                            + "no contiene el objeto "
                            + "'state': "
                            + response);
        }

        JsonObject nativeState =
                stateElement.getAsJsonObject();

        return new NativeState(
                requireString(
                        nativeState,
                        "reason"),
                requireLong(
                        nativeState,
                        "retired_instructions"),
                requireLong(
                        nativeState,
                        "pc"),
                requireLong(
                        nativeState,
                        "last_instruction"),
                requireBoolean(
                        nativeState,
                        "trap_pending"),
                requireLong(
                        nativeState,
                        "mcause"),
                requireLong(
                        nativeState,
                        "mepc"),
                requireLong(
                        nativeState,
                        "mtval"),
                requireLong(
                        nativeState,
                        "mtime"),
                requireLong(
                        nativeState,
                        "mtimecmp"));
    }

    private static boolean
            isNonFailureStopReason(
                    String reason) {

        return "NONE".equals(
                reason)
                || "STEP_LIMIT".equals(
                        reason)
                || "WAITING_IO".equals(
                        reason);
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
                    "Falta el campo '"
                            + field
                            + "' en el estado "
                            + "SIWA MiniRV.");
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
                    "Falta el campo numérico '"
                            + field
                            + "' en el estado "
                            + "SIWA MiniRV.");
        }

        return element.getAsLong();
    }

    private static boolean requireBoolean(
            JsonObject object,
            String field)
            throws SiwaExecutionException {

        JsonElement element =
                object.get(
                        field);

        if (element == null
                || !element.isJsonPrimitive()) {

            throw new SiwaExecutionException(
                    "Falta el campo booleano '"
                            + field
                            + "' en el estado "
                            + "SIWA MiniRV.");
        }

        return element.getAsBoolean();
    }

    private static String getString(
            JsonObject object,
            String field,
            String defaultValue) {

        JsonElement element =
                object.get(
                        field);

        return element == null
                || !element.isJsonPrimitive()
                        ? defaultValue
                        : element.getAsString();
    }

    private static long getLong(
            JsonObject object,
            String field,
            long defaultValue) {

        JsonElement element =
                object.get(
                        field);

        return element == null
                || !element.isJsonPrimitive()
                        ? defaultValue
                        : element.getAsLong();
    }

    public record NativeState(
            String reason,
            long retiredInstructions,
            long pc,
            long lastInstruction,
            boolean trapPending,
            long mcause,
            long mepc,
            long mtval,
            long mtime,
            long mtimecmp) {
    }
}