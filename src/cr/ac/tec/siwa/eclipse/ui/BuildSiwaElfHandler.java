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

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaBareMetalRuntimeGenerator.RuntimeFiles;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaElfInstructionValidator;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaElfInstructionValidator.UnsupportedInstruction;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaElfInstructionValidator.ValidationResult;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaGccConsole;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaGccExecutor;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaGccExecutor.ProjectElfBuildResult;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaGccExecutor.StartupBuildResult;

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
 *
 * Stage 20.11:
 *
 * After linking succeeds, the final program.elf is
 * disassembled using:
 *
 * objdump -d -M no-aliases
 *
 * Every real decoded instruction is then checked
 * against the current SIWA hardware instruction
 * profile provided by SiwaArchitecture.
 *
 * IMPORTANT:
 *
 * A program-level validation failure is an expected
 * result of the SIWA validation process.
 *
 * Therefore:
 *
 * - Unsupported instructions produce FAILED in the
 *   SIWA GCC Console.
 *
 * - They do NOT generate an Eclipse internal
 *   "Problem Occurred" Job error.
 *
 * Real plugin exceptions still produce Eclipse
 * error statuses.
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

                            // =============================================
                            // ETAPA 20.9
                            // Generar ELF SIWA completo.
                            // =============================================

                            ProjectElfBuildResult result =
                                    SiwaGccExecutor
                                            .buildElf(
                                                    project);

                            // =============================================
                            // ETAPA 20.11
                            // Validar instrucciones reales del ELF.
                            // =============================================

                            ValidationResult instructionValidation =
                                    null;

                            /*
                             * La validación post-link solamente puede
                             * ejecutarse si program.elf fue generado
                             * correctamente.
                             */
                            if (result.success()
                                    && result.runtimeFiles() != null
                                    && result
                                            .runtimeFiles()
                                            .elfFile() != null) {

                                instructionValidation =
                                        SiwaElfInstructionValidator
                                                .validate(
                                                        result.compiler(),
                                                        result
                                                                .runtimeFiles()
                                                                .elfFile());
                            }

                            /*
                             * Mostrar tanto:
                             *
                             * - resultado de generación del ELF;
                             * - resultado de validación de instrucciones.
                             */
                            writeResult(
                                    stream,
                                    result,
                                    instructionValidation);

                            /*
                             * IMPORTANTE:
                             *
                             * Un resultado FAILED producido porque el
                             * programa contiene una instrucción no
                             * compatible con SIWA NO representa un fallo
                             * interno del plugin.
                             *
                             * También un fallo normal de compilación/link
                             * causado por el programa del usuario ya queda
                             * documentado en SIWA GCC Console.
                             *
                             * Por ello el Job termina correctamente desde
                             * el punto de vista de Eclipse.
                             *
                             * Las excepciones reales siguen siendo tratadas
                             * en los bloques catch inferiores.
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

                            /*
                             * CoreException represents an actual
                             * infrastructure/plugin execution failure.
                             */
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

                            /*
                             * Unexpected Java/runtime errors remain
                             * real Eclipse Job failures.
                             */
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
            ProjectElfBuildResult result,
            ValidationResult instructionValidation) {

        // -----------------------------------------------------
        // TOOLCHAIN
        // -----------------------------------------------------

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

            /*
             * La validación de instrucciones no puede
             * ejecutarse si el ELF tampoco fue generado.
             */
            writeInstructionValidation(
                    stream,
                    instructionValidation);

            writeSummary(
                    stream,
                    result,
                    instructionValidation);

            return;
        }

        RuntimeFiles runtime =
                result.runtimeFiles();

        // -----------------------------------------------------
        // GENERATED RUNTIME
        // -----------------------------------------------------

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

        // -----------------------------------------------------
        // STARTUP OBJECT
        // -----------------------------------------------------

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

        // -----------------------------------------------------
        // LINK
        // -----------------------------------------------------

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

        // -----------------------------------------------------
        // ETAPA 20.11
        // VALIDACIÓN DE INSTRUCCIONES ELF
        // -----------------------------------------------------

        writeInstructionValidation(
                stream,
                instructionValidation);

        // -----------------------------------------------------
        // RESUMEN FINAL
        // -----------------------------------------------------

        writeSummary(
                stream,
                result,
                instructionValidation);
    }

    // =========================================================
    // ETAPA 20.11 - VALIDACIÓN DE INSTRUCCIONES ELF
    // =========================================================

    /**
     * Writes the result of validating the real
     * machine instructions contained in program.elf.
     */
    private void writeInstructionValidation(
            MessageConsoleStream stream,
            ValidationResult result) {

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "------------------------------------------------------------");

        writeLine(
                stream,
                "VALIDACIÓN DE INSTRUCCIONES ELF SIWA");

        writeLine(
                stream,
                "------------------------------------------------------------");

        /*
         * Un resultado null significa que el link
         * no produjo un ELF que pudiera analizarse.
         */
        if (result == null) {

            writeLine(
                    stream,
                    "Resultado: NO EJECUTADO");

            writeLine(
                    stream,
                    "La validación no se ejecutó porque "
                            + "el ELF no fue generado correctamente.");

            return;
        }

        writeLine(
                stream,
                "Resultado: "
                        + (result.success()
                                ? "SUCCESS"
                                : "FAILED"));

        writeLine(
                stream,
                "objdump: "
                        + (result.objdump() == null
                                ? "unavailable"
                                : result.objdump()));

        /*
         * Mostrar el comando exacto utilizado para
         * la validación post-link.
         */
        if (result.command() != null
                && !result.command().isEmpty()) {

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
                "");

        writeLine(
                stream,
                "Instructions analyzed: "
                        + result.totalInstructions());

        writeLine(
                stream,
                "Supported instructions: "
                        + result.supportedInstructions());

        writeLine(
                stream,
                "Unsupported instructions: "
                        + result.unsupportedInstructionCount());

        /*
         * Mostrar cada instrucción no soportada.
         */
        if (result.unsupportedInstructions() != null
                && !result
                        .unsupportedInstructions()
                        .isEmpty()) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "INSTRUCCIONES NO SOPORTADAS:");

            for (UnsupportedInstruction unsupported
                    : result.unsupportedInstructions()) {

                String symbol =
                        unsupported.symbol() == null
                                || unsupported
                                        .symbol()
                                        .isBlank()
                                                ? "<unknown symbol>"
                                                : unsupported.symbol();

                writeLine(
                        stream,
                        "  "
                                + unsupported.formattedAddress()
                                + "  "
                                + unsupported.mnemonic()
                                + "  ["
                                + symbol
                                + "]");

                /*
                 * Mantener la línea original del
                 * desensamblado como evidencia.
                 */
                if (unsupported.disassemblyLine() != null
                        && !unsupported
                                .disassemblyLine()
                                .isBlank()) {

                    writeLine(
                            stream,
                            "      "
                                    + unsupported
                                            .disassemblyLine());
                }
            }
        }

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Message: "
                        + result.message());

        /*
         * Mostrar la salida completa solamente cuando
         * objdump no pudo ejecutarse correctamente.
         *
         * No queremos imprimir todo el desensamblado
         * cuando simplemente se encontró una instrucción
         * incompatible.
         */
        if ((result.exitCode() != 0
                || !result.executed())
                && result.rawOutput() != null
                && !result.rawOutput().isBlank()) {

            writeLine(
                    stream,
                    "Output:");

            writeIndentedOutput(
                    stream,
                    result.rawOutput());
        }
    }

    // =========================================================
    // RESUMEN
    // =========================================================

    /**
     * Writes the combined result of:
     *
     * - ELF generation
     * - post-link instruction validation
     */
    private void writeSummary(
            MessageConsoleStream stream,
            ProjectElfBuildResult result,
            ValidationResult instructionValidation) {

        boolean overallSuccess =
                result.success()
                        && instructionValidation != null
                        && instructionValidation.success();

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "RESUMEN FINAL");

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "ELF build: "
                        + (result.success()
                                ? "SUCCESS"
                                : "FAILED"));

        if (instructionValidation == null) {

            writeLine(
                    stream,
                    "Instruction validation: NOT EXECUTED");

        } else {

            writeLine(
                    stream,
                    "Instruction validation: "
                            + (instructionValidation.success()
                                    ? "SUCCESS"
                                    : "FAILED"));
        }

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Resultado final: "
                        + (overallSuccess
                                ? "SUCCESS"
                                : "FAILED"));

        /*
         * Mensaje contextual final.
         */
        if (!result.success()) {

            writeLine(
                    stream,
                    "Message: "
                            + result.message());

        } else if (instructionValidation == null) {

            writeLine(
                    stream,
                    "Message: ELF generated, but instruction "
                            + "validation was not executed.");

        } else if (!instructionValidation.success()) {

            writeLine(
                    stream,
                    "Message: ELF generated successfully, "
                            + "but unsupported SIWA instructions "
                            + "were detected.");

        } else {

            writeLine(
                    stream,
                    "Message: SIWA ELF generated successfully "
                            + "and all executable instructions "
                            + "belong to the current hardware profile.");
        }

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

            /*
             * Cerrar la consola no debe alterar el
             * resultado del build.
             */
        }
    }

    // =========================================================
    // ERRORES INTERNOS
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