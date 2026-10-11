/* Created by: Jean Paul Dobrosky Espinoza */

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
 * Exports a manually transferable execution package
 * for the external VCS/RTL reference environment.
 */
public final class ExportSiwaVcsPackageHandler
        extends AbstractHandler {

    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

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

        Job job =
                new Job(
                        "Exportar paquete SIWA para VCS") {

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