/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import java.nio.file.Path;
import java.util.Map;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;

import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;

import org.eclipse.core.runtime.jobs.Job;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;

import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Shell;

import org.eclipse.ui.handlers.HandlerUtil;

import org.eclipse.ui.console.MessageConsole;
import org.eclipse.ui.console.MessageConsoleStream;

import cr.ac.tec.siwa.eclipse.Activator;

import cr.ac.tec.siwa.eclipse.execution.vcs.SiwaVcsConsole;
import cr.ac.tec.siwa.eclipse.execution.vcs.SiwaVcsResult;
import cr.ac.tec.siwa.eclipse.execution.vcs.SiwaVcsResultImporter;
import cr.ac.tec.siwa.eclipse.execution.vcs.SiwaVcsResultImporter.ImportResult;

/**
 * Imports structured architectural information
 * produced externally by the VCS/RTL environment.
 */
public final class ImportSiwaVcsResultHandler
        extends AbstractHandler {

    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        IProject project =
                resolveProject(
                        event);

        Shell shell =
                HandlerUtil.getActiveShell(
                        event);

        if (project == null) {

            MessageDialog.openError(
                    shell,
                    "SIWA VCS",
                    "Seleccione un proyecto SIWA.");

            return null;
        }

        DirectoryDialog dialog =
                new DirectoryDialog(
                        shell);

        dialog.setText(
                "Importar resultado SIWA VCS");

        dialog.setMessage(
                "Seleccione la carpeta que contiene "
                        + "siwa-vcs-result.json");

        String selected =
                dialog.open();

        if (selected == null
                || selected.isBlank()) {

            return null;
        }

        Path sourceDirectory =
                Path.of(
                        selected)
                        .toAbsolutePath()
                        .normalize();

        Job job =
                new Job(
                        "Importar resultado SIWA VCS") {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        MessageConsole console =
                                SiwaVcsConsole
                                        .getConsole();

                        console.activate();

                        try (MessageConsoleStream stream =
                                console.newMessageStream()) {

                            stream.println(
                                    "============================================================");

                            stream.println(
                                    "IMPORTACIÓN VCS -> SIWA");

                            stream.println(
                                    "Proyecto: "
                                            + project.getName());

                            stream.println(
                                    "Origen:");

                            stream.println(
                                    "  "
                                            + sourceDirectory);

                            stream.println();

                            ImportResult imported =
                                    SiwaVcsResultImporter
                                            .importResult(
                                                    project,
                                                    sourceDirectory);

                            SiwaVcsResult result =
                                    imported.result();

                            stream.println(
                                    "Schema: siwa-vcs-result v1");

                            stream.println(
                                    "Backend: "
                                            + valueOrUnknown(
                                                    result.getBackend()));

                            stream.println(
                                    "Execution ID: "
                                            + valueOrUnknown(
                                                    result.getExecutionId()));

                            stream.println(
                                    "Status: "
                                            + valueOrUnknown(
                                                    result.getStatus()));

                            stream.println(
                                    "Stop reason: "
                                            + valueOrUnknown(
                                                    result.getStopReason()));

                            stream.println(
                                    "PC: "
                                            + formatHex(
                                                    result.getPc()));

                            stream.println(
                                    "Última instrucción: "
                                            + formatHex(
                                                    result.getLastInstruction()));

                            stream.println(
                                    "Retired instructions: "
                                            + valueOrUnknown(
                                                    result.getRetiredInstructions()));

                            stream.println(
                                    "mtime: "
                                            + valueOrUnknown(
                                                    result.getMtime()));

                            stream.println(
                                    "Trap pendiente: "
                                            + valueOrUnknown(
                                                    result.getTrapPending()));

                            stream.println();

                            stream.println(
                                    "Registros importados: "
                                            + result
                                                    .getRegisters()
                                                    .size());

                            for (int index = 0;
                                 index < 32;
                                 index++) {

                                String register =
                                        "x" + index;

                                Long value =
                                        result
                                                .getRegisters()
                                                .get(
                                                        register);

                                if (value != null) {

                                    stream.println(
                                            String.format(
                                                    "  x%-2d = 0x%08X",
                                                    index,
                                                    value));
                                }
                            }

                            stream.println();

                            stream.println(
                                    "CSR importados: "
                                            + result
                                                    .getCsrs()
                                                    .size());

                            for (Map.Entry<String, Long> entry
                                    : result
                                            .getCsrs()
                                            .entrySet()) {

                                stream.println(
                                        String.format(
                                                "  %-10s = 0x%08X",
                                                entry.getKey(),
                                                entry.getValue()));
                            }

                            stream.println();

                            stream.println(
                                    "Resultado almacenado en:");

                            stream.println(
                                    "  "
                                            + imported.importDirectory());

                            stream.println();

                            stream.println(
                                    "[OK] Resultado VCS importado.");

                            stream.println(
                                    "============================================================");

                            project.refreshLocal(
                                    IResource.DEPTH_INFINITE,
                                    monitor);

                            return Status.OK_STATUS;

                        } catch (Exception exception) {

                            return new Status(
                                    IStatus.ERROR,
                                    Activator.PLUGIN_ID,
                                    "No fue posible importar "
                                            + "el resultado VCS.",
                                    exception);
                        }
                    }
                };

        job.setUser(
                true);

        job.schedule();

        return null;
    }

    private static String formatHex(
            Long value) {

        if (value == null) {

            return "UNKNOWN";
        }

        return String.format(
                "0x%08X",
                value
                        & 0xFFFFFFFFL);
    }

    private static String valueOrUnknown(
            Object value) {

        return value == null
                ? "UNKNOWN"
                : String.valueOf(
                        value);
    }

    private static IProject resolveProject(
            ExecutionEvent event) {

        Object selection =
                HandlerUtil
                        .getCurrentSelection(
                                event);

        if (!(selection
                instanceof IStructuredSelection structured)) {

            return null;
        }

        Object first =
                structured.getFirstElement();

        if (first
                instanceof IProject project) {

            return project;
        }

        if (first
                instanceof IResource resource) {

            return resource.getProject();
        }

        if (first
                instanceof IAdaptable adaptable) {

            IProject project =
                    adaptable.getAdapter(
                            IProject.class);

            if (project != null) {

                return project;
            }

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