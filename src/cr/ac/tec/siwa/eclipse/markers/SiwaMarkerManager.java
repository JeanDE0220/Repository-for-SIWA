/* Created by: Jean Paul Dobrosky Espinoza */
package cr.ac.tec.siwa.eclipse.markers;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;

import cr.ac.tec.siwa.eclipse.validation.SiwaDiagnostic;
import cr.ac.tec.siwa.eclipse.validation.SiwaDiagnosticType;

/**
 * Manages SIWA problem markers in Eclipse resources.
 */
public final class SiwaMarkerManager {

    /**
     * Identifier of the SIWA problem marker declared
     * in plugin.xml.
     */
    public static final String MARKER_ID =
            "cr.ac.tec.siwa.eclipse.problem";

    private SiwaMarkerManager() {
        // Utility class. No instances are required.
    }

    /**
     * Removes all SIWA markers associated with a file.
     *
     * @param file file whose SIWA markers will be removed
     * @throws CoreException if Eclipse cannot modify the resource
     */
    public static void clearMarkers(IFile file)
            throws CoreException {

        file.deleteMarkers(
                MARKER_ID,
                true,
                IResource.DEPTH_ZERO);
    }

    /**
     * Creates an Eclipse marker from a SIWA diagnostic.
     *
     * @param file file where the problem was detected
     * @param diagnostic SIWA diagnostic to display
     * @throws CoreException if Eclipse cannot create the marker
     */
    public static void createMarker(
            IFile file,
            SiwaDiagnostic diagnostic)
            throws CoreException {

        IMarker marker =
                file.createMarker(MARKER_ID);

        marker.setAttribute(
                IMarker.MESSAGE,
                diagnostic.getMessage());

        marker.setAttribute(
                IMarker.SEVERITY,
                toMarkerSeverity(
                        diagnostic.getType()));

        if (diagnostic.getLine() > 0) {

            marker.setAttribute(
                    IMarker.LINE_NUMBER,
                    diagnostic.getLine());
        }
    }

    /**
     * Converts a SIWA diagnostic severity into an
     * Eclipse marker severity.
     */
    private static int toMarkerSeverity(
            SiwaDiagnosticType type) {

        return switch (type) {

            case ERROR ->
                IMarker.SEVERITY_ERROR;

            case WARNING ->
                IMarker.SEVERITY_WARNING;

            case INFO ->
                IMarker.SEVERITY_INFO;
        };
    }
}