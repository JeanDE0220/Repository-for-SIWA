/* Created by: Jean Paul Dobrosky Espinoza */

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
 * Opens the interactive SIWA MiniRV debug view
 * for the selected project.
 *
 * Stage 20.15-H.
 */
public final class StartSiwaMiniRvDebugHandler
        extends AbstractHandler {

    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        IProject project =
                resolveSelectedProject(
                        event);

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

    private static IProject resolveSelectedProject(
            ExecutionEvent event) {

        if (!(HandlerUtil
                .getCurrentSelection(
                        event)
                instanceof IStructuredSelection selection)) {

            return null;
        }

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