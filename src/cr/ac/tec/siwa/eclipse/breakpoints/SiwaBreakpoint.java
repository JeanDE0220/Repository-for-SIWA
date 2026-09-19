/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.breakpoints;

import java.util.Objects;

import org.eclipse.core.resources.IFile;

/**
 * Represents a SIWA logical breakpoint / test point.
 *
 * Current SIWA breakpoint semantics:
 *
 * - Source-level logical marker.
 * - Associated with a workspace source file.
 * - Associated with a source line.
 * - Can be enabled or disabled.
 * - Persists through Eclipse resource markers.
 *
 * IMPORTANT:
 *
 * This object does NOT represent a hardware debugger
 * breakpoint and does NOT imply that the SIWA core can
 * be halted at the selected source line.
 *
 * The current SIWA RTL implements EBREAK as an
 * architectural BREAKPOINT trap.
 *
 * No RISC-V Debug Module, DMI, halt/resume or
 * single-step backend is currently associated with
 * these source-level points.
 *
 * A future execution backend may resolve:
 *
 * source line
 *      ->
 * ELF / DWARF
 *      ->
 * PC address
 *      ->
 * simulation instrumentation
 */
public final class SiwaBreakpoint {

    /**
     * User-visible breakpoint kind.
     */
    public static final String KIND_LABEL =
            "Logical breakpoint / test point";

    /**
     * Current execution semantics.
     */
    public static final String EXECUTION_SEMANTICS =
            "Source-level marker only";

    /**
     * Current hardware-debug semantics.
     */
    public static final String HARDWARE_SEMANTICS =
            "No hardware halt is currently associated "
                    + "with this point";

    /**
     * Current architectural EBREAK behavior.
     */
    public static final String EBREAK_SEMANTICS =
            "EBREAK generates a BREAKPOINT trap";

    /**
     * Possible future backend path.
     */
    public static final String FUTURE_BACKEND =
            "Source line -> ELF/DWARF -> PC -> "
                    + "simulation instrumentation";

    private final IFile file;

    private final int lineNumber;

    private boolean enabled;

    /**
     * Creates an enabled SIWA logical breakpoint /
     * test point.
     *
     * @param file source file
     * @param lineNumber source line, starting at 1
     */
    public SiwaBreakpoint(
            IFile file,
            int lineNumber) {

        this(
                file,
                lineNumber,
                true);
    }

    /**
     * Creates a SIWA logical breakpoint / test point.
     *
     * @param file source file
     * @param lineNumber source line, starting at 1
     * @param enabled initial point state
     */
    public SiwaBreakpoint(
            IFile file,
            int lineNumber,
            boolean enabled) {

        if (file == null) {

            throw new IllegalArgumentException(
                    "Breakpoint file cannot be null.");
        }

        if (lineNumber <= 0) {

            throw new IllegalArgumentException(
                    "Breakpoint line must be greater than zero.");
        }

        this.file =
                file;

        this.lineNumber =
                lineNumber;

        this.enabled =
                enabled;
    }

    /**
     * Returns the source file associated with
     * this logical point.
     */
    public IFile getFile() {

        return file;
    }

    /**
     * Returns the source line.
     *
     * Line numbers start at 1.
     */
    public int getLineNumber() {

        return lineNumber;
    }

    /**
     * Returns whether this logical point is enabled.
     *
     * Enabled means that the point is active for a
     * future execution/instrumentation backend.
     *
     * It does not mean that a hardware debug trigger
     * is currently active.
     */
    public boolean isEnabled() {

        return enabled;
    }

    /**
     * Enables or disables this logical point.
     */
    public void setEnabled(
            boolean enabled) {

        this.enabled =
                enabled;
    }

    /**
     * Enables this logical point.
     */
    public void enable() {

        enabled =
                true;
    }

    /**
     * Disables this logical point.
     */
    public void disable() {

        enabled =
                false;
    }

    /**
     * Returns the semantic type shown by the UI.
     */
    public String getKindLabel() {

        return KIND_LABEL;
    }

    /**
     * Two SIWA logical points are equal when they
     * reference the same workspace file and source
     * line.
     *
     * Enabled state is intentionally not part of
     * point identity.
     */
    @Override
    public boolean equals(
            Object object) {

        if (this == object) {

            return true;
        }

        if (!(object
                instanceof SiwaBreakpoint other)) {

            return false;
        }

        return lineNumber
                == other.lineNumber
                && file.equals(
                        other.file);
    }

    /**
     * Hash code follows the same identity rule
     * used by equals().
     */
    @Override
    public int hashCode() {

        return Objects.hash(
                file,
                lineNumber);
    }

    /**
     * Human-readable representation.
     */
    @Override
    public String toString() {

        return file.getProjectRelativePath()
                + ":"
                + lineNumber
                + " [logical/test point, "
                + (enabled
                        ? "enabled"
                        : "disabled")
                + "]";
    }
}