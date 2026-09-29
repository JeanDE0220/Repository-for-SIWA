/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

/**
 * Describes the representation used by an optional
 * hexadecimal executable artifact.
 *
 * Stage 20.14-A.
 *
 * The VCS SIWA format is intentionally not assumed
 * until the real school simulation flow has been
 * confirmed.
 */
public enum SiwaHexFormat {

    /**
     * No hexadecimal artifact is currently present.
     */
    NONE,

    /**
     * Standard Intel HEX representation.
     */
    INTEL_HEX,

    /**
     * Hexadecimal representation specifically
     * confirmed for the SIWA VCS flow.
     *
     * This value must only be used after the actual
     * conversion format is verified.
     */
    SIWA_VCS,

    /**
     * A hexadecimal file exists but its format has
     * not been classified.
     */
    UNKNOWN
}