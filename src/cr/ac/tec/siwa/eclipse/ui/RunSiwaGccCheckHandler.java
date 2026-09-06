/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import java.io.IOException;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import java.util.List;
import java.util.stream.Collectors;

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

import org.eclipse.ui.console.MessageConsole;
import org.eclipse.ui.console.MessageConsoleStream;

import org.eclipse.ui.handlers.HandlerUtil;

import cr.ac.tec.siwa.eclipse.core.SiwaProjectService;

import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccConsole;
import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccExecutor;

import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccExecutor.FileCheckResult;
import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccExecutor.ProjectCheckResult;

/**
 * Runs a real RISC-V GCC check for the selected
 * SIWA project and sends the complete output to
 * the Eclipse SIWA GCC Console.
 *
 * Stage 20.6:
 *
 * Normal compiler results are no longer displayed
 * in MessageDialog windows.
 *
 * Compiler commands, stdout/stderr, exit codes and
 * summaries are written to the SIWA GCC Console.
 *
 * Dialogs are reserved for failures that prevent
 * the operation itself from starting.
 */
public final class RunSiwaGccCheckHandler
        extends AbstractHandler {

    private static final DateTimeFormatter
            TIME_FORMAT =
                    DateTimeFormatter.ofPattern(
                            "yyyy-MM-dd HH:mm:ss");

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

        /*
         * Stage 20.6:
         *
         * Prepare and display the SIWA GCC Console
         * before starting the background job.
         */
        MessageConsole console =
                SiwaGccConsole
                        .prepareForRun();

        MessageConsoleStream stream =
                console
                        .newMessageStream();

        writeHeader(
                stream,
                project);

        Job job =
                new Job(
                        "SIWA GCC Check - "
                                + project.getName()) {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        if (monitor.isCanceled()) {

                            writeCancelled(
                                    stream);

                            closeStream(
                                    stream);

                            return Status.CANCEL_STATUS;
                        }

                        try {

                            ProjectCheckResult result =
                                    SiwaGccExecutor
                                            .checkProject(
                                                    project);

                            writeProjectResult(
                                    stream,
                                    result);

                            /*
                             * Compiler errors are not plugin
                             * execution failures.
                             *
                             * GCC exit code 1 is a valid result
                             * from the compiler, so the Eclipse
                             * Job itself finishes normally.
                             */
                            return Status.OK_STATUS;

                        } catch (InterruptedException exception) {

                            Thread.currentThread()
                                    .interrupt();

                            writeLine(
                                    stream,
                                    "");

                            writeLine(
                                    stream,
                                    "[CANCELLED] "
                                            + "SIWA GCC execution "
                                            + "was interrupted.");

                            return Status.CANCEL_STATUS;

                        } catch (CoreException exception) {

                            writeLine(
                                    stream,
                                    "");

                            writeLine(
                                    stream,
                                    "[SIWA ERROR] "
                                            + safeMessage(
                                                    exception));

                            showFatalError(
                                    shell,
                                    safeMessage(
                                            exception));

                            return Status.error(
                                    "SIWA GCC check failed.",
                                    exception);

                        } catch (RuntimeException exception) {

                            writeLine(
                                    stream,
                                    "");

                            writeLine(
                                    stream,
                                    "[SIWA ERROR] "
                                            + safeMessage(
                                                    exception));

                            showFatalError(
                                    shell,
                                    safeMessage(
                                            exception));

                            return Status.error(
                                    "Unexpected SIWA GCC failure.",
                                    exception);

                        } finally {

                            closeStream(
                                    stream);
                        }
                    }
                };

        job.setUser(
                true);

        job.schedule();

        return null;
    }

    // =========================================================
    // PROJECT SELECTION
    // =========================================================

    /**
     * Resolves the project selected in
     * Project Explorer.
     */
    private IProject resolveSelectedProject(
            ExecutionEvent event) {

        if (!(HandlerUtil
                .getCurrentSelection(
                        event)
                instanceof IStructuredSelection
                        selection)) {

            return null;
        }

        Object selected =
                selection
                        .getFirstElement();

        if (selected
                instanceof IProject project) {

            return project;
        }

        if (selected
                instanceof IResource resource) {

            return resource
                    .getProject();
        }

        return null;
    }

    // =========================================================
    // CONSOLE HEADER
    // =========================================================

    private void writeHeader(
            MessageConsoleStream stream,
            IProject project) {

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "SIWA GCC CHECK");

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "Project: "
                        + project.getName());

        writeLine(
                stream,
                "Started: "
                        + LocalDateTime
                                .now()
                                .format(
                                        TIME_FORMAT));

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Running RISC-V GCC...");

        writeLine(
                stream,
                "");
    }

    // =========================================================
    // PROJECT RESULT
    // =========================================================

    private void writeProjectResult(
            MessageConsoleStream stream,
            ProjectCheckResult result) {

        writeLine(
                stream,
                "------------------------------------------------------------");

        writeLine(
                stream,
                "TOOLCHAIN");

        writeLine(
                stream,
                "------------------------------------------------------------");

        if (result.compiler() != null) {

            writeLine(
                    stream,
                    "Compiler: "
                            + result.compiler());

        } else {

            writeLine(
                    stream,
                    "Compiler: unavailable");
        }

        writeLine(
                stream,
                "");

        if (!result.executed()) {

            writeLine(
                    stream,
                    "[NOT EXECUTED] "
                            + result.message());

            writeSummary(
                    stream,
                    result);

            return;
        }

        writeLine(
                stream,
                "------------------------------------------------------------");

        writeLine(
                stream,
                "FILES");

        writeLine(
                stream,
                "------------------------------------------------------------");

        List<FileCheckResult> fileResults =
                result.fileResults();

        for (int index = 0;
                index < fileResults.size();
                index++) {

            FileCheckResult fileResult =
                    fileResults.get(
                            index);

            writeFileResult(
                    stream,
                    fileResult,
                    index + 1,
                    fileResults.size());
        }

        writeSummary(
                stream,
                result);
    }

    // =========================================================
    // FILE RESULT
    // =========================================================

    private void writeFileResult(
            MessageConsoleStream stream,
            FileCheckResult result,
            int current,
            int total) {

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "["
                        + current
                        + "/"
                        + total
                        + "] "
                        + result
                                .file()
                                .getProjectRelativePath());

        writeLine(
                stream,
                result.success()
                        ? "Result: SUCCESS"
                        : "Result: ERROR");

        writeLine(
                stream,
                "Exit code: "
                        + result.exitCode());

        if (result.command() != null
                && !result.command()
                        .isEmpty()) {

            writeLine(
                    stream,
                    "Command:");

            writeLine(
                    stream,
                    "  "
                            + formatCommand(
                                    result.command()));
        }

        writeLine(
                stream,
                "Output:");

        String output =
                result.output();

        if (output == null
                || output.isBlank()) {

            writeLine(
                    stream,
                    "  <no output>");

        } else {

            writeIndentedOutput(
                    stream,
                    output);
        }
    }

    // =========================================================
    // SUMMARY
    // =========================================================

    private void writeSummary(
            MessageConsoleStream stream,
            ProjectCheckResult result) {

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "SUMMARY");

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "Files checked: "
                        + result.checkedFiles());

        writeLine(
                stream,
                "Failed files: "
                        + result.failedFiles());

        writeLine(
                stream,
                "Result: "
                        + (result.success()
                                ? "SUCCESS"
                                : "FAILED"));

        writeLine(
                stream,
                "Message: "
                        + result.message());

        writeLine(
                stream,
                "Finished: "
                        + LocalDateTime
                                .now()
                                .format(
                                        TIME_FORMAT));

        writeLine(
                stream,
                "============================================================");
    }

    // =========================================================
    // COMMAND FORMATTING
    // =========================================================

    /**
     * Converts the command list used by
     * ProcessBuilder into a human-readable
     * shell-like command.
     */
    private String formatCommand(
            List<String> command) {

        return command
                .stream()
                .map(
                        this::quoteIfRequired)
                .collect(
                        Collectors.joining(
                                " "));
    }

    /**
     * Adds quotation marks around arguments
     * containing whitespace.
     */
    private String quoteIfRequired(
            String argument) {

        if (argument == null) {

            return "";
        }

        if (argument.contains(
                " ")
                || argument.contains(
                        "\t")) {

            return "\""
                    + argument
                            .replace(
                                    "\"",
                                    "\\\"")
                    + "\"";
        }

        return argument;
    }

    // =========================================================
    // OUTPUT FORMATTING
    // =========================================================

    private void writeIndentedOutput(
            MessageConsoleStream stream,
            String output) {

        String[] lines =
                output.split(
                        "\\R",
                        -1);

        for (String line : lines) {

            writeLine(
                    stream,
                    "  "
                            + line);
        }
    }

    private void writeCancelled(
            MessageConsoleStream stream) {

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "[CANCELLED] "
                        + "SIWA GCC execution "
                        + "was cancelled.");
    }

    private void writeLine(
            MessageConsoleStream stream,
            String text) {

        if (stream == null) {
            return;
        }

        stream.println(
                text == null
                        ? ""
                        : text);
    }

    // =========================================================
    // STREAM
    // =========================================================

    private void closeStream(
            MessageConsoleStream stream) {

        if (stream == null) {
            return;
        }

        try {

            stream.close();

        } catch (IOException exception) {

            /*
             * Console closing failure must not cause
             * the GCC execution itself to fail.
             */
        }
    }

    // =========================================================
    // FATAL ERROR DIALOG
    // =========================================================

    private void showFatalError(
            Shell shell,
            String message) {

        Display.getDefault()
                .asyncExec(
                        () -> {

                            if (shell == null
                                    || shell.isDisposed()) {

                                return;
                            }

                            MessageDialog.openError(
                                    shell,
                                    "SIWA GCC Check",
                                    message);
                        });
    }

    // =========================================================
    // SAFE MESSAGE
    // =========================================================

    private String safeMessage(
            Throwable throwable) {

        if (throwable == null) {

            return "Unknown error.";
        }

        String message =
                throwable
                        .getMessage();

        if (message == null
                || message.isBlank()) {

            return throwable
                    .getClass()
                    .getSimpleName();
        }

        return message;
    }
}