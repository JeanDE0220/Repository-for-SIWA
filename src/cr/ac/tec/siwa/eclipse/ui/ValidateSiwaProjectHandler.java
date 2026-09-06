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
import cr.ac.tec.siwa.eclipse.validation.SiwaProjectValidationService;
import cr.ac.tec.siwa.eclipse.validation.SiwaProjectValidationService.ValidationResult;

/**
 * Executes an explicit SIWA project validation
 * from the Eclipse user interface.
 */
public final class ValidateSiwaProjectHandler
        extends AbstractHandler {

    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        ISelection selection =
                HandlerUtil.getCurrentSelection(
                        event);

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
             * The project must have SIWA support
             * before validation can be executed.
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
     * Displays the result of a SIWA validation.
     */
    private static void showValidationResult(
            ExecutionEvent event,
            IProject project,
            ValidationResult result) {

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
         * No SIWA diagnostics were found.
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
         * At least one error was found.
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
         * Only warnings or informational diagnostics.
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
     * Resolves the project associated with
     * the current Eclipse selection.
     */
    private static IProject resolveProject(
            ISelection selection) {

        if (!(selection
                instanceof IStructuredSelection
                structuredSelection)) {

            return null;
        }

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