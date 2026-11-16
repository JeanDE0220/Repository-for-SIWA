/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.handlers.HandlerUtil;

import cr.ac.tec.siwa.eclipse.core.SiwaProjectService;
import cr.ac.tec.siwa.eclipse.validation.SiwaProjectValidationService;
import cr.ac.tec.siwa.eclipse.validation.SiwaProjectValidationService.ValidationResult;

/**
 * Gestiona la validación explícita de proyectos SIWA desde Eclipse.
 *
 * Comprueba que el proyecto tenga soporte SIWA habilitado,
 * ejecuta el servicio de validación y presenta un resumen
 * de los diagnósticos encontrados.
 */
public final class ValidateSiwaProjectHandler
        extends AbstractHandler {

    /**
     * Ejecuta la validación del proyecto SIWA seleccionado.
     *
     * @param event evento que contiene el contexto de la interfaz.
     * @return {@code null} al finalizar o cancelar la validación.
     * @throws ExecutionException si ocurre un error en la validación.
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        // Selección actual realizada en el entorno Eclipse.
        ISelection selection =
                HandlerUtil.getCurrentSelection(
                        event);

        // Proyecto obtenido a partir de la selección activa.
        IProject project =
                resolveProject(selection);

        if (project == null) {

            MessageDialog.openWarning(
                    HandlerUtil.getActiveShell(event),
                    "SIWA Validation",
                    "Select an Eclipse project first.");

            return null;
        }

        try {

            /*
             * El proyecto debe tener habilitado el soporte SIWA
             * antes de ejecutar el servicio de validación.
             */
            if (!SiwaProjectService
                    .isSiwaProject(project)) {

                MessageDialog.openWarning(
                        HandlerUtil.getActiveShell(event),
                        "SIWA Validation",
                        "SIWA support is not enabled for project '"
                                + project.getName()
                                + "'.\n\n"
                                + "Enable SIWA Support first.");

                return null;
            }

            // Resultado de la validación realizada sobre el proyecto.
            ValidationResult result =
                    SiwaProjectValidationService
                            .validateProject(
                                    project,
                                    null);

            showValidationResult(
                    event,
                    project,
                    result);

        } catch (CoreException exception) {

            throw new ExecutionException(
                    "Unable to validate SIWA project.",
                    exception);
        }

        return null;
    }

    /**
     * Presenta el resumen de diagnósticos obtenidos en la validación.
     *
     * Utiliza un diálogo de advertencia cuando existen errores
     * y uno informativo cuando no se detectan errores.
     *
     * @param event evento del comando Eclipse.
     * @param project proyecto que fue validado.
     * @param result resultado del servicio de validación.
     */
    private static void showValidationResult(
            ExecutionEvent event,
            IProject project,
            ValidationResult result) {

        // Mensaje que resume los diagnósticos del proyecto validado.
        String message =
                "Project: "
                + project.getName()
                + "\n\n"
                + "Errors: "
                + result.errors()
                + "\n"
                + "Warnings: "
                + result.warnings()
                + "\n"
                + "Information: "
                + result.infos()
                + "\n\n"
                + "Total SIWA diagnostics: "
                + result.total();

        /*
         * No se encontraron diagnósticos durante la validación.
         */
        if (result.total() == 0) {

            MessageDialog.openInformation(
                    HandlerUtil.getActiveShell(event),
                    "SIWA Validation",
                    "SIWA validation completed successfully.\n\n"
                            + message);

            return;
        }

        /*
         * Se encontró al menos un diagnóstico de tipo error.
         */
        if (result.errors() > 0) {

            MessageDialog.openWarning(
                    HandlerUtil.getActiveShell(event),
                    "SIWA Validation",
                    "SIWA validation completed with problems.\n\n"
                            + message
                            + "\n\n"
                            + "See the Problems view for details.");

            return;
        }

        /*
         * Solamente existen advertencias o diagnósticos informativos.
         */
        MessageDialog.openInformation(
                HandlerUtil.getActiveShell(event),
                "SIWA Validation",
                "SIWA validation completed with warnings.\n\n"
                        + message
                        + "\n\n"
                        + "See the Problems view for details.");
    }

    /**
     * Resuelve el proyecto asociado a la selección actual de Eclipse.
     *
     * Admite selecciones de proyectos, recursos y elementos
     * que puedan adaptarse a recursos de Eclipse.
     *
     * @param selection selección actual del usuario.
     * @return proyecto identificado o {@code null} si no existe.
     */
    private static IProject resolveProject(
            ISelection selection) {

        if (!(selection
                instanceof IStructuredSelection
                structuredSelection)) {

            return null;
        }

        // Primer elemento seleccionado por el usuario.
        Object element =
                structuredSelection
                        .getFirstElement();

        if (element instanceof IProject project) {
            return project;
        }

        if (element instanceof IResource resource) {
            return resource.getProject();
        }

        if (element instanceof IAdaptable adaptable) {

            // Recurso obtenido mediante la adaptación del elemento.
            IResource resource =
                    adaptable.getAdapter(
                            IResource.class);

            if (resource != null) {
                return resource.getProject();
            }
        }

        return null;
    }
}