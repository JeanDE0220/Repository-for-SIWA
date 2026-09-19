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

import cr.ac.tec.siwa.eclipse.toolchain.SiwaBareMetalRuntimeGenerator.RuntimeFiles;
import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccConsole;
import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccExecutor;

import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccExecutor.ProjectElfBuildResult;
import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccExecutor.StartupBuildResult;

/**
 * Generates a complete bare-metal SIWA ELF.
 *
 * Stage 20.9:
 *
 * C source
 *      ->
 * object files
 *
 * generated startup.S
 *      ->
 * startup.o
 *
 * startup.o + C objects + linker.ld
 *      ->
 * program.elf
 */
public final class BuildSiwaElfHandler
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

        if (project == null) {

            MessageDialog.openWarning(
                    shell,
                    "SIWA ELF Build",
                    "Select a SIWA project first.");

            return null;
        }

        try {

            if (!SiwaProjectService
                    .isSiwaProject(
                            project)) {

                MessageDialog.openWarning(
                        shell,
                        "SIWA ELF Build",
                        "SIWA support is not enabled "
                                + "for this project.");

                return null;
            }

        } catch (CoreException exception) {

            throw new ExecutionException(
                    "Unable to inspect the selected project.",
                    exception);
        }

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
                        "SIWA ELF Build - "
                                + project.getName()) {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        if (monitor.isCanceled()) {

                            writeLine(
                                    stream,
                                    "");

                            writeLine(
                                    stream,
                                    "[CANCELLED] ELF build cancelled.");

                            closeStream(
                                    stream);

                            return Status.CANCEL_STATUS;
                        }

                        try {

                            ProjectElfBuildResult result =
                                    SiwaGccExecutor
                                            .buildElf(
                                                    project);

                            writeResult(
                                    stream,
                                    result);

                            return Status.OK_STATUS;

                        } catch (InterruptedException exception) {

                            Thread.currentThread()
                                    .interrupt();

                            writeLine(
                                    stream,
                                    "");

                            writeLine(
                                    stream,
                                    "[CANCELLED] ELF build interrupted.");

                            return Status.CANCEL_STATUS;

                        } catch (CoreException exception) {

                            String message =
                                    safeMessage(
                                            exception);

                            writeLine(
                                    stream,
                                    "");

                            writeLine(
                                    stream,
                                    "[SIWA ERROR] "
                                            + message);

                            showFatalError(
                                    shell,
                                    message);

                            return Status.error(
                                    "SIWA ELF build failed.",
                                    exception);

                        } catch (RuntimeException exception) {

                            String message =
                                    safeMessage(
                                            exception);

                            writeLine(
                                    stream,
                                    "");

                            writeLine(
                                    stream,
                                    "[SIWA ERROR] "
                                            + message);

                            showFatalError(
                                    shell,
                                    message);

                            return Status.error(
                                    "Unexpected SIWA ELF build failure.",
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
    // PROJECT
    // =========================================================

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

    // =========================================================
    // HEADER
    // =========================================================

    private void writeHeader(
            MessageConsoleStream stream,
            IProject project) {

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "SIWA ELF BUILD");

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
                "Generating SIWA bare-metal ELF...");

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "ISA/ABI and memory layout are loaded "
                        + "from the SIWA architecture profile.");

        writeLine(
                stream,
                "");
    }

    // =========================================================
    // RESULT
    // =========================================================

    private void writeResult(
            MessageConsoleStream stream,
            ProjectElfBuildResult result) {

        writeLine(
                stream,
                "------------------------------------------------------------");

        writeLine(
                stream,
                "TOOLCHAIN");

        writeLine(
                stream,
                "------------------------------------------------------------");

        writeLine(
                stream,
                "Compiler: "
                        + (result.compiler() == null
                                ? "unavailable"
                                : result.compiler()));

        if (!result.executed()) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "[NOT EXECUTED] "
                            + result.message());

            writeSummary(
                    stream,
                    result);

            return;
        }

        RuntimeFiles runtime =
                result.runtimeFiles();

        if (runtime != null) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "------------------------------------------------------------");

            writeLine(
                    stream,
                    "GENERATED RUNTIME");

            writeLine(
                    stream,
                    "------------------------------------------------------------");

            writeLine(
                    stream,
                    "Startup:");

            writeLine(
                    stream,
                    "  "
                            + runtime.startupSource());

            writeLine(
                    stream,
                    "Linker script:");

            writeLine(
                    stream,
                    "  "
                            + runtime.linkerScript());

            writeLine(
                    stream,
                    "Stack reservation:");

            writeLine(
                    stream,
                    "  "
                            + runtime.stackSizeBytes()
                            + " bytes");
        }

        StartupBuildResult startup =
                result.startupBuild();

        if (startup != null) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "------------------------------------------------------------");

            writeLine(
                    stream,
                    "STARTUP OBJECT");

            writeLine(
                    stream,
                    "------------------------------------------------------------");

            writeLine(
                    stream,
                    startup.success()
                            ? "Result: SUCCESS"
                            : "Result: ERROR");

            writeLine(
                    stream,
                    "Exit code: "
                            + startup.exitCode());

            writeLine(
                    stream,
                    "Object:");

            writeLine(
                    stream,
                    "  "
                            + startup.objectFile());

            writeLine(
                    stream,
                    "Command:");

            writeLine(
                    stream,
                    "  "
                            + formatCommand(
                                    startup.command()));

            writeLine(
                    stream,
                    "Output:");

            writeIndentedOutput(
                    stream,
                    startup.output());
        }

        if (result.linkCommand() != null
                && !result.linkCommand().isEmpty()) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "------------------------------------------------------------");

            writeLine(
                    stream,
                    "LINK");

            writeLine(
                    stream,
                    "------------------------------------------------------------");

            writeLine(
                    stream,
                    result.success()
                            ? "Result: SUCCESS"
                            : "Result: ERROR");

            writeLine(
                    stream,
                    "Exit code: "
                            + result.linkExitCode());

            writeLine(
                    stream,
                    "Command:");

            writeLine(
                    stream,
                    "  "
                            + formatCommand(
                                    result.linkCommand()));

            writeLine(
                    stream,
                    "Output:");

            writeIndentedOutput(
                    stream,
                    result.linkOutput());

            if (runtime != null) {

                writeLine(
                        stream,
                        "ELF:");

                writeLine(
                        stream,
                        "  "
                                + runtime.elfFile());

                writeLine(
                        stream,
                        "Map:");

                writeLine(
                        stream,
                        "  "
                                + runtime.mapFile());
            }
        }

        writeSummary(
                stream,
                result);
    }

    // =========================================================
    // SUMMARY
    // =========================================================

    private void writeSummary(
            MessageConsoleStream stream,
            ProjectElfBuildResult result) {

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
                "Result: "
                        + (result.success()
                                ? "SUCCESS"
                                : "FAILED"));

        writeLine(
                stream,
                "Message: "
                        + result.message());

        if (result.runtimeFiles() != null) {

            writeLine(
                    stream,
                    "ELF: "
                            + result
                                    .runtimeFiles()
                                    .elfFile());

            writeLine(
                    stream,
                    "Map: "
                            + result
                                    .runtimeFiles()
                                    .mapFile());
        }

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

    private String quoteIfRequired(
            String argument) {

        if (argument == null) {

            return "";
        }

        if (argument.contains(" ")
                || argument.contains("\t")) {

            return "\""
                    + argument.replace(
                            "\"",
                            "\\\"")
                    + "\"";
        }

        return argument;
    }

    // =========================================================
    // OUTPUT
    // =========================================================

    private void writeIndentedOutput(
            MessageConsoleStream stream,
            String output) {

        if (output == null
                || output.isBlank()) {

            writeLine(
                    stream,
                    "  <no output>");

            return;
        }

        for (String line
                : output.split(
                        "\\R",
                        -1)) {

            writeLine(
                    stream,
                    "  "
                            + line);
        }
    }

    private void writeLine(
            MessageConsoleStream stream,
            String text) {

        if (stream != null) {

            stream.println(
                    text == null
                            ? ""
                            : text);
        }
    }

    private void closeStream(
            MessageConsoleStream stream) {

        if (stream == null) {

            return;
        }

        try {

            stream.close();

        } catch (IOException exception) {

            // Console closing must not affect the build.
        }
    }

    // =========================================================
    // ERRORS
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
                                    "SIWA ELF Build",
                                    message);
                        });
    }

    private String safeMessage(
            Throwable throwable) {

        if (throwable == null) {

            return "Unknown error.";
        }

        String message =
                throwable.getMessage();

        if (message == null
                || message.isBlank()) {

            return throwable
                    .getClass()
                    .getSimpleName();
        }

        return message;
    }
}