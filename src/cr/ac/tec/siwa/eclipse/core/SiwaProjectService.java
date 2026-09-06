//* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.core;

import java.util.Arrays;

import org.eclipse.cdt.core.CProjectNature;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.IResource;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.NullProgressMonitor;

import cr.ac.tec.siwa.eclipse.markers.SiwaMarkerManager;

/**
 * Provides operations for enabling and disabling
 * SIWA support in Eclipse projects.
 */
public final class SiwaProjectService {

    private SiwaProjectService() {
        // Utility class.
    }

    /**
     * Checks whether a project already has
     * SIWA support enabled.
     *
     * @param project Eclipse project
     * @return true if the SIWA nature is installed
     * @throws CoreException if the project description
     *         cannot be accessed
     */
    public static boolean isSiwaProject(
            IProject project)
            throws CoreException {

        return project != null
                && project.isAccessible()
                && project.hasNature(
                        SiwaProjectNature.NATURE_ID);
    }

    /**
     * Checks whether CDT C support is already
     * enabled for the project.
     *
     * @param project Eclipse project
     * @return true if the CDT C nature is installed
     * @throws CoreException if the project description
     *         cannot be accessed
     */
    public static boolean hasCdtSupport(
            IProject project)
            throws CoreException {

        return project != null
                && project.isAccessible()
                && project.hasNature(
                        CProjectNature.C_NATURE_ID);
    }

    /**
     * Enables SIWA support for a project.
     *
     * SIWA projects also require the CDT C nature
     * so that Eclipse can use the C/C++ editor,
     * indexing and Content Assist infrastructure.
     *
     * Adding the SIWA nature automatically causes
     * SiwaProjectNature.configure() to install the
     * SIWA Builder.
     *
     * @param project Eclipse project
     * @throws CoreException if the project cannot
     *         be modified
     */
    public static void enableSiwaSupport(
            IProject project)
            throws CoreException {

        if (project == null
                || !project.isAccessible()) {

            return;
        }

        /*
         * Ensure that the project is also recognized
         * as a C project by Eclipse CDT.
         *
         * This does NOT configure the SIWA GCC
         * toolchain.
         */
        ensureCdtSupport(
                project);

        /*
         * SIWA nature may already exist.
         *
         * CDT support is checked before this return
         * so projects created before Stage 15 can
         * also be upgraded automatically.
         */
        if (isSiwaProject(
                project)) {

            return;
        }

        IProjectDescription description =
                project.getDescription();

        String[] currentNatures =
                description.getNatureIds();

        String[] newNatures =
                Arrays.copyOf(
                        currentNatures,
                        currentNatures.length + 1);

        newNatures[currentNatures.length] =
                SiwaProjectNature.NATURE_ID;

        description.setNatureIds(
                newNatures);

        project.setDescription(
                description,
                null);
    }

    /**
     * Ensures that Eclipse CDT recognizes
     * the project as a C project.
     */
    private static void ensureCdtSupport(
            IProject project)
            throws CoreException {

        if (project.hasNature(
                CProjectNature.C_NATURE_ID)) {

            return;
        }

        CProjectNature.addCNature(
                project,
                new NullProgressMonitor());
    }

    /**
     * Disables SIWA support for a project.
     *
     * Removing the SIWA nature causes
     * SiwaProjectNature.deconfigure() to remove
     * the SIWA Builder.
     *
     * CDT C support is intentionally preserved.
     * Project-specific compatibility files under
     * .siwa/ are also preserved.
     *
     * Existing SIWA problem markers are removed
     * because they are no longer relevant once
     * SIWA support is disabled.
     *
     * @param project Eclipse project
     * @throws CoreException if the project cannot
     *         be modified
     */
    public static void disableSiwaSupport(
            IProject project)
            throws CoreException {

        if (project == null
                || !project.isAccessible()) {

            return;
        }

        IProjectDescription description =
                project.getDescription();

        String[] newNatures =
                Arrays.stream(
                        description.getNatureIds())
                .filter(nature ->
                        !nature.equals(
                                SiwaProjectNature.NATURE_ID))
                .toArray(String[]::new);

        description.setNatureIds(
                newNatures);

        project.setDescription(
                description,
                null);

        /*
         * Clear SIWA diagnostics that were generated
         * while SIWA support was enabled.
         *
         * This does NOT remove:
         *
         * - CDT C nature
         * - .siwa/functions.json
         * - .siwa/libraries.json
         */
        project.deleteMarkers(
                SiwaMarkerManager.MARKER_ID,
                true,
                IResource.DEPTH_INFINITE);
    }
}