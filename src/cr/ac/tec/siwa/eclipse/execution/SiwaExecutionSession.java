/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.nio.file.Path;

import java.util.Map;

/**
 * Represents one prepared SIWA execution session.
 *
 * Stage 20.14-A.
 *
 * The same abstraction supports:
 *
 * - a persistent local SIWA MiniRV process;
 * - a manual VCS export/import workflow;
 * - a future remote execution backend.
 */
public interface SiwaExecutionSession
        extends AutoCloseable {

    String getId();

    SiwaExecutionBackend getBackend();

    SiwaExecutionRequest getRequest();

    SiwaExecutionState getState();

    // =========================================================
    // DIRECT EXECUTION
    // =========================================================

    default SiwaExecutionResult run()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.RUN);

        throw notImplemented(
                "run");
    }

    default void reset()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.RESET);

        throw notImplemented(
                "reset");
    }

    default void stop()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.STOP);

        throw notImplemented(
                "stop");
    }

    default void pause()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.PAUSE);

        throw notImplemented(
                "pause");
    }

    default void continueExecution()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.CONTINUE);

        throw notImplemented(
                "continue");
    }

    default void step()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.STEP);

        throw notImplemented(
                "step");
    }

    // =========================================================
    // ARCHITECTURAL STATE
    // =========================================================

    default Map<Integer, Long> readRegisters()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.READ_REGISTERS);

        throw notImplemented(
                "readRegisters");
    }

    default byte[] readMemory(
            long address,
            int length)
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.READ_MEMORY);

        throw notImplemented(
                "readMemory");
    }

    default void writeMemory(
            long address,
            byte[] data)
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.WRITE_MEMORY);

        throw notImplemented(
                "writeMemory");
    }

    // =========================================================
    // BREAKPOINTS
    // =========================================================

    default void setBreakpoint(
            long address)
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.PC_BREAKPOINTS);

        throw notImplemented(
                "setBreakpoint");
    }

    default void removeBreakpoint(
            long address)
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.PC_BREAKPOINTS);

        throw notImplemented(
                "removeBreakpoint");
    }

    // =========================================================
    // EXTERNAL BACKEND
    // =========================================================

    /**
     * Exports a prepared execution package.
     *
     * The first SiwaVcsBackend implementation will
     * use this operation.
     */
    default Path exportPackage(
            Path destinationDirectory)
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.EXPORT_PACKAGE);

        throw notImplemented(
                "exportPackage");
    }

    /**
     * Imports results produced by an external
     * execution environment.
     */
    default SiwaExecutionResult importResults(
            Path sourceDirectory)
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.IMPORT_RESULTS);

        throw notImplemented(
                "importResults");
    }

    // =========================================================
    // CAPABILITY CHECK
    // =========================================================

    private void requireCapability(
            SiwaExecutionCapability capability)
            throws SiwaExecutionException {

        SiwaExecutionBackend backend =
                getBackend();

        if (backend == null) {

            throw new SiwaExecutionException(
                    "The SIWA execution session is not "
                            + "associated with a backend.");
        }

        backend.requireCapability(
                capability);
    }

    private SiwaExecutionException notImplemented(
            String operation) {

        String backendName =
                getBackend() == null
                        ? "<unknown>"
                        : getBackend()
                                .getDisplayName();

        return new SiwaExecutionException(
                "Backend '"
                        + backendName
                        + "' advertises the required capability, "
                        + "but operation '"
                        + operation
                        + "' has not been implemented.");
    }

    // =========================================================
    // LIFECYCLE
    // =========================================================

    @Override
    void close()
            throws SiwaExecutionException;
}