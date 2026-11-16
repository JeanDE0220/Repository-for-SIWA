/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;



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

import org.eclipse.ui.handlers.HandlerUtil;

import org.eclipse.ui.console.MessageConsole;
import org.eclipse.ui.console.MessageConsoleStream;

import cr.ac.tec.siwa.eclipse.Activator;

import cr.ac.tec.siwa.eclipse.execution.vcs.SiwaVcsConsole;
import cr.ac.tec.siwa.eclipse.execution.vcs.SiwaVcsPackageExporter;
import cr.ac.tec.siwa.eclipse.execution.vcs.SiwaVcsPackageExporter.ArtifactInfo;
import cr.ac.tec.siwa.eclipse.execution.vcs.SiwaVcsPackageExporter.ExportResult;

/**
 * Gestiona la exportación de paquetes de ejecución SIWA para VCS/RTL.
 *
 * Permite generar los artefactos necesarios para una transferencia manual
 * al entorno de referencia, sin realizar conexiones SSH ni ejecutar
 * automáticamente VCS desde Eclipse.
 */
public final class ExportSiwaVcsPackageHandler
        extends AbstractHandler {

    /**
     * Inicia la generación del paquete de ejecución para VCS.
     *
     * @param event evento que contiene la selección activa de Eclipse.
     * @return {@code null} después de programar el trabajo o cancelar.
     * @throws ExecutionException excepción declarada por el manejador.
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        // Proyecto seleccionado para exportar los artefactos de ejecución.
        IProject project =
                resolveProject(
                        event);

        if (project == null) {

            MessageDialog.openError(
                    HandlerUtil.getActiveShell(
                            event),
                    "SIWA VCS",
                    "Seleccione un proyecto SIWA.");

            return null;
        }

        // Trabajo en segundo plano encargado de generar el paquete VCS.
        Job job =
                new Job(
                        "Exportar paquete SIWA para VCS") {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        // Consola utilizada para mostrar la exportación.
                        MessageConsole console =
                                SiwaVcsConsole
                                        .getConsole();

                        console.activate();

                        try (MessageConsoleStream stream =
                                console.newMessageStream()) {

                            stream.println(
                                    "============================================================");

                            stream.println(
                                    "EXPORTACIÓN SIWA -> VCS");

                            stream.println(
                                    "Proyecto: "
                                            + project.getName());

                            stream.println(
                                    "Modo: transferencia manual");

                            stream.println(
                                    "SSH: no");

                            stream.println(
                                    "Ejecución automática de VCS: no");

                            stream.println();

                            // Resultado de la generación del paquete de ejecución.
                            ExportResult result =
                                    SiwaVcsPackageExporter
                                            .export(
                                                    project);

                            stream.println(
                                    "Paquete generado:");

                            stream.println(
                                    "  "
                                            + result.packageDirectory());

                            stream.println();

                            stream.println(
                                    "Artefactos:");

                            // Presenta los metadatos de cada artefacto exportado.
                            for (ArtifactInfo artifact
                                    : result.artifacts()) {

                                stream.println(
                                        "  "
                                                + artifact.logicalName()
                                                + " -> "
                                                + artifact.fileName());

                                stream.println(
                                        "    size: "
                                                + artifact.sizeBytes()
                                                + " bytes");

                                stream.println(
                                        "    sha256: "
                                                + artifact.sha256());
                            }

                            stream.println();

                            stream.println(
                                    "Request:");

                            stream.println(
                                    "  "
                                            + result.requestFile());

                            stream.println(
                                    "Plantilla de resultado:");

                            stream.println(
                                    "  "
                                            + result.resultTemplateFile());

                            stream.println();

                            stream.println(
                                    "[OK] Paquete VCS preparado.");

                            stream.println(
                                    "El paquete no contiene RTL "
                                            + "ni Verification.");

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
                                    "No fue posible exportar "
                                            + "el paquete VCS.",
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
     * Identifica el proyecto Eclipse asociado a la selección actual.
     *
     * @param event evento del comando de exportación.
     * @return proyecto seleccionado o {@code null} si no existe.
     */
    private static IProject resolveProject(
            ExecutionEvent event) {

        // Selección actual del usuario en Eclipse.
        Object selection =
                HandlerUtil
                        .getCurrentSelection(
                                event);

        if (!(selection
                instanceof IStructuredSelection structured)) {

            return null;
        }

        // Primer elemento de la selección estructurada.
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

            // Intenta recuperar directamente un proyecto Eclipse.
            IProject project =
                    adaptable.getAdapter(
                            IProject.class);

            if (project != null) {

                return project;
            }

            // Recupera el proyecto mediante un recurso adaptable.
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