/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;

import org.eclipse.core.runtime.CoreException;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;

import org.eclipse.swt.widgets.Shell;

import org.eclipse.ui.IViewPart;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;

import org.eclipse.ui.handlers.HandlerUtil;

import cr.ac.tec.siwa.eclipse.core.SiwaProjectService;

import cr.ac.tec.siwa.eclipse.execution.SiwaBackendAvailability;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionBackend;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionBackendRegistry;

import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvBackend;
import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvDebugView;

/**
 * Gestiona la apertura de la vista de depuración interactiva SIWA MiniRV.
 *
 * Comprueba que el proyecto seleccionado tenga soporte SIWA,
 * verifica el registro y la disponibilidad del backend MiniRV
 * e inicia la vista de depuración asociada al proyecto.
 */
public final class StartSiwaMiniRvDebugHandler
        extends AbstractHandler {

    /**
     * Ejecuta el comando de inicio de depuración interactiva.
     *
     * @param event evento que contiene la selección del usuario.
     * @return {@code null} al finalizar la operación.
     * @throws ExecutionException si falla la inspección del proyecto
     *         o la inicialización de la vista.
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        // Proyecto seleccionado para iniciar la depuración.
        IProject project =
                resolveSelectedProject(
                        event);

        // Ventana activa utilizada para mostrar advertencias y errores.
        Shell shell =
                HandlerUtil.getActiveShell(
                        event);

        if (project == null) {

            MessageDialog.openWarning(
                    shell,
                    "Depuración SIWA MiniRV",
                    "Seleccione primero un proyecto SIWA.");

            return null;
        }

        try {

            // Verifica que el proyecto tenga habilitado el soporte SIWA.
            if (!SiwaProjectService
                    .isSiwaProject(
                            project)) {

                MessageDialog.openWarning(
                        shell,
                        "Depuración SIWA MiniRV",
                        "El soporte SIWA no está habilitado "
                                + "para este proyecto.");

                return null;
            }

        } catch (CoreException exception) {

            throw new ExecutionException(
                    "No fue posible inspeccionar "
                            + "el proyecto SIWA.",
                    exception);
        }

        // Backend de ejecución MiniRV registrado en el complemento.
        SiwaExecutionBackend backend =
                SiwaExecutionBackendRegistry
                        .getInstance()
                        .getBackend(
                                SiwaMiniRvBackend.ID);

        if (backend == null) {

            MessageDialog.openError(
                    shell,
                    "Depuración SIWA MiniRV",
                    "El backend SIWA MiniRV "
                            + "no está registrado.");

            return null;
        }

        // Resultado de la comprobación de disponibilidad del backend.
        SiwaBackendAvailability availability =
                backend.probe();

        if (!availability.available()) {

            MessageDialog.openError(
                    shell,
                    "Depuración SIWA MiniRV",
                    availability.message());

            return null;
        }

        try {

            // Vista de Eclipse devuelta por el sistema de ventanas.
            IViewPart part =
                    PlatformUI
                            .getWorkbench()
                            .getActiveWorkbenchWindow()
                            .getActivePage()
                            .showView(
                                    SiwaMiniRvDebugView.VIEW_ID);

            if (!(part
                    instanceof SiwaMiniRvDebugView view)) {

                throw new ExecutionException(
                        "La vista abierta no corresponde "
                                + "a SIWA MiniRV Debug.");
            }

            // Inicia la depuración con el proyecto seleccionado.
            view.start(
                    project);

        } catch (PartInitException exception) {

            throw new ExecutionException(
                    "No fue posible abrir la vista "
                            + "SIWA MiniRV Debug.",
                    exception);
        }

        return null;
    }

    /**
     * Identifica el proyecto desde la selección actual de Eclipse.
     *
     * Admite elementos que representen directamente un proyecto
     * o un recurso perteneciente al proyecto.
     *
     * @param event evento del comando de depuración.
     * @return proyecto seleccionado o {@code null} si no se encuentra.
     */
    private static IProject resolveSelectedProject(
            ExecutionEvent event) {

        if (!(HandlerUtil
                .getCurrentSelection(
                        event)
                instanceof IStructuredSelection selection)) {

            return null;
        }

        // Elemento activo en la selección estructurada.
        Object selected =
                selection.getFirstElement();

        if (selected
                instanceof IProject project) {

            return project;
        }

        if (selected
                instanceof IResource resource) {

            return resource.getProject();
        }

        return null;
    }
}