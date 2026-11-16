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

import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccExecutor.ObjectBuildResult;
import cr.ac.tec.siwa.eclipse.toolchain.SiwaGccExecutor.ProjectObjectBuildResult;

/**
 * Genera archivos objeto GCC para las fuentes del proyecto SIWA seleccionado.
 *
 * <p>Cada fuente admitida se compila mediante GCC con {@code -c} y produce
 * el archivo {@code .o} correspondiente.
 *
 * <p>La ISA y el ABI utilizados por la compilación se obtienen del perfil
 * arquitectónico central de SIWA mediante el ejecutor GCC.
 *
 * <p>Ejemplo:
 *
 * <pre>
 * main.c -> main.o
 * </pre>
 */
public final class BuildSiwaObjectsHandler
        extends AbstractHandler {

    /**
     * Formato utilizado para registrar las marcas temporales de inicio
     * y finalización de la construcción en la consola SIWA GCC.
     */
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern(
                    "yyyy-MM-dd HH:mm:ss");

    /**
     * Ejecuta la generación de archivos objeto para el proyecto SIWA
     * seleccionado.
     *
     * @param event evento asociado con el comando de Eclipse
     * @return siempre {@code null}
     * @throws ExecutionException si no puede inspeccionarse el proyecto
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        /*
         * Proyecto seleccionado actualmente en Eclipse.
         */
        IProject project =
                resolveSelectedProject(
                        event);

        /*
         * Shell activo utilizado para mostrar mensajes al usuario.
         */
        Shell shell =
                HandlerUtil.getActiveShell(
                        event);

        /*
         * Debe existir un proyecto seleccionado antes de ejecutar
         * la construcción de archivos objeto.
         */
        if (project == null) {

            MessageDialog.openWarning(
                    shell,
                    "SIWA Object Build",
                    "Select a SIWA project first.");

            return null;
        }

        /*
         * El proyecto seleccionado debe tener habilitado el soporte SIWA.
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
         * Reutilizar la consola SIWA GCC para centralizar la salida
         * de las operaciones del toolchain.
         */
        MessageConsole console =
                SiwaGccConsole
                        .prepareForRun();

        /*
         * Flujo utilizado por esta ejecución para escribir en la consola.
         */
        MessageConsoleStream stream =
                console
                        .newMessageStream();

        writeHeader(
                stream,
                project);

        /*
         * La ejecución de GCC se realiza en un Job de Eclipse para
         * mantener receptiva la interfaz de usuario.
         */
        Job job =
                new Job(
                        "SIWA Object Build - "
                                + project.getName()) {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        /*
                         * El Job puede cancelarse antes de iniciar
                         * la compilación.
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
                             * Ejecutar la generación real de archivos objeto
                             * implementada en SiwaGccExecutor.
                             */
                            ProjectObjectBuildResult result =
                                    SiwaGccExecutor
                                            .buildObjectFiles(
                                                    project);

                            /*
                             * Mostrar el resultado completo de la construcción
                             * en la consola SIWA GCC.
                             */
                            writeResult(
                                    stream,
                                    result);

                            /*
                             * Un error del compilador no representa un fallo
                             * interno del Job de Eclipse.
                             *
                             * GCC puede devolver legítimamente un código de
                             * salida distinto de cero cuando el código fuente
                             * contiene errores de compilación.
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
         * Mostrar el Job en la interfaz de progreso de Eclipse.
         */
        job.setUser(
                true);

        job.schedule();

        return null;
    }

    // =========================================================
    // SELECCIÓN DEL PROYECTO
    // =========================================================

    /**
     * Resuelve el proyecto Eclipse seleccionado en Project Explorer.
     *
     * @param event evento de ejecución actual
     * @return proyecto seleccionado o {@code null}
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

        /*
         * Primer elemento de la selección actual.
         */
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
     * Escribe el encabezado de una ejecución de construcción
     * de archivos objeto SIWA.
     *
     * @param stream flujo de la consola SIWA GCC
     * @param project proyecto que se procesará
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
         * La ISA y el ABI se obtienen del perfil arquitectónico
         * central de SIWA.
         */
        writeLine(
                stream,
                "ISA/ABI flags are loaded from the "
                        + "SIWA architecture profile.");

        writeLine(
                stream,
                "");
    }

    // =========================================================
    // RESULTADO DEL PROYECTO
    // =========================================================

    /**
     * Escribe en la consola Eclipse el resultado completo de la generación
     * de archivos objeto.
     *
     * @param stream flujo de la consola
     * @param result resultado agregado del proyecto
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
         * GCC puede no haberse ejecutado cuando la cadena de herramientas
         * no está disponible.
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

        /*
         * Resultados individuales de cada fuente procesada.
         */
        List<ObjectBuildResult> results =
                result.fileResults();

        for (int index = 0;
                index < results.size();
                index++) {

            /*
             * Resultado de la fuente correspondiente al índice actual.
             */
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
    // RESULTADO POR ARCHIVO
    // =========================================================

    /**
     * Escribe el resultado correspondiente a un archivo fuente C o Assembly.
     *
     * @param stream flujo de consola
     * @param result resultado de la fuente
     * @param current posición actual dentro del conjunto
     * @param total cantidad total de archivos procesados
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
         * Mostrar la ruta prevista del archivo objeto incluso si
         * la generación falló.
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
         * Mostrar el comando GCC exacto utilizado para la fuente.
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

        /*
         * Salida combinada devuelta por la invocación GCC.
         */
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
     * Escribe el resumen final de la construcción de archivos objeto.
     *
     * @param stream flujo de consola
     * @param result resultado agregado del proyecto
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
                "Source files processed: "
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
    // FORMATO DEL COMANDO GCC
    // =========================================================

    /**
     * Convierte el comando utilizado por ProcessBuilder en una línea legible.
     *
     * @param command lista de argumentos del comando
     * @return representación textual del comando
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
     * Agrega comillas a los argumentos que contienen espacios en blanco.
     *
     * @param argument argumento individual
     * @return argumento preparado para presentación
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
    // SALIDA
    // =========================================================

    /**
     * Escribe diagnósticos GCC de varias líneas aplicando sangría.
     *
     * @param stream flujo de consola
     * @param output salida producida por GCC
     */
    private void writeIndentedOutput(
            MessageConsoleStream stream,
            String output) {

        /*
         * Líneas individuales de la salida del compilador.
         */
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
     * Escribe una línea en la consola SIWA.
     *
     * @param stream flujo de consola
     * @param text texto que se escribirá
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
     * Cierra de forma segura el flujo de consola Eclipse.
     *
     * @param stream flujo que se cerrará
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
             * Un fallo al cerrar la consola no debe modificar
             * el resultado de la compilación de objetos.
             */
        }
    }

    // =========================================================
    // ERRORES INTERNOS
    // =========================================================

    /**
     * Muestra un diálogo únicamente ante fallos internos del complemento,
     * no ante errores normales del código fuente reportados por GCC.
     *
     * @param shell ventana activa
     * @param message mensaje que se mostrará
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
    // MENSAJE DE ERROR SEGURO
    // =========================================================

    /**
     * Obtiene un mensaje utilizable a partir de una excepción.
     *
     * @param throwable excepción recibida
     * @return mensaje disponible o nombre del tipo de excepción
     */
    private String safeMessage(
            Throwable throwable) {

        if (throwable == null) {

            return "Unknown error.";
        }

        /*
         * Mensaje proporcionado por la excepción.
         */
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