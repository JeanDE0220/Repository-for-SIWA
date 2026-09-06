/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.validation;

import java.util.Collections;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Status;

import cr.ac.tec.siwa.eclipse.build.SiwaBuilder;
import cr.ac.tec.siwa.eclipse.core.SiwaProjectNature;
import cr.ac.tec.siwa.eclipse.markers.SiwaMarkerManager;

/**
 * Provides manual validation operations for SIWA projects.
 *
 * This service allows the user interface to explicitly
 * execute SIWA validation without depending exclusively
 * on Eclipse automatic builds.
 */
public final class SiwaProjectValidationService {

    private SiwaProjectValidationService() {
        // Utility class.
    }

    /**
     * Runs a full SIWA validation on the specified project.
     *
     * @param project SIWA project
     * @param monitor Eclipse progress monitor
     * @return validation result summary
     * @throws CoreException if validation cannot be executed
     */
    public static ValidationResult validateProject(
            IProject project,
            IProgressMonitor monitor)
            throws CoreException {

        if (project == null
                || !project.isAccessible()) {

            throw new CoreException(
                    Status.error(
                            "The selected project is not accessible."));
        }

        if (!project.hasNature(
                SiwaProjectNature.NATURE_ID)) {

            throw new CoreException(
                    Status.error(
                            "The selected project does not have "
                                    + "SIWA support enabled."));
        }

        /*
         * Execute only the SIWA Builder.
         */
        project.build(
                IncrementalProjectBuilder.FULL_BUILD,
                SiwaBuilder.BUILDER_ID,
                Collections.emptyMap(),
                monitor);

        /*
         * Collect the SIWA markers created by
         * the validation process.
         */
        IMarker[] markers =
                project.findMarkers(
                        SiwaMarkerManager.MARKER_ID,
                        true,
                        IResource.DEPTH_INFINITE);

        int errors = 0;
        int warnings = 0;
        int infos = 0;

        for (IMarker marker : markers) {

            int severity =
                    marker.getAttribute(
                            IMarker.SEVERITY,
                            IMarker.SEVERITY_INFO);

            switch (severity) {

                case IMarker.SEVERITY_ERROR:
                    errors++;
                    break;

                case IMarker.SEVERITY_WARNING:
                    warnings++;
                    break;

                default:
                    infos++;
                    break;
            }
        }

        return new ValidationResult(
                errors,
                warnings,
                infos);
    }

    /**
     * Summary of a SIWA project validation.
     *
     * @param errors number of errors
     * @param warnings number of warnings
     * @param infos number of informational diagnostics
     */
    public record ValidationResult(
            int errors,
            int warnings,
            int infos) {

        /**
         * Returns the total number of SIWA diagnostics.
         *
         * @return total diagnostics
         */
        public int total() {

            return errors
                    + warnings
                    + infos;
        }
    }
}
