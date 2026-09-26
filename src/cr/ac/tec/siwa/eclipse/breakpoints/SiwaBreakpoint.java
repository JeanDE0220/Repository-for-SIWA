/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.breakpoints;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import org.eclipse.core.resources.IFile;

/**
 * Represents a SIWA logical breakpoint / test point.
 *
 * Current semantics:
 *
 * - Source-level logical marker.
 * - Associated with a workspace source file.
 * - Associated with a source line.
 * - Can be enabled or disabled.
 * - Persists through Eclipse resource markers.
 *
 * Stage 20.13-D:
 *
 * A logical point may additionally be resolved
 * against DWARF information from the current ELF.
 *
 * Example:
 *
 * main.c : 6
 *      ->
 * 0x00000040
 * 0x00000050
 *
 * IMPORTANT:
 *
 * A resolved PC address does NOT mean that SIWA
 * currently provides hardware halt/debug support.
 */
public final class SiwaBreakpoint {

    public static final String KIND_LABEL =
            "Logical breakpoint / test point";

    public static final String EXECUTION_SEMANTICS =
            "Source-level marker resolved through ELF/DWARF";

    public static final String HARDWARE_SEMANTICS =
            "No hardware halt is currently associated "
                    + "with this point";

    public static final String EBREAK_SEMANTICS =
            "EBREAK generates a BREAKPOINT trap";

    public static final String FUTURE_BACKEND =
            "Source line -> ELF/DWARF -> PC -> "
                    + "simulation instrumentation";

    /**
     * DWARF resolution state.
     */
    public enum ResolutionStatus {

        /**
         * No current ELF/DWARF resolution has been
         * performed for this logical point.
         */
        NOT_RESOLVED,

        /**
         * At least one PC address was obtained from
         * the current ELF DWARF information.
         */
        RESOLVED,

        /**
         * Resolution was attempted, but the selected
         * source line currently has no PC association.
         */
        UNRESOLVED
    }

    private final IFile file;

    private final int lineNumber;

    private boolean enabled;

    private final ResolutionStatus resolutionStatus;

    private final List<Long> pcAddresses;

    private final String elfPath;

    private final String resolutionMessage;

    /**
     * Creates an enabled logical point without a
     * current DWARF resolution.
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
     * Creates a logical point without a current
     * DWARF resolution.
     */
    public SiwaBreakpoint(
            IFile file,
            int lineNumber,
            boolean enabled) {

        this(
                file,
                lineNumber,
                enabled,
                ResolutionStatus.NOT_RESOLVED,
                List.of(),
                "",
                "");
    }

    /**
     * Complete breakpoint constructor.
     */
    public SiwaBreakpoint(
            IFile file,
            int lineNumber,
            boolean enabled,
            ResolutionStatus resolutionStatus,
            List<Long> pcAddresses,
            String elfPath,
            String resolutionMessage) {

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

        this.resolutionStatus =
                resolutionStatus == null
                        ? ResolutionStatus.NOT_RESOLVED
                        : resolutionStatus;

        this.pcAddresses =
                pcAddresses == null
                        ? List.of()
                        : List.copyOf(
                                pcAddresses);

        this.elfPath =
                elfPath == null
                        ? ""
                        : elfPath;

        this.resolutionMessage =
                resolutionMessage == null
                        ? ""
                        : resolutionMessage;
    }

    // =========================================================
    // SOURCE
    // =========================================================

    public IFile getFile() {

        return file;
    }

    public int getLineNumber() {

        return lineNumber;
    }

    // =========================================================
    // ENABLED STATE
    // =========================================================

    public boolean isEnabled() {

        return enabled;
    }

    public void setEnabled(
            boolean enabled) {

        this.enabled =
                enabled;
    }

    public void enable() {

        enabled =
                true;
    }

    public void disable() {

        enabled =
                false;
    }

    // =========================================================
    // SEMANTICS
    // =========================================================

    public String getKindLabel() {

        return KIND_LABEL;
    }

    // =========================================================
    // STAGE 20.13-D
    // DWARF RESOLUTION
    // =========================================================

    public ResolutionStatus getResolutionStatus() {

        return resolutionStatus;
    }

    public boolean isResolved() {

        return resolutionStatus
                == ResolutionStatus.RESOLVED
                && !pcAddresses.isEmpty();
    }

    public List<Long> getPcAddresses() {

        return pcAddresses;
    }

    public int getPcAddressCount() {

        return pcAddresses.size();
    }

    public String getElfPath() {

        return elfPath;
    }

    public String getResolutionMessage() {

        return resolutionMessage;
    }

    public String getResolutionLabel() {

        return switch (resolutionStatus) {

            case RESOLVED ->
                    "Resolved";

            case UNRESOLVED ->
                    "Unresolved";

            case NOT_RESOLVED ->
                    "Not resolved";
        };
    }

    public String getFormattedPcAddresses() {

        if (pcAddresses.isEmpty()) {

            return "-";
        }

        return pcAddresses
                .stream()
                .map(
                        SiwaBreakpoint::formatAddress)
                .collect(
                        Collectors.joining(
                                ", "));
    }

    private static String formatAddress(
            long address) {

        return String.format(
                "0x%08X",
                address);
    }

    // =========================================================
    // IDENTITY
    // =========================================================

    /**
     * Breakpoint identity continues to be only:
     *
     * file + line.
     *
     * ELF/DWARF state is deliberately not part of
     * breakpoint identity.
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

    @Override
    public int hashCode() {

        return Objects.hash(
                file,
                lineNumber);
    }

    @Override
    public String toString() {

        return file.getProjectRelativePath()
                + ":"
                + lineNumber
                + " [logical/test point, "
                + (enabled
                        ? "enabled"
                        : "disabled")
                + ", "
                + getResolutionLabel()
                + "]";
    }
}