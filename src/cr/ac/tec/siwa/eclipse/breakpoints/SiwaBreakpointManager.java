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

/**
 * Manages SIWA breakpoints using persistent
 * Eclipse resource markers.
 *
 * Breakpoints are identified by:
 *
 * - workspace file
 * - source line
 *
 * Enabled state is stored as marker metadata.
 */
public final class SiwaBreakpointManager {

    /**
     * Persistent marker type declared in plugin.xml.
     */
    public static final String MARKER_ID =
            "cr.ac.tec.siwa.eclipse.siwaBreakpoint";

    /**
     * Marker attribute used to store
     * enabled/disabled state.
     */
    public static final String ATTR_ENABLED =
            "cr.ac.tec.siwa.eclipse.breakpoint.enabled";

    private SiwaBreakpointManager() {
        // Utility class.
    }

    // =========================================================
    // ADD
    // =========================================================

    /**
     * Adds an enabled SIWA breakpoint.
     *
     * If the breakpoint already exists,
     * the existing breakpoint is enabled
     * instead of creating a duplicate.
     *
     * @param file source file
     * @param lineNumber source line, starting at 1
     * @return breakpoint model
     * @throws CoreException if the location is invalid
     */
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

        marker.setAttribute(
                IMarker.MESSAGE,
                createMessage(
                        file,
                        lineNumber,
                        true));

        return new SiwaBreakpoint(
                file,
                lineNumber,
                true);
    }

    // =========================================================
    // REMOVE
    // =========================================================

    /**
     * Removes one SIWA breakpoint.
     */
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

    /**
     * Removes the breakpoint at a file and line.
     */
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

    /**
     * Enables or disables one breakpoint.
     */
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
                            "SIWA breakpoint could not be found."));
        }

        setMarkerEnabled(
                marker,
                enabled);

        breakpoint.setEnabled(
                enabled);
    }

    /**
     * Toggles enabled/disabled state.
     */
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

    /**
     * Updates marker state and message.
     */
    private static void setMarkerEnabled(
            IMarker marker,
            boolean enabled)
            throws CoreException {

        marker.setAttribute(
                ATTR_ENABLED,
                enabled);

        IResource resource =
                marker.getResource();

        if (resource instanceof IFile file) {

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

    /**
     * Returns all SIWA breakpoints belonging
     * to a project.
     */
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

            if (!(resource instanceof IFile)) {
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
                                SiwaBreakpoint::getLineNumber));

        return result;
    }

    /**
     * Checks whether the location already has
     * a SIWA breakpoint.
     */
    public static boolean hasBreakpoint(
            IFile file,
            int lineNumber)
            throws CoreException {

        return findMarker(
                file,
                lineNumber) != null;
    }

    /**
     * Removes every SIWA breakpoint in a project.
     */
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

    // =========================================================
    // MARKER RESOLUTION
    // =========================================================

    /**
     * Finds the marker associated with one
     * file and source line.
     */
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

            if (markerLine == lineNumber) {
                return marker;
            }
        }

        return null;
    }

    /**
     * Converts an Eclipse marker into
     * the SIWA breakpoint model.
     */
    private static SiwaBreakpoint toBreakpoint(
            IMarker marker)
            throws CoreException {

        IResource resource =
                marker.getResource();

        if (!(resource instanceof IFile file)) {

            throw new CoreException(
                    Status.error(
                            "SIWA breakpoint marker is not "
                                    + "associated with a file."));
        }

        int lineNumber =
                marker.getAttribute(
                        IMarker.LINE_NUMBER,
                        -1);

        boolean enabled =
                marker.getAttribute(
                        ATTR_ENABLED,
                        true);

        return new SiwaBreakpoint(
                file,
                lineNumber,
                enabled);
    }

    // =========================================================
    // VALIDATION
    // =========================================================

    /**
     * Validates file and source line.
     */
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
                            "SIWA breakpoints can currently "
                                    + "be added only to C or "
                                    + "assembly source files."));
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

    /**
     * Current Stage 17 supports executable
     * C and assembly source files.
     *
     * Header files are intentionally excluded
     * because they do not directly represent
     * executable source locations.
     */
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

    /**
     * Counts physical source lines.
     */
    private static int countLines(
            IFile file)
            throws CoreException {

        int count = 0;

        try (
            InputStream input =
                    file.getContents();

            BufferedReader reader =
                    new BufferedReader(
                            new InputStreamReader(
                                    input,
                                    StandardCharsets.UTF_8))
        ) {

            while (reader.readLine() != null) {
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
    // MESSAGE
    // =========================================================

    private static String createMessage(
            IFile file,
            int lineNumber,
            boolean enabled) {

        return "SIWA breakpoint - "
                + file.getName()
                + ":"
                + lineNumber
                + " ["
                + (enabled
                        ? "enabled"
                        : "disabled")
                + "]";
    }
}