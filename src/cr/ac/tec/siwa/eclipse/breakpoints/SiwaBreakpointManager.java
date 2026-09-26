/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.breakpoints;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;

import cr.ac.tec.siwa.eclipse.breakpoints
        .SiwaBreakpoint.ResolutionStatus;

/**
 * Manages persistent SIWA logical breakpoint /
 * test-point markers.
 *
 * Stage 20.13-D adds DWARF/ELF resolution metadata
 * without changing marker identity or source-level
 * breakpoint semantics.
 */
public final class SiwaBreakpointManager {

    /**
     * Existing marker ID.
     *
     * MUST NOT be changed because existing Eclipse
     * marker persistence depends on this identifier.
     */
    public static final String MARKER_ID =
            "cr.ac.tec.siwa.eclipse.siwaBreakpoint";

    public static final String ATTR_ENABLED =
            "cr.ac.tec.siwa.eclipse.breakpoint.enabled";

    // =========================================================
    // STAGE 20.13-D
    // DWARF ATTRIBUTES
    // =========================================================

    public static final String ATTR_DWARF_STATUS =
            "cr.ac.tec.siwa.eclipse.breakpoint.dwarfStatus";

    public static final String ATTR_DWARF_PCS =
            "cr.ac.tec.siwa.eclipse.breakpoint.dwarfPcs";

    public static final String ATTR_DWARF_PC_COUNT =
            "cr.ac.tec.siwa.eclipse.breakpoint.dwarfPcCount";

    public static final String ATTR_DWARF_ELF =
            "cr.ac.tec.siwa.eclipse.breakpoint.dwarfElf";

    public static final String ATTR_DWARF_MESSAGE =
            "cr.ac.tec.siwa.eclipse.breakpoint.dwarfMessage";

    private SiwaBreakpointManager() {
        // Utility class.
    }

    // =========================================================
    // ADD
    // =========================================================

    public static SiwaBreakpoint addBreakpoint(
            IFile file,
            int lineNumber)
            throws CoreException {

        validateLocation(
                file,
                lineNumber);

        IMarker existing =
                findMarker(
                        file,
                        lineNumber);

        /*
         * Same file + same line represents the same
         * logical point.
         */
        if (existing != null) {

            setMarkerEnabled(
                    existing,
                    true);

            return toBreakpoint(
                    existing);
        }

        IMarker marker =
                file.createMarker(
                        MARKER_ID);

        marker.setAttribute(
                IMarker.LINE_NUMBER,
                lineNumber);

        marker.setAttribute(
                ATTR_ENABLED,
                true);

        /*
         * A newly created breakpoint has not yet been
         * associated with the current ELF.
         */
        initializeResolutionAttributes(
                marker);

        marker.setAttribute(
                IMarker.MESSAGE,
                createMessage(
                        file,
                        lineNumber,
                        true));

        return toBreakpoint(
                marker);
    }

    // =========================================================
    // REMOVE
    // =========================================================

    public static void removeBreakpoint(
            SiwaBreakpoint breakpoint)
            throws CoreException {

        if (breakpoint == null) {

            return;
        }

        removeBreakpoint(
                breakpoint.getFile(),
                breakpoint.getLineNumber());
    }

    public static void removeBreakpoint(
            IFile file,
            int lineNumber)
            throws CoreException {

        IMarker marker =
                findMarker(
                        file,
                        lineNumber);

        if (marker != null
                && marker.exists()) {

            marker.delete();
        }
    }

    // =========================================================
    // ENABLE / DISABLE
    // =========================================================

    public static void setEnabled(
            SiwaBreakpoint breakpoint,
            boolean enabled)
            throws CoreException {

        if (breakpoint == null) {

            return;
        }

        IMarker marker =
                findMarker(
                        breakpoint.getFile(),
                        breakpoint.getLineNumber());

        if (marker == null) {

            throw new CoreException(
                    Status.error(
                            "SIWA logical breakpoint / test point "
                                    + "could not be found."));
        }

        setMarkerEnabled(
                marker,
                enabled);

        breakpoint.setEnabled(
                enabled);
    }

    public static void toggleBreakpoint(
            SiwaBreakpoint breakpoint)
            throws CoreException {

        if (breakpoint == null) {

            return;
        }

        setEnabled(
                breakpoint,
                !breakpoint.isEnabled());
    }

    private static void setMarkerEnabled(
            IMarker marker,
            boolean enabled)
            throws CoreException {

        marker.setAttribute(
                ATTR_ENABLED,
                enabled);

        IResource resource =
                marker.getResource();

        if (resource
                instanceof IFile file) {

            int line =
                    marker.getAttribute(
                            IMarker.LINE_NUMBER,
                            -1);

            marker.setAttribute(
                    IMarker.MESSAGE,
                    createMessage(
                            file,
                            line,
                            enabled));
        }
    }

    // =========================================================
    // QUERY
    // =========================================================

    public static List<SiwaBreakpoint> getBreakpoints(
            IProject project)
            throws CoreException {

        List<SiwaBreakpoint> result =
                new ArrayList<>();

        if (project == null
                || !project.isAccessible()) {

            return result;
        }

        IMarker[] markers =
                project.findMarkers(
                        MARKER_ID,
                        true,
                        IResource.DEPTH_INFINITE);

        for (IMarker marker : markers) {

            if (!marker.exists()) {

                continue;
            }

            IResource resource =
                    marker.getResource();

            if (!(resource
                    instanceof IFile)) {

                continue;
            }

            result.add(
                    toBreakpoint(
                            marker));
        }

        result.sort(
                Comparator
                        .comparing(
                                (SiwaBreakpoint breakpoint) ->
                                        breakpoint
                                                .getFile()
                                                .getProjectRelativePath()
                                                .toString())
                        .thenComparingInt(
                                SiwaBreakpoint
                                        ::getLineNumber));

        return result;
    }

    public static boolean hasBreakpoint(
            IFile file,
            int lineNumber)
            throws CoreException {

        return findMarker(
                file,
                lineNumber) != null;
    }

    public static void clearBreakpoints(
            IProject project)
            throws CoreException {

        if (project == null
                || !project.isAccessible()) {

            return;
        }

        project.deleteMarkers(
                MARKER_ID,
                true,
                IResource.DEPTH_INFINITE);
    }

    /**
     * Returns every persistent marker belonging to
     * the selected project.
     *
     * Used by Stage 20.13-D.
     */
    public static IMarker[] getBreakpointMarkers(
            IProject project)
            throws CoreException {

        if (project == null
                || !project.isAccessible()) {

            return new IMarker[0];
        }

        return project.findMarkers(
                MARKER_ID,
                true,
                IResource.DEPTH_INFINITE);
    }

    // =========================================================
    // STAGE 20.13-D
    // RESOLUTION METADATA
    // =========================================================

    /**
     * Persists one ELF/DWARF resolution result.
     */
    public static void setResolution(
            IMarker marker,
            ResolutionStatus status,
            List<Long> addresses,
            String elfPath,
            String message)
            throws CoreException {

        if (marker == null
                || !marker.exists()) {

            return;
        }

        ResolutionStatus effectiveStatus =
                status == null
                        ? ResolutionStatus.NOT_RESOLVED
                        : status;

        List<Long> effectiveAddresses =
                addresses == null
                        ? List.of()
                        : addresses;

        marker.setAttribute(
                ATTR_DWARF_STATUS,
                effectiveStatus.name());

        marker.setAttribute(
                ATTR_DWARF_PCS,
                formatAddressesForMarker(
                        effectiveAddresses));

        marker.setAttribute(
                ATTR_DWARF_PC_COUNT,
                effectiveAddresses.size());

        marker.setAttribute(
                ATTR_DWARF_ELF,
                elfPath == null
                        ? ""
                        : elfPath);

        marker.setAttribute(
                ATTR_DWARF_MESSAGE,
                message == null
                        ? ""
                        : message);
    }

    /**
     * Invalidates every previous PC resolution for
     * one project.
     *
     * This is important before rebuilding because PC
     * addresses from an older ELF must not be shown
     * as if they belonged to a new build.
     */
    public static void clearResolutions(
            IProject project,
            String message)
            throws CoreException {

        for (IMarker marker
                : getBreakpointMarkers(
                        project)) {

            if (!marker.exists()) {

                continue;
            }

            setResolution(
                    marker,
                    ResolutionStatus.NOT_RESOLVED,
                    List.of(),
                    "",
                    message);
        }
    }

    // =========================================================
    // MARKER RESOLUTION
    // =========================================================

    private static IMarker findMarker(
            IFile file,
            int lineNumber)
            throws CoreException {

        if (file == null
                || !file.exists()) {

            return null;
        }

        IMarker[] markers =
                file.findMarkers(
                        MARKER_ID,
                        true,
                        IResource.DEPTH_ZERO);

        for (IMarker marker : markers) {

            int markerLine =
                    marker.getAttribute(
                            IMarker.LINE_NUMBER,
                            -1);

            if (markerLine
                    == lineNumber) {

                return marker;
            }
        }

        return null;
    }

    /**
     * Converts the persistent Eclipse marker into the
     * complete logical breakpoint model.
     */
    private static SiwaBreakpoint toBreakpoint(
            IMarker marker)
            throws CoreException {

        IResource resource =
                marker.getResource();

        if (!(resource
                instanceof IFile file)) {

            throw new CoreException(
                    Status.error(
                            "SIWA logical breakpoint marker "
                                    + "is not associated with a file."));
        }

        int lineNumber =
                marker.getAttribute(
                        IMarker.LINE_NUMBER,
                        -1);

        boolean enabled =
                marker.getAttribute(
                        ATTR_ENABLED,
                        true);

        ResolutionStatus status =
                parseResolutionStatus(
                        marker.getAttribute(
                                ATTR_DWARF_STATUS,
                                ResolutionStatus
                                        .NOT_RESOLVED
                                        .name()));

        List<Long> addresses =
                parseAddresses(
                        marker.getAttribute(
                                ATTR_DWARF_PCS,
                                ""));

        String elfPath =
                marker.getAttribute(
                        ATTR_DWARF_ELF,
                        "");

        String resolutionMessage =
                marker.getAttribute(
                        ATTR_DWARF_MESSAGE,
                        "");

        return new SiwaBreakpoint(
                file,
                lineNumber,
                enabled,
                status,
                addresses,
                elfPath,
                resolutionMessage);
    }

    // =========================================================
    // INITIALIZATION
    // =========================================================

    private static void initializeResolutionAttributes(
            IMarker marker)
            throws CoreException {

        setResolution(
                marker,
                ResolutionStatus.NOT_RESOLVED,
                List.of(),
                "",
                "Build the SIWA ELF to resolve this "
                        + "logical point through DWARF.");
    }

    // =========================================================
    // PARSING
    // =========================================================

    private static ResolutionStatus
            parseResolutionStatus(
                    String value) {

        if (value == null
                || value.isBlank()) {

            return ResolutionStatus.NOT_RESOLVED;
        }

        try {

            return ResolutionStatus.valueOf(
                    value);

        } catch (IllegalArgumentException exception) {

            return ResolutionStatus.NOT_RESOLVED;
        }
    }

    private static List<Long> parseAddresses(
            String value) {

        if (value == null
                || value.isBlank()) {

            return List.of();
        }

        List<Long> addresses =
                new ArrayList<>();

        for (String token
                : value.split(
                        ",")) {

            Long address =
                    parseAddress(
                            token);

            if (address != null) {

                addresses.add(
                        address);
            }
        }

        return List.copyOf(
                addresses);
    }

    private static Long parseAddress(
            String text) {

        if (text == null
                || text.isBlank()) {

            return null;
        }

        String normalized =
                text.trim();

        if (normalized.startsWith(
                "0x")
                || normalized.startsWith(
                        "0X")) {

            normalized =
                    normalized.substring(
                            2);
        }

        try {

            return Long.parseUnsignedLong(
                    normalized,
                    16);

        } catch (NumberFormatException exception) {

            return null;
        }
    }

    private static String formatAddressesForMarker(
            List<Long> addresses) {

        if (addresses == null
                || addresses.isEmpty()) {

            return "";
        }

        StringBuilder builder =
                new StringBuilder();

        for (long address : addresses) {

            if (builder.length() > 0) {

                builder.append(
                        ",");
            }

            builder.append(
                    String.format(
                            "0x%08X",
                            address));
        }

        return builder.toString();
    }

    // =========================================================
    // VALIDATION
    // =========================================================

    private static void validateLocation(
            IFile file,
            int lineNumber)
            throws CoreException {

        if (file == null
                || !file.exists()) {

            throw new CoreException(
                    Status.error(
                            "Select an existing source file."));
        }

        if (!isSupportedSourceFile(
                file)) {

            throw new CoreException(
                    Status.error(
                            "SIWA logical breakpoints / test points "
                                    + "can currently be added only "
                                    + "to C or assembly source files."));
        }

        if (lineNumber <= 0) {

            throw new CoreException(
                    Status.error(
                            "Breakpoint line must be "
                                    + "greater than zero."));
        }

        int lineCount =
                countLines(
                        file);

        if (lineNumber > lineCount) {

            throw new CoreException(
                    Status.error(
                            "Breakpoint line "
                                    + lineNumber
                                    + " does not exist in file '"
                                    + file.getName()
                                    + "'."));
        }
    }

    private static boolean isSupportedSourceFile(
            IFile file) {

        String extension =
                file.getFileExtension();

        if (extension == null) {

            return false;
        }

        return extension.equalsIgnoreCase(
                "c")
                || extension.equalsIgnoreCase(
                        "s");
    }

    private static int countLines(
            IFile file)
            throws CoreException {

        int count =
                0;

        try (
            InputStream input =
                    file.getContents();

            BufferedReader reader =
                    new BufferedReader(
                            new InputStreamReader(
                                    input,
                                    StandardCharsets.UTF_8))
        ) {

            while (reader.readLine()
                    != null) {

                count++;
            }

        } catch (IOException exception) {

            throw new CoreException(
                    Status.error(
                            "Unable to read source file '"
                                    + file.getName()
                                    + "'.",
                            exception));
        }

        return count;
    }

    // =========================================================
    // MARKER MESSAGE
    // =========================================================

    private static String createMessage(
            IFile file,
            int lineNumber,
            boolean enabled) {

        return "SIWA logical breakpoint / test point - "
                + file.getName()
                + ":"
                + lineNumber
                + " ["
                + (enabled
                        ? "enabled"
                        : "disabled")
                + "] - source-level marker; "
                + "DWARF PC resolution available after "
                + "a successful ELF build; "
                + "no hardware halt.";
    }
}