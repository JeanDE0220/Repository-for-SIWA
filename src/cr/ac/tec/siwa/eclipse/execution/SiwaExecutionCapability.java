/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

/**
 * Define las capacidades que puede exponer un backend de ejecución SIWA.
 *
 * <p>Cada backend debe anunciar únicamente operaciones que realmente
 * implementa. Resolver un breakpoint de fuente a una dirección PC mediante
 * DWARF no implica por sí mismo soporte para pausa, paso o ejecución
 * controlada por breakpoints.
 */
public enum SiwaExecutionCapability {

    /**
     * El backend puede preparar un entorno de ejecución.
     */
    PREPARE,

    /**
     * El backend puede ejecutar directamente el programa.
     */
    RUN,

    /**
     * El backend puede restablecer el estado arquitectónico.
     */
    RESET,

    /**
     * El backend puede detener explícitamente la ejecución.
     */
    STOP,

    /**
     * El backend puede pausar una ejecución en curso.
     */
    PAUSE,

    /**
     * El backend puede continuar una ejecución pausada.
     */
    CONTINUE,

    /**
     * El backend puede ejecutar un paso arquitectónico.
     */
    STEP,

    /**
     * El backend puede exponer el banco de registros de propósito general.
     */
    READ_REGISTERS,

    /**
     * El backend puede leer memoria del objetivo.
     */
    READ_MEMORY,

    /**
     * El backend puede escribir memoria del objetivo.
     */
    WRITE_MEMORY,

    /**
     * El backend puede utilizar breakpoints expresados como direcciones PC.
     */
    PC_BREAKPOINTS,

    /**
     * El backend puede producir una traza arquitectónica normalizada.
     */
    TRACE,

    /**
     * El backend puede exportar un paquete para ejecución en un entorno
     * externo.
     *
     * <p>Este modo permite implementar un flujo VCS basado en
     * exportación e importación sin exigir ejecución remota automática.
     */
    EXPORT_PACKAGE,

    /**
     * El backend puede importar resultados producidos por un entorno externo.
     */
    IMPORT_RESULTS
}