/* Created by: Jean Paul Dobrosky Espinoza */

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

import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvBackend;
import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvSession;
import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvSession.NativeState;

/**
 * Executes the selected SIWA project using
 * the native SIWA MiniRV backend.
 *
 * Stage 20.15-G implements bounded execution.
 *
 * Interactive pause, continue and breakpoints
 * belong to Stage 20.15-H.
 */
public final class RunSiwaMiniRvHandler
        extends AbstractHandler {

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

        SiwaBackendAvailability availability =
                backend.probe();

        if (!availability.available()) {

            MessageDialog.openError(
                    shell,
                    "Ejecución SIWA MiniRV",
                    availability.message());

            return null;
        }

        MessageConsole console =
                SiwaExecutionConsole
                        .prepareForRun();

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

                            SiwaExecutableArtifacts artifacts =
                                    resolveArtifacts(
                                            project);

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

                                SiwaExecutionResult result =
                                        session.run();

                                writeResult(
                                        stream,
                                        result,
                                        session);

                                Map<Integer, Long> registers =
                                        session.readRegisters();

                                writeRegisters(
                                        stream,
                                        registers);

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

    private static SiwaExecutableArtifacts
            resolveArtifacts(
                    IProject project)
                    throws SiwaExecutionException {

        if (project.getLocation() == null) {

            throw new SiwaExecutionException(
                    "No fue posible resolver "
                            + "la ruta del proyecto SIWA.");
        }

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

            StringBuilder line =
                    new StringBuilder();

            for (int offset = 0;
                 offset < 4;
                 offset++) {

                int register =
                        base + offset;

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

    private static IProject
            resolveSelectedProject(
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

    private static void writeLine(
            MessageConsoleStream stream,
            String text) {

        stream.println(
                text == null
                        ? ""
                        : text);
    }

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