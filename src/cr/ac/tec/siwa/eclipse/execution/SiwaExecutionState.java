/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

/**
 * Define los estados del ciclo de vida de una sesión de ejecución SIWA.
 */
public enum SiwaExecutionState {

    /**
     * La sesión fue creada, pero todavía no se ha preparado.
     */
    CREATED,

    /**
     * El backend está preparando los recursos de ejecución.
     */
    PREPARING,

    /**
     * El backend está preparado y listo para ejecutar.
     */
    READY,

    /**
     * El programa se encuentra actualmente en ejecución.
     */
    RUNNING,

    /**
     * La ejecución se encuentra temporalmente pausada.
     */
    PAUSED,

    /**
     * La ejecución finalizó normalmente.
     */
    FINISHED,

    /**
     * La ejecución fue detenida explícitamente.
     */
    STOPPED,

    /**
     * La preparación o la ejecución produjo un fallo.
     */
    FAILED,

    /**
     * La sesión fue cerrada y ya no puede utilizarse.
     */
    CLOSED
}