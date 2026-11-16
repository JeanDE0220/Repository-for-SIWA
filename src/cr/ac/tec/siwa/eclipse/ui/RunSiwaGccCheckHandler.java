/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Ejecuta la comprobación GCC del proyecto SIWA seleccionado.
 *
 * Registra comandos, salidas, códigos de retorno y resúmenes en la consola
 * SIWA GCC. Los diálogos se reservan para errores que impiden iniciar
 * la operación.
 */
public final class RunSiwaGccCheckHandler
        extends AbstractHandler {

    // Formato de fecha y hora utilizado en los encabezados y resúmenes.
    private static final DateTimeFormatter
            TIME_FORMAT =
                    DateTimeFormatter.ofPattern(
                            "yyyy-MM-dd HH:mm:ss");

    /**
     * Verifica el proyecto y programa la comprobación GCC en un trabajo Eclipse.
     *
     * @param event evento del comando.
     * @return {@code null} al cancelar o programar la comprobación.
     * @throws ExecutionException si falla la inspección inicial del proyecto.
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        // Proyecto SIWA seleccionado desde Eclipse.
        IProject project =
                resolveSelectedProject(
                        event);

        // Ventana utilizada para advertencias y errores graves.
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
         * Se prepara y muestra la consola antes de
         * iniciar el trabajo en segundo plano.
         */
        MessageConsole console =
                SiwaGccConsole
                        .prepareForRun();

        // Flujo compartido por la cabecera, resultados y resumen.
        MessageConsoleStream stream =
                console
                        .newMessageStream();

        writeHeader(
                stream,
                project);

        // Trabajo en segundo plano que ejecuta la comprobación.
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

                            // Resultado global devuelto por el ejecutor GCC.
                            ProjectCheckResult result =
                                    SiwaGccExecutor
                                            .checkProject(
                                                    project);

                            writeProjectResult(
                                    stream,
                                    result);

                            /*
                             * Los errores reportados por GCC no implican un
                             * fallo de ejecución del complemento. El trabajo
                             * de Eclipse termina normalmente aunque GCC
                             * devuelva un código de error.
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
    // SELECCIÓN DEL PROYECTO
    // =========================================================

    /**
     * Busca el proyecto en el elemento activo del explorador.
     *
     * @param event evento de Eclipse.
     * @return proyecto encontrado o {@code null}.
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

        // Elemento elegido en Project Explorer.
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
    // ENCABEZADO DE CONSOLA
    // =========================================================

    /**
     * Imprime la cabecera del registro de comprobación GCC.
     *
     * @param stream flujo de salida de la consola.
     * @param project proyecto seleccionado.
     */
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
    // RESULTADO DEL PROYECTO
    // =========================================================

    /**
     * Muestra la herramienta utilizada y el resultado global de la comprobación.
     *
     * @param stream salida de la consola.
     * @param result resultado de la comprobación del proyecto.
     */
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

        // Resultados individuales de los archivos verificados.
        List<FileCheckResult> fileResults =
                result.fileResults();

        for (int index = 0;
                index < fileResults.size();
                index++) {

            // Resultado del archivo que se está recorriendo.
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
    // RESULTADO POR ARCHIVO
    // =========================================================

    /**
     * Muestra el resultado de GCC correspondiente a un archivo.
     *
     * @param stream salida de la consola.
     * @param result resultado individual.
     * @param current posición del archivo.
     * @param total cantidad total de archivos.
     */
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

        // Salida estándar y diagnósticos capturados para el archivo.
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
    // RESUMEN
    // =========================================================

    /**
     * Muestra las cantidades de archivos revisados, errores y resultado final.
     *
     * @param stream salida de la consola.
     * @param result información global de la comprobación.
     */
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
    // FORMATO DEL COMANDO
    // =========================================================

    /**
     * Construye una representación legible de un comando y sus argumentos.
     *
     * @param command argumentos de ejecución del proceso.
     * @return comando representado como texto.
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
     * Añade comillas a argumentos que contienen espacios o tabulaciones.
     *
     * @param argument argumento del comando.
     * @return argumento preparado para mostrar en consola.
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
    // FORMATO DE SALIDA
    // =========================================================

    /**
     * Escribe cada línea de la salida con una sangría.
     *
     * @param stream salida de consola.
     * @param output texto de salida del compilador.
     */
    private void writeIndentedOutput(
            MessageConsoleStream stream,
            String output) {

        // Líneas de salida separadas para aplicar sangría.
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
     * Informa en consola que el trabajo fue cancelado.
     *
     * @param stream salida de consola.
     */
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

    /**
     * Escribe una línea en consola y admite valores nulos.
     *
     * @param stream destino de escritura.
     * @param text texto que se imprimirá.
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
    // FLUJO DE CONSOLA
    // =========================================================

    /**
     * Cierra el flujo sin convertir un fallo de cierre en error de GCC.
     *
     * @param stream flujo de consola que debe cerrarse.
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
             * Un error al cerrar la consola no debe
             * marcar la comprobación GCC como fallida.
             */
        }
    }

    // =========================================================
    // DIÁLOGO DE ERROR
    // =========================================================

    /**
     * Muestra un error grave mediante el hilo de interfaz SWT.
     *
     * @param shell ventana de destino.
     * @param message texto del error.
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
                                    "SIWA GCC Check",
                                    message);
                        });
    }

    // =========================================================
    // MENSAJE SEGURO
    // =========================================================

    /**
     * Obtiene un mensaje descriptivo para una excepción.
     *
     * @param throwable excepción que se desea describir.
     * @return mensaje disponible o texto alternativo.
     */
    private String safeMessage(
            Throwable throwable) {

        if (throwable == null) {

            return "Unknown error.";
        }

        // Mensaje proporcionado por la excepción.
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