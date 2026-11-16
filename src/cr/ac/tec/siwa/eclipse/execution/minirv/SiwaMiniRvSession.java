/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.minirv;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionBackend;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionException;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionRequest;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionResult;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionSession;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionState;

/**
 * Sesión persistente de ejecución y depuración para SIWA MiniRV.
 *
 * <p>Los breakpoints, Pause y Continue se orquestan intencionalmente en Java
 * sobre las operaciones {@code step/state} del protocolo versión 1.
 *
 * <p>{@code EBREAK} permanece como una trampa arquitectónica de SIWA y no se
 * transforma en un breakpoint del depurador.
 *
 * <p>La sesión conserva el último estado nativo, administra solicitudes
 * locales de pausa y detención y reconoce de forma controlada el lazo
 * terminal utilizado por los programas SIWA.
 */
public final class SiwaMiniRvSession
        implements SiwaExecutionSession {

    /** Límite predeterminado para una ejecución controlada. */
    public static final long DEFAULT_RUN_INSTRUCTIONS =
            10000L;

    /** Clave de opción utilizada para sobrescribir el límite de ejecución. */
    public static final String OPTION_MAX_INSTRUCTIONS =
            "minirv.maxInstructions";

    /** Codificación de la instrucción utilizada por el lazo terminal SIWA. */
    private static final long TERMINAL_LOOP_INSTRUCTION =
            0x0000006FL;

    /** Razón normalizada asignada cuando se reconoce el lazo terminal. */
    private static final String TERMINAL_LOOP_REASON =
            "TERMINAL_LOOP";

    private final SiwaMiniRvBackend backend;

    private final SiwaExecutionRequest request;

    private final SiwaMiniRvProtocolClient client;

    private final SiwaMiniRvExecutableLocator.Resolution
            executableResolution;

    private final SiwaMiniRvProtocolClient.HelloInfo hello;

    private final long runInstructionLimit;

    private final Set<Long> breakpointAddresses =
            new LinkedHashSet<>();

    private final AtomicBoolean pauseRequested =
            new AtomicBoolean(false);

    private final AtomicBoolean stopRequested =
            new AtomicBoolean(false);

    private volatile SiwaExecutionState state =
            SiwaExecutionState.READY;

    private volatile NativeState lastNativeState;

    private volatile Long lastBreakpointHit;

    private volatile boolean closed;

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

        this.breakpointAddresses.addAll(
                request.getBreakpointAddresses());

        this.lastNativeState =
                parseState(
                        client.state());
    }

    @Override
    public String getId() {

        return request.getExecutionId();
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
    public SiwaExecutionState getState() {

        return state;
    }

    public String getBackendVersion() {

        return hello.backendVersion();
    }

    public String getUpstreamCommit() {

        return hello.upstreamCommit();
    }

    public String getProtocolName() {

        return hello.protocol();
    }

    public int getProtocolVersion() {

        return hello.protocolVersion();
    }

    public java.nio.file.Path getNativeExecutable() {

        return executableResolution.executable();
    }

    public long getRunInstructionLimit() {

        return runInstructionLimit;
    }

    public NativeState getLastNativeState() {

        return lastNativeState;
    }

    public synchronized int getBreakpointCount() {

        return breakpointAddresses.size();
    }

    public synchronized Set<Long> getBreakpointAddresses() {

        return Set.copyOf(
                breakpointAddresses);
    }

    /**
     * Ejecuta de forma controlada hasta el límite configurado o hasta una
     * condición de parada.
     */
    @Override
    public SiwaExecutionResult run()
            throws SiwaExecutionException,
            InterruptedException {

        ensureUsable();
        ensureNotRunning();

        pauseRequested.set(false);
        stopRequested.set(false);

        return runControlledBounded(
                runInstructionLimit);
    }

    /**
     * Ejecuta mediante pasos individuales, respetando pausa, detención,
     * breakpoints y reconocimiento del lazo terminal.
     */
    private SiwaExecutionResult runControlledBounded(
            long maxInstructions)
            throws SiwaExecutionException,
            InterruptedException {

        state =
                SiwaExecutionState.RUNNING;

        long executed =
                0L;

        boolean suppressCurrentBreakpoint =
                shouldSuppressCurrentBreakpoint();

        lastBreakpointHit =
                null;

        while (executed
                < maxInstructions) {

            if (stopRequested.get()) {

                markLocalReason(
                        "STOP");

                state =
                        SiwaExecutionState.STOPPED;

                break;
            }

            if (pauseRequested.get()) {

                markLocalReason(
                        "PAUSE");

                state =
                        SiwaExecutionState.PAUSED;

                break;
            }

            if (!suppressCurrentBreakpoint
                    && hasBreakpointAtCurrentPc()) {

                lastBreakpointHit =
                        lastNativeState.pc();

                markLocalReason(
                        "BREAKPOINT");

                state =
                        SiwaExecutionState.PAUSED;

                break;
            }

            suppressCurrentBreakpoint =
                    false;

            long previousPc =
                    lastNativeState == null
                            ? -1L
                            : lastNativeState.pc();

            JsonObject response =
                    client.step();

            boolean advanced =
                    getBoolean(
                            response,
                            "advanced",
                            false);

            NativeState parsedState =
                    parseState(
                            response);

            lastNativeState =
                    normalizeTerminalLoop(
                            previousPc,
                            advanced,
                            parsedState);

            if (advanced) {

                executed++;
            }

            if (!advanced
                    || !"NONE".equals(
                            lastNativeState.reason())) {

                state =
                        stateForStopReason(
                                lastNativeState.reason());

                break;
            }
        }

        if (executed
                >= maxInstructions
                && state
                        == SiwaExecutionState.RUNNING) {

            markLocalReason(
                    "STEP_LIMIT");

            state =
                    SiwaExecutionState.READY;
        }

        String reason =
                lastNativeState == null
                        ? "NONE"
                        : lastNativeState.reason();

        boolean success =
                isNonFailureStopReason(
                        reason)
                        || "PAUSE".equals(
                                reason)
                        || "STOP".equals(
                                reason);

        return new SiwaExecutionResult(
                backend.getId(),
                getId(),
                true,
                success,
                state,
                success ? 0 : 1,
                "SIWA MiniRV ejecutó "
                        + executed
                        + " instrucción(es) bajo control Eclipse; razón: "
                        + reason
                        + ".",
                "",
                null,
                Map.of());
    }

    /** Restablece la imagen cargada y actualiza el último estado nativo. */
    @Override
    public void reset()
            throws SiwaExecutionException,
            InterruptedException {

        ensureUsable();
        ensureNotRunning();

        pauseRequested.set(false);
        stopRequested.set(false);

        lastBreakpointHit =
                null;

        lastNativeState =
                parseState(
                        client.reset());

        state =
                SiwaExecutionState.PAUSED;
    }

    /** Solicita la detención de la ejecución actual. */
    @Override
    public void stop()
            throws SiwaExecutionException,
            InterruptedException {

        ensureUsable();

        stopRequested.set(
                true);

        pauseRequested.set(
                true);

        if (state
                != SiwaExecutionState.RUNNING) {

            markLocalReason(
                    "STOP");

            state =
                    SiwaExecutionState.STOPPED;
        }
    }

    /** Solicita una pausa al finalizar el paso arquitectónico en curso. */
    @Override
    public void pause()
            throws SiwaExecutionException,
            InterruptedException {

        ensureUsable();

        pauseRequested.set(
                true);

        if (state
                != SiwaExecutionState.RUNNING) {

            markLocalReason(
                    "PAUSE");

            state =
                    SiwaExecutionState.PAUSED;
        }
    }

    /**
     * Continúa la ejecución mediante pasos controlados hasta una condición
     * de parada, pausa, breakpoint o solicitud de detención.
     */
    @Override
    public void continueExecution()
            throws SiwaExecutionException,
            InterruptedException {

        ensureUsable();
        ensureNotRunning();

        if (state
                == SiwaExecutionState.STOPPED
                || state
                        == SiwaExecutionState.FAILED) {

            throw new SiwaExecutionException(
                    "La sesión SIWA MiniRV está detenida. "
                            + "Use Reset antes de continuar.");
        }

        pauseRequested.set(false);
        stopRequested.set(false);

        state =
                SiwaExecutionState.RUNNING;

        boolean suppressCurrentBreakpoint =
                shouldSuppressCurrentBreakpoint();

        lastBreakpointHit =
                null;

        while (true) {

            if (Thread
                    .currentThread()
                    .isInterrupted()) {

                pauseRequested.set(
                        true);

                markLocalReason(
                        "PAUSE");

                state =
                        SiwaExecutionState.PAUSED;

                throw new InterruptedException(
                        "SIWA MiniRV continue interrupted.");
            }

            if (stopRequested.get()) {

                markLocalReason(
                        "STOP");

                state =
                        SiwaExecutionState.STOPPED;

                return;
            }

            if (pauseRequested.get()) {

                markLocalReason(
                        "PAUSE");

                state =
                        SiwaExecutionState.PAUSED;

                return;
            }

            if (!suppressCurrentBreakpoint
                    && hasBreakpointAtCurrentPc()) {

                lastBreakpointHit =
                        lastNativeState.pc();

                markLocalReason(
                        "BREAKPOINT");

                state =
                        SiwaExecutionState.PAUSED;

                return;
            }

            suppressCurrentBreakpoint =
                    false;

            long previousPc =
                    lastNativeState == null
                            ? -1L
                            : lastNativeState.pc();

            JsonObject response =
                    client.step();

            boolean advanced =
                    getBoolean(
                            response,
                            "advanced",
                            false);

            NativeState parsedState =
                    parseState(
                            response);

            lastNativeState =
                    normalizeTerminalLoop(
                            previousPc,
                            advanced,
                            parsedState);

            if (!advanced
                    || !"NONE".equals(
                            lastNativeState.reason())) {

                state =
                        stateForStopReason(
                                lastNativeState.reason());

                return;
            }
        }
    }

    /** Ejecuta exactamente un paso arquitectónico controlado. */
    @Override
    public void step()
            throws SiwaExecutionException,
            InterruptedException {

        ensureUsable();
        ensureNotRunning();

        pauseRequested.set(false);
        stopRequested.set(false);

        lastBreakpointHit =
                null;

        long previousPc =
                lastNativeState == null
                        ? -1L
                        : lastNativeState.pc();

        JsonObject response =
                client.step();

        boolean advanced =
                getBoolean(
                        response,
                        "advanced",
                        false);

        NativeState parsedState =
                parseState(
                        response);

        lastNativeState =
                normalizeTerminalLoop(
                        previousPc,
                        advanced,
                        parsedState);

        if (advanced
                && "NONE".equals(
                        lastNativeState.reason())) {

            state =
                    SiwaExecutionState.PAUSED;

            return;
        }

        state =
                stateForStopReason(
                        lastNativeState.reason());
    }

    /** Lee y normaliza los registros enteros de la sesión. */
    @Override
    public Map<Integer, Long> readRegisters()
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

    /** Agrega un breakpoint de PC validado al conjunto local. */
    @Override
    public synchronized void setBreakpoint(
            long address)
            throws SiwaExecutionException,
            InterruptedException {

        ensureUsable();

        validateBreakpointAddress(
                address);

        breakpointAddresses.add(
                address);
    }

    /** Elimina un breakpoint de PC del conjunto local. */
    @Override
    public synchronized void removeBreakpoint(
            long address)
            throws SiwaExecutionException,
            InterruptedException {

        ensureUsable();

        breakpointAddresses.remove(
                address);

        if (lastBreakpointHit != null
                && lastBreakpointHit.longValue()
                        == address) {

            lastBreakpointHit =
                    null;
        }
    }

    /**
     * Lee directamente un CSR mediante el cliente de protocolo.
     *
     * @param address dirección arquitectónica del CSR
     * @return valor leído
     */
    public long readCsr(
            int address)
            throws SiwaExecutionException {

        ensureUsable();

        return client.readCsr(
                address);
    }

    /** Cierra la sesión y libera el proceso nativo asociado. */
    @Override
    public void close()
            throws SiwaExecutionException {

        if (closed) {

            return;
        }

        stopRequested.set(
                true);

        pauseRequested.set(
                true);

        closed =
                true;

        try {

            client.close();

        } finally {

            state =
                    SiwaExecutionState.CLOSED;
        }
    }

    private boolean shouldSuppressCurrentBreakpoint() {

        return lastBreakpointHit != null
                && lastNativeState != null
                && lastNativeState.pc()
                        == lastBreakpointHit.longValue();
    }

    private synchronized boolean
            hasBreakpointAtCurrentPc() {

        return lastNativeState != null
                && breakpointAddresses.contains(
                        lastNativeState.pc());
    }

    private void markLocalReason(
            String reason) {

        if (lastNativeState != null) {

            lastNativeState =
                    lastNativeState.withReason(
                            reason);
        }
    }

    private void ensureUsable()
            throws SiwaExecutionException {

        if (closed
                || state
                        == SiwaExecutionState.CLOSED) {

            throw new SiwaExecutionException(
                    "La sesión SIWA MiniRV está cerrada.");
        }

        if (!client.isAlive()) {

            state =
                    SiwaExecutionState.FAILED;

            throw new SiwaExecutionException(
                    "El proceso nativo SIWA MiniRV "
                            + "ya no está activo.");
        }
    }

    private void ensureNotRunning()
            throws SiwaExecutionException {

        if (state
                == SiwaExecutionState.RUNNING) {

            throw new SiwaExecutionException(
                    "La sesión SIWA MiniRV está ejecutándose. "
                            + "Solicite Pause primero.");
        }
    }

    private static void validateBreakpointAddress(
            long address)
            throws SiwaExecutionException {

        if (address < 0L
                || address > 0x000007FCL
                || (address & 0x3L) != 0L) {

            throw new SiwaExecutionException(
                    String.format(
                            "Breakpoint PC inválido: 0x%08X. "
                                    + "Debe estar alineado a 4 bytes "
                                    + "dentro de FETCH local.",
                            address & 0xFFFFFFFFL));
        }
    }

    /** Resuelve y valida el límite de instrucciones solicitado. */
    private static long resolveRunInstructionLimit(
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
                    "Valor inválido para la opción '"
                            + OPTION_MAX_INSTRUCTIONS
                            + "': "
                            + text,
                    exception);
        }
    }

    /** Convierte el objeto JSON de estado al registro {@link NativeState}. */
    private static NativeState parseState(
            JsonObject response)
            throws SiwaExecutionException {

        JsonElement stateElement =
                response.get(
                        "state");

        if (stateElement == null
                || !stateElement.isJsonObject()) {

            throw new SiwaExecutionException(
                    "La respuesta SIWA MiniRV no contiene "
                            + "un objeto state: "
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

    /**
     * Reconoce el lazo terminal únicamente cuando la ejecución avanzó, no
     * existe trampa pendiente, la razón nativa sigue siendo {@code NONE},
     * el PC permanece en la misma dirección y la última instrucción es
     * {@code 0x0000006F}.
     *
     * <p>No basta con observar una instrucción JAL: deben cumplirse todas las
     * condiciones anteriores para asignar {@code TERMINAL_LOOP}.
     */
    private static NativeState normalizeTerminalLoop(
            long previousPc,
            boolean advanced,
            NativeState currentState) {

        if (!advanced
                || currentState == null
                || previousPc < 0L
                || !"NONE".equals(
                        currentState.reason())
                || currentState.trapPending()) {

            return currentState;
        }

        long normalizedPreviousPc =
                previousPc
                        & 0xFFFFFFFFL;

        long normalizedCurrentPc =
                currentState.pc()
                        & 0xFFFFFFFFL;

        long normalizedInstruction =
                currentState.lastInstruction()
                        & 0xFFFFFFFFL;

        if (normalizedPreviousPc
                == normalizedCurrentPc
                && normalizedInstruction
                        == TERMINAL_LOOP_INSTRUCTION) {

            return currentState.withReason(
                    TERMINAL_LOOP_REASON);
        }

        return currentState;
    }

    /**
     * Convierte una razón de parada nativa o local al estado de sesión
     * correspondiente.
     */
    private static SiwaExecutionState
            stateForStopReason(
                    String reason) {

        if ("WAITING_IO".equals(reason)
                || "BREAKPOINT".equals(reason)
                || "PAUSE".equals(reason)) {

            return SiwaExecutionState.PAUSED;
        }

        if ("NONE".equals(reason)
                || "STEP_LIMIT".equals(reason)
                || TERMINAL_LOOP_REASON.equals(reason)) {

            return SiwaExecutionState.READY;
        }

        if ("STOP".equals(reason)) {

            return SiwaExecutionState.STOPPED;
        }

        return SiwaExecutionState.STOPPED;
    }

    /** Indica si una razón de parada se considera terminación no fallida. */
    private static boolean isNonFailureStopReason(
            String reason) {

        return "NONE".equals(reason)
                || "STEP_LIMIT".equals(reason)
                || TERMINAL_LOOP_REASON.equals(reason)
                || "WAITING_IO".equals(reason)
                || "BREAKPOINT".equals(reason)
                || "PAUSE".equals(reason)
                || "STOP".equals(reason);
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
                    "Falta el campo string '"
                            + field
                            + "' en el estado SIWA MiniRV.");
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
                            + "' en el estado SIWA MiniRV.");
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
                            + "' en el estado SIWA MiniRV.");
        }

        return element.getAsBoolean();
    }

    private static boolean getBoolean(
            JsonObject object,
            String field,
            boolean defaultValue) {

        JsonElement element =
                object.get(
                        field);

        return element == null
                || !element.isJsonPrimitive()
                        ? defaultValue
                        : element.getAsBoolean();
    }

    /**
     * Estado arquitectónico normalizado recibido del proceso nativo.
     */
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

        public NativeState withReason(
                String newReason) {

            return new NativeState(
                    newReason,
                    retiredInstructions,
                    pc,
                    lastInstruction,
                    trapPending,
                    mcause,
                    mepc,
                    mtval,
                    mtime,
                    mtimecmp);
        }
    }
}