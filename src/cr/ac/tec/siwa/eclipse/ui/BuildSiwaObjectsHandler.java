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

import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccExecutor.ObjectBuildResult;
import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccExecutor.ProjectObjectBuildResult;

/**
 * Generates GCC object files for the selected
 * SIWA project.
 *
 * Stage 20.7:
 *
 * Each C source file is compiled using GCC -c
 * and produces a corresponding .o file.
 *
 * Example:
 *
 * main.c -> main.o
 *
 * ISA and ABI flags are intentionally added
 * later during Stage 20.8.
 */
public final class BuildSiwaObjectsHandler
        extends AbstractHandler {

    private static final DateTimeFormatter TIME_FORMAT =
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

        /*
         * A project must be selected.
         */
        if (project == null) {

            MessageDialog.openWarning(
                    shell,
                    "SIWA Object Build",
                    "Select a SIWA project first.");

            return null;
        }

        /*
         * The selected project must have
         * SIWA support enabled.
         */
        try {

            if (!SiwaProjectService
                    .isSiwaProject(
                            project)) {

                MessageDialog.openWarning(
                        shell,
                        "SIWA Object Build",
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
         * Reuse the SIWA GCC Console implemented
         * during Stage 20.6.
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

        /*
         * GCC execution is performed in an Eclipse Job
         * so the user interface remains responsive.
         */
        Job job =
                new Job(
                        "SIWA Object Build - "
                                + project.getName()) {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        /*
                         * The job may be cancelled before
                         * compilation begins.
                         */
                        if (monitor.isCanceled()) {

                            writeLine(
                                    stream,
                                    "");

                            writeLine(
                                    stream,
                                    "[CANCELLED] "
                                            + "Object build cancelled.");

                            closeStream(
                                    stream);

                            return Status.CANCEL_STATUS;
                        }

                        try {

                            /*
                             * Stage 20.7:
                             *
                             * Execute the real GCC object
                             * generation implemented in
                             * SiwaGccExecutor.
                             */
                            ProjectObjectBuildResult result =
                                    SiwaGccExecutor
                                            .buildObjectFiles(
                                                    project);

                            /*
                             * Display the complete result in
                             * the SIWA GCC Console.
                             */
                            writeResult(
                                    stream,
                                    result);

                            /*
                             * A compiler error does not mean
                             * the Eclipse Job itself failed.
                             *
                             * GCC may legitimately return exit
                             * code 1 because source code contains
                             * compilation errors.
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
                                            + "Object generation "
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
                                    "SIWA object build failed.",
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
                                    "Unexpected SIWA object "
                                            + "build failure.",
                                    exception);

                        } finally {

                            closeStream(
                                    stream);
                        }
                    }
                };

        /*
         * Show the job in Eclipse progress UI.
         */
        job.setUser(
                true);

        job.schedule();

        return null;
    }

    // =========================================================
    // PROJECT SELECTION
    // =========================================================

    /**
     * Resolves the Eclipse project selected
     * in Project Explorer.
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

    /**
     * Writes the beginning of a SIWA object
     * build execution.
     */
    private void writeHeader(
            MessageConsoleStream stream,
            IProject project) {

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "SIWA OBJECT BUILD");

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
                "Generating GCC object files...");

        writeLine(
                stream,
                "");

        /*
         * Important limitation of Stage 20.7.
         */
        writeLine(
                stream,
                "NOTE: ISA/ABI flags are not configured yet.");

        writeLine(
                stream,
                "Stage 20.8 will configure the "
                        + "final SIWA target profile.");

        writeLine(
                stream,
                "");
    }

    // =========================================================
    // PROJECT RESULT
    // =========================================================

    /**
     * Writes the complete object generation
     * result to Eclipse Console.
     */
    private void writeResult(
            MessageConsoleStream stream,
            ProjectObjectBuildResult result) {

        writeLine(
                stream,
                "------------------------------------------------------------");

        writeLine(
                stream,
                "TOOLCHAIN");

        writeLine(
                stream,
                "------------------------------------------------------------");

        if (result.compiler() == null) {

            writeLine(
                    stream,
                    "Compiler: unavailable");

        } else {

            writeLine(
                    stream,
                    "Compiler: "
                            + result.compiler());
        }

        writeLine(
                stream,
                "");

        /*
         * GCC may not have been executed because
         * the toolchain is unavailable.
         */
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
                "OBJECT FILES");

        writeLine(
                stream,
                "------------------------------------------------------------");

        List<ObjectBuildResult> results =
                result.fileResults();

        for (int index = 0;
                index < results.size();
                index++) {

            ObjectBuildResult fileResult =
                    results.get(
                            index);

            writeFileResult(
                    stream,
                    fileResult,
                    index + 1,
                    results.size());
        }

        writeSummary(
                stream,
                result);
    }

    // =========================================================
    // FILE RESULT
    // =========================================================

    /**
     * Writes the result corresponding to one
     * C source file.
     */
    private void writeFileResult(
            MessageConsoleStream stream,
            ObjectBuildResult result,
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
                                .sourceFile()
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

        /*
         * Show the object file path even if
         * generation failed.
         */
        if (result.objectFile() != null) {

            writeLine(
                    stream,
                    "Object:");

            writeLine(
                    stream,
                    "  "
                            + result.objectFile());
        }

        /*
         * Show the exact GCC command.
         */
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

    /**
     * Writes the final object build summary.
     */
    private void writeSummary(
            MessageConsoleStream stream,
            ProjectObjectBuildResult result) {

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
                "C files processed: "
                        + result.processedFiles());

        writeLine(
                stream,
                "Object files generated: "
                        + result.generatedFiles());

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
    // GCC COMMAND FORMATTING
    // =========================================================

    /**
     * Converts the ProcessBuilder command
     * into a readable command line.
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
     * Adds quotation marks to arguments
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
    // OUTPUT
    // =========================================================

    /**
     * Writes multi-line GCC diagnostics with
     * indentation for readability.
     */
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

    /**
     * Writes one console line.
     */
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
    // CONSOLE STREAM
    // =========================================================

    /**
     * Safely closes the Eclipse console stream.
     */
    private void closeStream(
            MessageConsoleStream stream) {

        if (stream == null) {

            return;
        }

        try {

            stream.close();

        } catch (IOException exception) {

            /*
             * Console closing failures must not
             * affect the object compilation result.
             */
        }
    }

    // =========================================================
    // FATAL ERRORS
    // =========================================================

    /**
     * Shows a dialog only for internal plugin
     * failures, not normal GCC source errors.
     */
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
                                    "SIWA Object Build",
                                    message);
                        });
    }

    // =========================================================
    // SAFE ERROR MESSAGE
    // =========================================================

    /**
     * Returns a usable message from an
     * exception.
     */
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