/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Ejecuta la validación manual de un proyecto SIWA desde Eclipse.
 * Invoca el constructor SIWA y resume los marcadores de diagnóstico
 * generados por la validación, sin depender solo del build automático.
 */
public final class SiwaProjectValidationService {

    /** Constructor privado de clase utilitaria. */
    private SiwaProjectValidationService() {
        // Clase utilitaria.
    }

    /**
     * Ejecuta una validación completa mediante el constructor SIWA.
     *
     * @param project proyecto Eclipse que se va a validar.
     * @param monitor monitor de progreso de la operación.
     * @return cantidades de errores, advertencias e informaciones.
     * @throws CoreException si el proyecto no es válido o falla la validación.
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
         * Ejecuta únicamente el constructor de proyectos SIWA.
         */
        project.build(
                IncrementalProjectBuilder.FULL_BUILD,
                SiwaBuilder.BUILDER_ID,
                Collections.emptyMap(),
                monitor);

        /*
         * Recupera los marcadores SIWA creados durante la validación.
         */
        // Marcadores asociados al proyecto y a sus recursos descendientes.
        IMarker[] markers =
                project.findMarkers(
                        SiwaMarkerManager.MARKER_ID,
                        true,
                        IResource.DEPTH_INFINITE);

        // Contadores independientes de los niveles de diagnóstico.
        int errors = 0;
        int warnings = 0;
        int infos = 0;

        for (IMarker marker : markers) {

            // Nivel de gravedad del marcador actual.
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
     * Resumen de los diagnósticos obtenidos al validar el proyecto.
     *
     * @param errors cantidad de errores.
     * @param warnings cantidad de advertencias.
     * @param infos cantidad de mensajes informativos.
     */
    public record ValidationResult(
            int errors,
            int warnings,
            int infos) {

        /**
         * Calcula el total de diagnósticos.
         *
         * @return suma de errores, advertencias e informaciones.
         */
        public int total() {

            return errors
                    + warnings
                    + infos;
        }
    }
}