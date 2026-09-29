/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

/**
 * Lifecycle state of one SIWA execution session.
 *
 * Stage 20.14-A.
 */
public enum SiwaExecutionState {

    /**
     * Session was created but has not yet been
     * prepared.
     */
    CREATED,

    /**
     * Backend is preparing execution resources.
     */
    PREPARING,

    /**
     * Backend is prepared and ready.
     */
    READY,

    /**
     * Program is currently running.
     */
    RUNNING,

    /**
     * Execution is currently paused.
     */
    PAUSED,

    /**
     * Execution completed normally.
     */
    FINISHED,

    /**
     * Execution was explicitly stopped.
     */
    STOPPED,

    /**
     * Execution or preparation failed.
     */
    FAILED,

    /**
     * Session has been closed and can no longer be
     * used.
     */
    CLOSED
}