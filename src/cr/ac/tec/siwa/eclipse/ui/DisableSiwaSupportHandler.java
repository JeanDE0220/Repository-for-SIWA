/* Created by: Jean Paul Dobrosky Espinoza */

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
 * Disables SIWA support from the Eclipse user interface.
 */
public final class DisableSiwaSupportHandler
        extends AbstractHandler {

    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        ISelection selection =
                HandlerUtil.getCurrentSelection(event);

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

            if (!SiwaProjectService.isSiwaProject(project)) {

                MessageDialog.openInformation(
                        HandlerUtil.getActiveShell(event),
                        "SIWA",
                        "SIWA support is not enabled for project '"
                                + project.getName()
                                + "'.");

                return null;
            }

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
     * Resolves the Eclipse project associated with
     * the current selection.
     */
    private static IProject resolveProject(
            ISelection selection) {

        if (!(selection
                instanceof IStructuredSelection
                structuredSelection)) {

            return null;
        }

        Object element =
                structuredSelection.getFirstElement();

        if (element instanceof IProject project) {
            return project;
        }

        if (element instanceof IResource resource) {
            return resource.getProject();
        }

        if (element instanceof IAdaptable adaptable) {

            IResource resource =
                    adaptable.getAdapter(IResource.class);

            if (resource != null) {
                return resource.getProject();
            }
        }

        return null;
    }
}