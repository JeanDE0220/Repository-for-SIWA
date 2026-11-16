/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Proporciona operaciones para habilitar y deshabilitar el soporte
 * SIWA en proyectos Eclipse.
 *
 * <p>El servicio administra la naturaleza SIWA y garantiza que los
 * proyectos habilitados cuenten también con la naturaleza C de CDT,
 * necesaria para utilizar el editor C/C++, el indexado y Content Assist.
 *
 * <p>Al deshabilitar SIWA se conserva el soporte CDT y la configuración
 * específica almacenada bajo {@code .siwa}, mientras que se eliminan
 * los marcadores de diagnóstico propios de SIWA.
 */
public final class SiwaProjectService {

    private SiwaProjectService() {
        // Clase de utilidad; no requiere instancias.
    }

    /**
     * Comprueba si un proyecto tiene habilitado el soporte SIWA.
     *
     * @param project proyecto Eclipse que se desea consultar
     * @return {@code true} si la naturaleza SIWA está instalada
     * @throws CoreException si no puede consultarse la descripción del proyecto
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
     * Comprueba si el proyecto tiene habilitado el soporte C de CDT.
     *
     * @param project proyecto Eclipse que se desea consultar
     * @return {@code true} si la naturaleza C de CDT está instalada
     * @throws CoreException si no puede consultarse la descripción del proyecto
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
     * Habilita el soporte SIWA para un proyecto Eclipse.
     *
     * <p>Los proyectos SIWA también requieren la naturaleza C de CDT
     * para utilizar el editor C/C++, el indexado y la infraestructura
     * de Content Assist.
     *
     * <p>Al agregar la naturaleza SIWA, Eclipse invoca automáticamente
     * {@link SiwaProjectNature#configure()}, que instala el constructor SIWA.
     *
     * @param project proyecto Eclipse que se desea habilitar
     * @throws CoreException si el proyecto no puede modificarse
     */
    public static void enableSiwaSupport(
            IProject project)
            throws CoreException {

        if (project == null
                || !project.isAccessible()) {

            return;
        }

        /*
         * Garantizar que Eclipse CDT también reconozca el proyecto
         * como un proyecto C.
         *
         * Esta operación NO configura el toolchain GCC de SIWA.
         */
        ensureCdtSupport(
                project);

        /*
         * La naturaleza SIWA puede existir previamente.
         *
         * El soporte CDT se comprueba antes de este retorno para que
         * proyectos creados con configuraciones anteriores también
         * puedan actualizarse automáticamente.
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
     * Garantiza que Eclipse CDT reconozca el proyecto como un proyecto C.
     *
     * @param project proyecto que se desea comprobar o actualizar
     * @throws CoreException si Eclipse no puede agregar la naturaleza C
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
     * Deshabilita el soporte SIWA de un proyecto.
     *
     * <p>La eliminación de la naturaleza SIWA provoca que
     * {@link SiwaProjectNature#deconfigure()} retire el constructor SIWA.
     *
     * <p>La naturaleza C de CDT se conserva intencionalmente. También se
     * mantienen los archivos de compatibilidad específicos del proyecto
     * almacenados bajo {@code .siwa/}.
     *
     * <p>Los marcadores de problemas SIWA existentes se eliminan porque
     * dejan de ser relevantes una vez deshabilitado el soporte SIWA.
     *
     * @param project proyecto Eclipse que se desea modificar
     * @throws CoreException si el proyecto no puede modificarse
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
         * Eliminar los diagnósticos SIWA generados mientras el soporte
         * se encontraba habilitado.
         *
         * Esta operación NO elimina:
         *
         * - la naturaleza C de CDT
         * - .siwa/functions.json
         * - .siwa/libraries.json
         */
        project.deleteMarkers(
                SiwaMarkerManager.MARKER_ID,
                true,
                IResource.DEPTH_INFINITE);
    }
}