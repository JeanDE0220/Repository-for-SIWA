/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Importa la información arquitectónica producida en el entorno VCS/RTL externo.
 * Solicita una carpeta, procesa el resultado en un trabajo Eclipse y muestra los datos importados.
 */
public final class ImportSiwaVcsResultHandler
        extends AbstractHandler {

    /**
     * Solicita el directorio de resultados y programa su importación.
     *
     * @param event evento del comando Eclipse.
     * @return {@code null} si se cancela o tras iniciar el trabajo.
     * @throws ExecutionException excepción declarada por el manejador.
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        // Proyecto al que se incorporarán los resultados VCS.
        IProject project =
                resolveProject(
                        event);

        // Ventana utilizada para solicitar el directorio de entrada.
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

        // Diálogo de selección de la carpeta que contiene el resultado JSON.
        DirectoryDialog dialog =
                new DirectoryDialog(
                        shell);

        dialog.setText(
                "Importar resultado SIWA VCS");

        dialog.setMessage(
                "Seleccione la carpeta que contiene "
                        + "siwa-vcs-result.json");

        // Ruta de carpeta elegida por el usuario.
        String selected =
                dialog.open();

        if (selected == null
                || selected.isBlank()) {

            return null;
        }

        // Carpeta de origen convertida en ruta absoluta normalizada.
        Path sourceDirectory =
                Path.of(
                        selected)
                        .toAbsolutePath()
                        .normalize();

        // Trabajo Eclipse que importa el resultado sin bloquear la interfaz.
        Job job =
                new Job(
                        "Importar resultado SIWA VCS") {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        // Consola compartida de operaciones VCS.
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

                            // Resultado de la operación de importación.
                            ImportResult imported =
                                    SiwaVcsResultImporter
                                            .importResult(
                                                    project,
                                                    sourceDirectory);

                            // Estado arquitectónico obtenido del paquete importado.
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

                                // Identificador del registro entero que se consulta.
                                String register =
                                        "x" + index;

                                // Valor importado para el registro actual, si existe.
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

    /**
     * Representa un valor de 32 bits en notación hexadecimal.
     *
     * @param value dato numérico que se desea mostrar.
     * @return texto hexadecimal o UNKNOWN si el valor es nulo.
     */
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

    /**
     * Convierte un valor opcional a texto de consola.
     *
     * @param value valor de entrada.
     * @return representación del valor o UNKNOWN si es nulo.
     */
    private static String valueOrUnknown(
            Object value) {

        return value == null
                ? "UNKNOWN"
                : String.valueOf(
                        value);
    }

    /**
     * Obtiene el proyecto seleccionado en Eclipse.
     *
     * @param event contexto del comando.
     * @return proyecto Eclipse o {@code null}.
     */
    private static IProject resolveProject(
            ExecutionEvent event) {

        // Selección activa que proporciona el contexto del proyecto.
        Object selection =
                HandlerUtil
                        .getCurrentSelection(
                                event);

        if (!(selection
                instanceof IStructuredSelection structured)) {

            return null;
        }

        // Elemento seleccionado que se intenta convertir a proyecto.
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