/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

/**
 * Capabilities that may be exposed by a SIWA
 * execution backend.
 *
 * Stage 20.14-A.
 *
 * A backend must advertise only capabilities that
 * it actually implements.
 *
 * In particular, resolving a source breakpoint to
 * a PC address through DWARF does not automatically
 * imply that an execution backend supports pause,
 * step or breakpoint-controlled execution.
 */
public enum SiwaExecutionCapability {

    /**
     * Backend can prepare an execution environment.
     */
    PREPARE,

    /**
     * Backend can directly execute the program.
     */
    RUN,

    /**
     * Backend can reset the architectural state.
     */
    RESET,

    /**
     * Backend can explicitly stop execution.
     */
    STOP,

    /**
     * Backend can pause a running execution.
     */
    PAUSE,

    /**
     * Backend can continue a paused execution.
     */
    CONTINUE,

    /**
     * Backend can execute one architectural step.
     */
    STEP,

    /**
     * Backend can expose the general-purpose
     * register file.
     */
    READ_REGISTERS,

    /**
     * Backend can read target memory.
     */
    READ_MEMORY,

    /**
     * Backend can write target memory.
     */
    WRITE_MEMORY,

    /**
     * Backend can consume PC-address breakpoints.
     */
    PC_BREAKPOINTS,

    /**
     * Backend can produce a normalized architectural
     * execution trace.
     */
    TRACE,

    /**
     * Backend can export a package for execution in
     * an external environment.
     *
     * The initial VCS backend will use this mode.
     */
    EXPORT_PACKAGE,

    /**
     * Backend can import results produced by an
     * external environment.
     */
    IMPORT_RESULTS
}
