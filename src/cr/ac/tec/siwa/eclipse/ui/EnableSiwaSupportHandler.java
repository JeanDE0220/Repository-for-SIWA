/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IAdaptable;

import org.eclipse.jface.dialogs.MessageDialog;

import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;

import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.ide.IDE;

import cr.ac.tec.siwa.eclipse.core.SiwaProjectService;

/**
 * Enables SIWA support from the Eclipse user interface.
 *
 * Stage 15 also prepares the selected project
 * for Eclipse CDT C editing and Content Assist.
 */
public final class EnableSiwaSupportHandler
        extends AbstractHandler {

    /**
     * Eclipse CDT C/C++ editor identifier.
     */
    private static final String C_EDITOR_ID =
            "org.eclipse.cdt.ui.editor.CEditor";

    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        ISelection selection =
                HandlerUtil.getCurrentSelection(
                        event);

        IProject project =
                resolveProject(
                        selection);

        if (project == null) {

            MessageDialog.openWarning(
                    HandlerUtil.getActiveShell(
                            event),
                    "SIWA",
                    "Select an Eclipse project first.");

            return null;
        }

        try {

            /*
             * Remember the previous state only
             * for the message shown to the user.
             */
            boolean alreadyEnabled =
                    SiwaProjectService
                            .isSiwaProject(
                                    project);

            /*
             * Enables:
             *
             * - CDT C nature
             * - SIWA nature
             * - SIWA Builder
             */
            SiwaProjectService
                    .enableSiwaSupport(
                            project);

            /*
             * Stage 15:
             *
             * Existing C and header files are
             * associated with the CDT C/C++ Editor.
             */
            configureCEditors(
                    project);

            if (alreadyEnabled) {

                MessageDialog.openInformation(
                        HandlerUtil.getActiveShell(
                                event),
                        "SIWA",
                        "SIWA support was already enabled "
                                + "for project '"
                                + project.getName()
                                + "'.\n\n"
                                + "CDT C support and C/C++ "
                                + "editor associations were verified.");

            } else {

                MessageDialog.openInformation(
                        HandlerUtil.getActiveShell(
                                event),
                        "SIWA",
                        "SIWA support was enabled "
                                + "successfully for project '"
                                + project.getName()
                                + "'.\n\n"
                                + "The project is now prepared "
                                + "for CDT C editing and "
                                + "SIWA Content Assist.");
            }

        } catch (CoreException exception) {

            throw new ExecutionException(
                    "Unable to enable SIWA support.",
                    exception);
        }

        return null;
    }

    /**
     * Configures the Eclipse CDT C/C++ Editor
     * as the preferred editor for existing
     * C and header files in the project.
     */
    private static void configureCEditors(
            IProject project)
            throws CoreException {

        project.accept(
                resource -> {

                    if (resource
                            instanceof IFile file
                            && isCFile(file)) {

                        IDE.setDefaultEditor(
                                file,
                                C_EDITOR_ID);
                    }

                    return true;
                });
    }

    /**
     * Checks whether a file should use
     * the CDT C/C++ Editor.
     */
    private static boolean isCFile(
            IFile file) {

        String extension =
                file.getFileExtension();

        if (extension == null) {

            return false;
        }

        return extension.equalsIgnoreCase(
                "c")
                || extension.equalsIgnoreCase(
                        "h");
    }

    /**
     * Resolves the selected Eclipse project.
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

        if (element
                instanceof IProject project) {

            return project;
        }

        if (element
                instanceof IResource resource) {

            return resource.getProject();
        }

        if (element
                instanceof IAdaptable adaptable) {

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