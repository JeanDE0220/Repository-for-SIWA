/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.breakpoints;

import java.util.Objects;

import org.eclipse.core.resources.IFile;

/**
 * Represents a basic SIWA breakpoint or test point.
 *
 * A SIWA breakpoint is currently defined by:
 *
 * - Source file
 * - Source line
 * - Enabled/disabled state
 *
 * This class does not implement GDB or hardware
 * debugging. It only represents the breakpoint
 * information managed by the SIWA Eclipse Plugin.
 */
public final class SiwaBreakpoint {

    private final IFile file;

    private final int lineNumber;

    private boolean enabled;

    /**
     * Creates an enabled SIWA breakpoint.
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
     * Creates a SIWA breakpoint.
     *
     * @param file source file
     * @param lineNumber source line, starting at 1
     * @param enabled initial breakpoint state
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
     * Returns the source file associated
     * with the breakpoint.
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
     * Returns whether the breakpoint
     * is currently enabled.
     */
    public boolean isEnabled() {

        return enabled;
    }

    /**
     * Enables or disables the breakpoint.
     */
    public void setEnabled(
            boolean enabled) {

        this.enabled =
                enabled;
    }

    /**
     * Enables the breakpoint.
     */
    public void enable() {

        enabled =
                true;
    }

    /**
     * Disables the breakpoint.
     */
    public void disable() {

        enabled =
                false;
    }

    /**
     * Two SIWA breakpoints are considered equal
     * when they point to the same workspace file
     * and source line.
     *
     * Enabled state is intentionally not part
     * of breakpoint identity.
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
     * Human-readable breakpoint representation.
     */
    @Override
    public String toString() {

        return file.getProjectRelativePath()
                + ":"
                + lineNumber
                + " ["
                + (enabled
                        ? "enabled"
                        : "disabled")
                + "]";
    }
}