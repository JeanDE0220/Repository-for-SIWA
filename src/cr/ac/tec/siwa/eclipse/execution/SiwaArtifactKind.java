/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

/**
 * Identifies one executable artifact belonging to
 * a SIWA build.
 *
 * Stage 20.14-C.
 *
 * ELF is always the authoritative artifact.
 *
 * The remaining files are derived representations
 * or metadata associated with the same build.
 */
public enum SiwaArtifactKind {

    /**
     * Authoritative executable and debug artifact.
     */
    ELF,

    /**
     * Flat binary image derived from the ELF.
     */
    BIN,

    /**
     * Optional hexadecimal representation.
     *
     * Its exact format must be described by
     * SiwaHexFormat.
     */
    HEX,

    /**
     * GNU linker map.
     */
    MAP,

    /**
     * Source/disassembly listing generated through
     * objdump.
     */
    LISTING,

    /**
     * Machine-readable metadata describing the
     * executable artifact bundle.
     */
    MANIFEST
}