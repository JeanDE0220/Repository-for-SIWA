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

/**
 * Gestiona la deshabilitación del soporte SIWA desde la interfaz de Eclipse.
 *
 * Comprueba que el proyecto seleccionado tenga habilitado el soporte SIWA,
 * solicita la confirmación del usuario y ejecuta la deshabilitación mediante
 * el servicio de administración de proyectos.
 */
public final class DisableSiwaSupportHandler
        extends AbstractHandler {

    /**
     * Ejecuta el comando para deshabilitar el soporte SIWA.
     *
     * @param event evento que contiene el contexto de ejecución.
     * @return {@code null} al finalizar la operación o cancelar la acción.
     * @throws ExecutionException si ocurre un error al modificar el proyecto.
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        // Selección activa del usuario en el entorno Eclipse.
        ISelection selection =
                HandlerUtil.getCurrentSelection(event);

        // Proyecto asociado al elemento seleccionado.
        IProject project =
                resolveProject(selection);

        if (project == null) {

            MessageDialog.openWarning(
                    HandlerUtil.getActiveShell(event),
                    "SIWA",
                    "Select an Eclipse project first.");

            return null;
        }

        try {

            // Comprueba si el proyecto tiene habilitado el soporte SIWA.
            if (!SiwaProjectService.isSiwaProject(project)) {

                MessageDialog.openInformation(
                        HandlerUtil.getActiveShell(event),
                        "SIWA",
                        "SIWA support is not enabled for project '"
                                + project.getName()
                                + "'.");

                return null;
            }

            // Confirmación del usuario antes de deshabilitar el soporte.
            boolean confirmed =
                    MessageDialog.openQuestion(
                            HandlerUtil.getActiveShell(event),
                            "Disable SIWA Support",
                            "Do you want to disable SIWA support for project '"
                                    + project.getName()
                                    + "'?");

            if (!confirmed) {
                return null;
            }

            // Solicita al servicio SIWA deshabilitar el soporte del proyecto.
            SiwaProjectService.disableSiwaSupport(project);

            MessageDialog.openInformation(
                    HandlerUtil.getActiveShell(event),
                    "SIWA",
                    "SIWA support was disabled successfully for project '"
                            + project.getName()
                            + "'.");

        } catch (CoreException exception) {

            throw new ExecutionException(
                    "Unable to disable SIWA support.",
                    exception);
        }

        return null;
    }

    /**
     * Obtiene el proyecto Eclipse asociado a la selección actual.
     *
     * Admite selecciones directas de proyectos, recursos y elementos
     * adaptables a recursos del entorno de trabajo.
     *
     * @param selection selección activa de Eclipse.
     * @return proyecto encontrado o {@code null} si no se puede resolver.
     */
    private static IProject resolveProject(
            ISelection selection) {

        if (!(selection
                instanceof IStructuredSelection
                structuredSelection)) {

            return null;
        }

        // Primer elemento incluido en la selección estructurada.
        Object element =
                structuredSelection.getFirstElement();

        if (element instanceof IProject project) {
            return project;
        }

        if (element instanceof IResource resource) {
            return resource.getProject();
        }

        if (element instanceof IAdaptable adaptable) {

            // Recurso Eclipse obtenido mediante el adaptador del elemento.
            IResource resource =
                    adaptable.getAdapter(IResource.class);

            if (resource != null) {
                return resource.getProject();
            }
        }

        return null;
    }
}