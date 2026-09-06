/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;

import org.eclipse.core.runtime.jobs.Job;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;

import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

import org.eclipse.ui.handlers.HandlerUtil;

import cr.ac.tec.siwa.eclipse.core.SiwaProjectService;

import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccExecutor;
import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccExecutor.FileCheckResult;
import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccExecutor.ProjectCheckResult;

/**
 * Runs a real RISC-V GCC syntax check for the
 * selected SIWA project.
 *
 * Stage 20.5:
 *
 * Output is temporarily summarized in a dialog.
 * Full Eclipse Console integration is handled
 * in Stage 20.6.
 */
public final class RunSiwaGccCheckHandler
        extends AbstractHandler {

    private static final int MAX_DIALOG_OUTPUT =
            6000;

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
                    "SIWA GCC Check",
                    "Select a SIWA project first.");

            return null;
        }

        try {

            if (!SiwaProjectService
                    .isSiwaProject(
                            project)) {

                MessageDialog.openWarning(
                        shell,
                        "SIWA GCC Check",
                        "SIWA support is not enabled "
                                + "for this project.");

                return null;
            }

        } catch (CoreException exception) {

            throw new ExecutionException(
                    "Unable to inspect the selected project.",
                    exception);
        }

        Job job =
                new Job(
                        "SIWA GCC Check - "
                                + project.getName()) {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        if (monitor.isCanceled()) {

                            return Status.CANCEL_STATUS;
                        }

                        try {

                            ProjectCheckResult result =
                                    SiwaGccExecutor
                                            .checkProject(
                                                    project);

                            Display.getDefault()
                                    .asyncExec(
                                            () ->
                                                showResult(
                                                        shell,
                                                        result));

                            return Status.OK_STATUS;

                        } catch (InterruptedException exception) {

                            Thread.currentThread()
                                    .interrupt();

                            return Status.CANCEL_STATUS;

                        } catch (CoreException exception) {

                            Display.getDefault()
                                    .asyncExec(
                                            () ->
                                                MessageDialog.openError(
                                                        shell,
                                                        "SIWA GCC Check",
                                                        exception.getMessage()));

                            return Status.error(
                                    "SIWA GCC check failed.",
                                    exception);
                        }
                    }
                };

        job.setUser(
                true);

        job.schedule();

        return null;
    }

    /**
     * Resolves the project selected in
     * Project Explorer.
     */
    private IProject resolveSelectedProject(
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

    /**
     * Shows the temporary Stage 20.5 result.
     */
    private void showResult(
            Shell shell,
            ProjectCheckResult result) {

        String message =
                buildMessage(
                        result);

        if (!result.executed()
                || !result.success()) {

            MessageDialog.openError(
                    shell,
                    "SIWA GCC Check",
                    message);

            return;
        }

        MessageDialog.openInformation(
                shell,
                "SIWA GCC Check",
                message);
    }

    /**
     * Builds a readable summary.
     */
    private String buildMessage(
            ProjectCheckResult result) {

        StringBuilder builder =
                new StringBuilder();

        builder.append(
                result.message());

        builder.append(
                System.lineSeparator());

        if (result.compiler() != null) {

            builder.append(
                    "Compiler: ");

            builder.append(
                    result.compiler());

            builder.append(
                    System.lineSeparator());
        }

        builder.append(
                "Files checked: ");

        builder.append(
                result.checkedFiles());

        builder.append(
                System.lineSeparator());

        builder.append(
                "Failed files: ");

        builder.append(
                result.failedFiles());

        builder.append(
                System.lineSeparator());

        builder.append(
                System.lineSeparator());

        if (result.fileResults()
                .isEmpty()) {

            return builder
                    .toString()
                    .trim();
        }

        for (FileCheckResult fileResult
                : result.fileResults()) {

            builder.append(
                    fileResult.success()
                            ? "[OK] "
                            : "[ERROR] ");

            builder.append(
                    fileResult
                            .file()
                            .getProjectRelativePath());

            builder.append(
                    System.lineSeparator());

            builder.append(
                    "Exit code: ");

            builder.append(
                    fileResult.exitCode());

            builder.append(
                    System.lineSeparator());

            if (!fileResult
                    .output()
                    .isBlank()) {

                builder.append(
                        fileResult.output());

                builder.append(
                        System.lineSeparator());
            }

            builder.append(
                    System.lineSeparator());
        }

        String complete =
                builder.toString()
                        .trim();

        if (complete.length()
                <= MAX_DIALOG_OUTPUT) {

            return complete;
        }

        return complete.substring(
                0,
                MAX_DIALOG_OUTPUT)
                + System.lineSeparator()
                + "... output truncated.";
    }
}