/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

/**
 * Describe la representación utilizada por un artefacto ejecutable
 * hexadecimal opcional.
 *
 * <p>El formato específico requerido por el flujo VCS no se presupone:
 * debe utilizarse únicamente una representación cuya conversión haya
 * sido confirmada para dicho backend.
 */
public enum SiwaHexFormat {

    /**
     * No existe actualmente un artefacto hexadecimal.
     */
    NONE,

    /**
     * Representación estándar Intel HEX.
     */
    INTEL_HEX,

    /**
     * Representación hexadecimal confirmada específicamente para el
     * flujo VCS de SIWA.
     *
     * <p>Este valor debe utilizarse únicamente después de verificar el
     * formato real de conversión.
     */
    SIWA_VCS,

    /**
     * Existe un archivo hexadecimal, pero su formato no ha sido clasificado.
     */
    UNKNOWN
}