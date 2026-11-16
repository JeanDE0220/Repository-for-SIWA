/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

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

import cr.ac.tec.siwa.eclipse.Activator;

import cr.ac.tec.siwa.eclipse.build.SiwaExecutionRequestFactory;
import cr.ac.tec.siwa.eclipse.build.SiwaExecutionRequestFactory.PreparationResult;

import cr.ac.tec.siwa.eclipse.core.SiwaProjectService;

import cr.ac.tec.siwa.eclipse.execution.SiwaBackendAvailability;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutableArtifacts;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionBackend;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionBackendRegistry;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionConsole;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionException;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionResult;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionSession;

import cr.ac.tec.siwa.eclipse.execution.differential.SiwaMiniRvSnapshotWriter;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaMiniRvSnapshotWriter.SnapshotPaths;

import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvBackend;
import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvSession;
import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvSession.NativeState;

/**
 * Ejecuta un proyecto SIWA utilizando el backend nativo MiniRV.
 *
 * Muestra el estado de ejecución en la consola y persiste un snapshot
 * arquitectónico para la comparación posterior con VCS/RTL.
 */
public final class RunSiwaMiniRvHandler
        extends AbstractHandler {

    /**
     * Valida el proyecto, prepara el backend y programa su ejecución.
     *
     * @param event evento emitido por el comando de Eclipse.
     * @return {@code null} al finalizar la activación del trabajo.
     * @throws ExecutionException si no puede inspeccionarse el proyecto.
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        // Proyecto SIWA elegido para la ejecución local.
        IProject project =
                resolveSelectedProject(
                        event);

        // Ventana propietaria de los mensajes de interfaz.
        Shell shell =
                HandlerUtil.getActiveShell(
                        event);

        if (project == null) {

            MessageDialog.openWarning(
                    shell,
                    "Ejecución SIWA MiniRV",
                    "Seleccione primero un proyecto SIWA.");

            return null;
        }

        try {

            if (!SiwaProjectService
                    .isSiwaProject(
                            project)) {

                MessageDialog.openWarning(
                        shell,
                        "Ejecución SIWA MiniRV",
                        "El soporte SIWA no está "
                                + "habilitado para este proyecto.");

                return null;
            }

        } catch (CoreException exception) {

            throw new ExecutionException(
                    "No fue posible inspeccionar "
                            + "el proyecto SIWA.",
                    exception);
        }

        // Backend MiniRV registrado por el complemento SIWA.
        SiwaExecutionBackend backend =
                SiwaExecutionBackendRegistry
                        .getInstance()
                        .getBackend(
                                SiwaMiniRvBackend.ID);

        if (backend == null) {

            MessageDialog.openError(
                    shell,
                    "Ejecución SIWA MiniRV",
                    "El backend SIWA MiniRV "
                            + "no está registrado.");

            return null;
        }

        // Estado de disponibilidad del ejecutable nativo.
        SiwaBackendAvailability availability =
                backend.probe();

        if (!availability.available()) {

            MessageDialog.openError(
                    shell,
                    "Ejecución SIWA MiniRV",
                    availability.message());

            return null;
        }

        // Consola de ejecución habilitada para mostrar la sesión.
        MessageConsole console =
                SiwaExecutionConsole
                        .prepareForRun();

        // Flujo donde se registran resultados y diagnósticos.
        MessageConsoleStream stream =
                console.newMessageStream();

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "EJECUCIÓN SIWA MINIRV");

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "Proyecto: "
                        + project.getName());

        writeLine(
                stream,
                "Backend: "
                        + availability.message());

        writeLine(
                stream,
                "");

        // Trabajo Eclipse que ejecuta el programa en segundo plano.
        Job job =
                new Job(
                        "Ejecución SIWA MiniRV - "
                                + project.getName()) {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        if (monitor.isCanceled()) {

                            closeStream(
                                    stream);

                            return Status.CANCEL_STATUS;
                        }

                        try {

                            // Artefactos compilados necesarios para preparar la ejecución.
                            SiwaExecutableArtifacts artifacts =
                                    resolveArtifacts(
                                            project);

                            // Solicitud preparada con configuración y límites de ejecución.
                            PreparationResult preparation =
                                    SiwaExecutionRequestFactory
                                            .prepare(
                                                    project,
                                                    artifacts,
                                                    false);

                            writeLine(
                                    stream,
                                    preparation.message());

                            writeLine(
                                    stream,
                                    "");

                            if (preparation
                                    .request()
                                    .hasBreakpointAddresses()) {

                                writeLine(
                                        stream,
                                        "Breakpoints PC enviados a MiniRV: "
                                                + preparation
                                                        .request()
                                                        .getBreakpointAddresses()
                                                        .size());

                                writeLine(
                                        stream,
                                        "");
                            }

                            try (SiwaExecutionSession session =
                                    backend.prepare(
                                            preparation.request())) {

                                writeSession(
                                        stream,
                                        session);

                                writeLine(
                                        stream,
                                        "");

                                writeLine(
                                        stream,
                                        "Ejecutando segmento acotado...");

                                /*
                                 * Ejecuta el programa mediante la abstracción
                                 * común de los backends SIWA.
                                 */
                                // Estado final obtenido de la sesión de ejecución.
                                SiwaExecutionResult result =
                                        session.run();

                                writeResult(
                                        stream,
                                        result,
                                        session);

                                /*
                                 * Consulta los registros arquitectónicos
                                 * mientras la sesión permanece activa.
                                 */
                                // Valores de los registros enteros de la sesión activa.
                                Map<Integer, Long> registers =
                                        session.readRegisters();

                                writeRegisters(
                                        stream,
                                        registers);

                                /*
                                 * Persiste el estado arquitectónico de MiniRV
                                 * antes de cerrar la sesión, ya que la lectura
                                 * de los CSR utiliza la sesión nativa activa.
                                 */
                                if (session
                                        instanceof SiwaMiniRvSession miniRvSession) {

                                    // Rutas del snapshot persistido para comparación diferencial.
                                    SnapshotPaths snapshot =
                                            SiwaMiniRvSnapshotWriter
                                                    .write(
                                                            project,
                                                            miniRvSession,
                                                            registers);

                                    writeLine(
                                            stream,
                                            "");

                                    writeLine(
                                            stream,
                                            "Snapshot arquitectónico MiniRV:");

                                    writeLine(
                                            stream,
                                            "  "
                                                    + snapshot
                                                            .snapshotFile());

                                    writeLine(
                                            stream,
                                            "Último snapshot:");

                                    writeLine(
                                            stream,
                                            "  "
                                                    + snapshot
                                                            .latestFile());
                                }

                                writeLine(
                                        stream,
                                        "");

                                writeLine(
                                        stream,
                                        "[OK] Integración Eclipse <-> "
                                                + "SIWA MiniRV completada.");
                            }

                            closeStream(
                                    stream);

                            return Status.OK_STATUS;

                        } catch (CoreException
                                | SiwaExecutionException exception) {

                            writeLine(
                                    stream,
                                    "");

                            writeLine(
                                    stream,
                                    "[ERROR] "
                                            + exception.getMessage());

                            showErrorAsync(
                                    exception.getMessage());

                            closeStream(
                                    stream);

                            return new Status(
                                    IStatus.ERROR,
                                    Activator.PLUGIN_ID,
                                    "Falló la ejecución "
                                            + "SIWA MiniRV.",
                                    exception);

                        } catch (InterruptedException exception) {

                            Thread.currentThread()
                                    .interrupt();

                            writeLine(
                                    stream,
                                    "[CANCELADO] "
                                            + "Ejecución interrumpida.");

                            closeStream(
                                    stream);

                            return Status.CANCEL_STATUS;
                        }
                    }
                };

        job.setUser(
                true);

        job.schedule();

        return null;
    }

    /**
     * Construye las rutas de los artefactos producidos por la compilación SIWA.
     *
     * @param project proyecto Eclipse que contiene el directorio de compilación.
     * @return descripción de los artefactos ejecutables.
     * @throws SiwaExecutionException si el proyecto carece de ubicación.
     */
    private static SiwaExecutableArtifacts
            resolveArtifacts(
                    IProject project)
                    throws SiwaExecutionException {

        if (project.getLocation() == null) {

            throw new SiwaExecutionException(
                    "No fue posible resolver "
                            + "la ruta del proyecto SIWA.");
        }

        // Directorio de artefactos compilados dentro de .siwa.
        Path buildDirectory =
                project
                        .getLocation()
                        .toFile()
                        .toPath()
                        .resolve(
                                ".siwa")
                        .resolve(
                                "build")
                        .toAbsolutePath()
                        .normalize();

        return SiwaExecutableArtifacts
                .builder(
                        buildDirectory.resolve(
                                "program.elf"))
                .binFile(
                        buildDirectory.resolve(
                                "program.bin"))
                .mapFile(
                        buildDirectory.resolve(
                                "program.map"))
                .listingFile(
                        buildDirectory.resolve(
                                "program.lst"))
                .manifestFile(
                        buildDirectory.resolve(
                                "manifest.json"))
                .build();
    }

    /**
     * Describe la sesión de ejecución y la versión del backend nativo.
     *
     * @param stream flujo de consola.
     * @param session sesión de ejecución preparada.
     */
    private static void writeSession(
            MessageConsoleStream stream,
            SiwaExecutionSession session) {

        writeLine(
                stream,
                "Sesión preparada: "
                        + session.getId());

        if (session
                instanceof SiwaMiniRvSession miniRv) {

            writeLine(
                    stream,
                    "Protocolo: "
                            + miniRv.getProtocolName()
                            + " v"
                            + miniRv.getProtocolVersion());

            writeLine(
                    stream,
                    "Backend nativo: "
                            + miniRv.getBackendVersion());

            writeLine(
                    stream,
                    "Upstream: "
                            + miniRv.getUpstreamCommit());

            writeLine(
                    stream,
                    "Ejecutable: "
                            + miniRv.getNativeExecutable());

            writeLine(
                    stream,
                    "Límite por ejecución: "
                            + miniRv.getRunInstructionLimit()
                            + " instrucciones");
        }
    }

    /**
     * Presenta el resultado y el estado arquitectónico devuelto por MiniRV.
     *
     * @param stream flujo de consola.
     * @param result resultado general de la ejecución.
     * @param session sesión usada para ejecutar el programa.
     */
    private static void writeResult(
            MessageConsoleStream stream,
            SiwaExecutionResult result,
            SiwaExecutionSession session) {

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "RESULTADO DE EJECUCIÓN");

        writeLine(
                stream,
                "----------------------");

        writeLine(
                stream,
                "Éxito: "
                        + result.success());

        writeLine(
                stream,
                "Estado de sesión: "
                        + result.finalState());

        writeLine(
                stream,
                result.message());

        if (session
                instanceof SiwaMiniRvSession miniRv) {

            // Estado nativo de MiniRV asociado a la última ejecución.
            NativeState nativeState =
                    miniRv.getLastNativeState();

            if (nativeState != null) {

                writeLine(
                        stream,
                        "Stop reason nativo: "
                                + nativeState.reason());

                writeLine(
                        stream,
                        "Retired: "
                                + nativeState
                                        .retiredInstructions());

                writeLine(
                        stream,
                        String.format(
                                "PC: 0x%08X",
                                nativeState.pc()
                                        & 0xFFFFFFFFL));

                writeLine(
                        stream,
                        String.format(
                                "Última instrucción: 0x%08X",
                                nativeState.lastInstruction()
                                        & 0xFFFFFFFFL));

                writeLine(
                        stream,
                        "Trap pendiente: "
                                + nativeState.trapPending());

                writeLine(
                        stream,
                        "mtime: "
                                + nativeState.mtime());
            }
        }
    }

    /**
     * Imprime los 32 registros enteros del estado arquitectónico.
     *
     * @param stream flujo de consola.
     * @param registers mapa de identificadores y valores de registros.
     */
    private static void writeRegisters(
            MessageConsoleStream stream,
            Map<Integer, Long> registers) {

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "REGISTROS");

        writeLine(
                stream,
                "---------");

        for (int base = 0;
             base < 32;
             base += 4) {

            // Línea de consola que agrupa cuatro registros consecutivos.
            StringBuilder line =
                    new StringBuilder();

            for (int offset = 0;
                 offset < 4;
                 offset++) {

                // Índice del registro entero que se está mostrando.
                int register =
                        base + offset;

                // Valor del registro o cero cuando no se encuentra en el mapa.
                long value =
                        registers.getOrDefault(
                                register,
                                0L);

                if (offset > 0) {

                    line.append(
                            "    ");
                }

                line.append(
                        String.format(
                                "x%-2d = 0x%08X",
                                register,
                                value & 0xFFFFFFFFL));
            }

            writeLine(
                    stream,
                    line.toString());
        }
    }

    /**
     * Obtiene el proyecto activo a partir de la selección de Eclipse.
     *
     * @param event contexto del comando.
     * @return proyecto seleccionado o {@code null}.
     */
    private static IProject
            resolveSelectedProject(
                    ExecutionEvent event) {

        if (!(HandlerUtil
                .getCurrentSelection(
                        event)
                instanceof IStructuredSelection selection)) {

            return null;
        }

        // Elemento seleccionado en el explorador de Eclipse.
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
     * Programa un diálogo de error en el hilo de interfaz SWT.
     *
     * @param message descripción del error.
     */
    private static void showErrorAsync(
            String message) {

        Display.getDefault()
                .asyncExec(
                        () ->
                                MessageDialog.openError(
                                        Display
                                                .getDefault()
                                                .getActiveShell(),
                                        "Ejecución SIWA MiniRV",
                                        message == null
                                                ? "Error desconocido."
                                                : message));
    }

    /**
     * Escribe una línea en la consola de ejecución MiniRV.
     *
     * @param stream destino de la escritura.
     * @param text contenido que se desea mostrar.
     */
    private static void writeLine(
            MessageConsoleStream stream,
            String text) {

        stream.println(
                text == null
                        ? ""
                        : text);
    }

    /**
     * Cierra la consola sin modificar el resultado de ejecución si el cierre falla.
     *
     * @param stream flujo que se debe cerrar.
     */
    private static void closeStream(
            MessageConsoleStream stream) {

        try {

            stream.close();

        } catch (IOException ignored) {

            /*
             * El cierre de la consola no cambia
             * el resultado de ejecución.
             */
        }
    }
}