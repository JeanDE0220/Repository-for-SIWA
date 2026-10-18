/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import java.io.IOException;
import java.nio.file.Path;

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

import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Shell;

import org.eclipse.ui.handlers.HandlerUtil;

import org.eclipse.ui.console.MessageConsole;
import org.eclipse.ui.console.MessageConsoleStream;

import cr.ac.tec.siwa.eclipse.execution.differential.SiwaArchitecturalSnapshot;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaArchitecturalSnapshotReader;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaDifferentialComparator;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaDifferentialComparator.ComparisonEntry;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaDifferentialComparator.DifferentialReport;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaDifferentialConsole;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaDifferentialReportWriter;

/**
 * Compares a SIWA MiniRV architectural snapshot
 * with a VCS/RTL result.
 */
public final class CompareSiwaBackendsHandler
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
                    "SIWA Differential",
                    "Seleccione un proyecto SIWA.");

            return null;
        }

        Shell shell =
                HandlerUtil.getActiveShell(
                        event);

        Path miniRvFile =
                selectJson(
                        shell,
                        "Seleccione resultado SIWA MiniRV");

        if (miniRvFile == null) {

            return null;
        }

        Path vcsFile =
                selectJson(
                        shell,
                        "Seleccione resultado VCS");

        if (vcsFile == null) {

            return null;
        }

        Job job =
                new Job(
                        "Comparar SIWA MiniRV con VCS") {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        MessageConsole console =
                                SiwaDifferentialConsole
                                        .getConsole();

                        console.activate();

                        MessageConsoleStream stream =
                                SiwaDifferentialConsole
                                        .newStream();

                        try {

                            stream.println(
                                    "============================================================");

                            stream.println(
                                    "COMPARACIÓN DIFERENCIAL SIWA MiniRV <-> VCS");

                            stream.println(
                                    "Proyecto: "
                                            + project.getName());

                            stream.println();

                            /*
                             * Read the normalized MiniRV snapshot.
                             */
                            SiwaArchitecturalSnapshot miniRv =
                                    SiwaArchitecturalSnapshotReader
                                            .read(
                                                    miniRvFile);

                            /*
                             * Read the normalized VCS result.
                             */
                            SiwaArchitecturalSnapshot vcs =
                                    SiwaArchitecturalSnapshotReader
                                            .read(
                                                    vcsFile);

                            /*
                             * Ensure that the first file is really
                             * a MiniRV result and the second one is
                             * a VCS result.
                             */
                            validateExpectedSchemas(
                                    miniRv,
                                    vcs);

                            /*
                             * Compare both architectural states.
                             */
                            DifferentialReport report =
                                    SiwaDifferentialComparator
                                            .compare(
                                                    miniRv,
                                                    vcs);

                            /*
                             * Print identification information for
                             * both snapshots.
                             */
                            printSnapshotInfo(
                                    stream,
                                    miniRv,
                                    vcs);

                            stream.println(
                                    "RESULTADOS");

                            stream.println(
                                    "----------");

                            /*
                             * MessageConsoleStream does not provide
                             * printf(), so each line is formatted
                             * first and then printed with println().
                             */
                            for (ComparisonEntry entry
                                    : report.entries()) {

                                String comparisonLine =
                                        String.format(
                                                "%-28s %-16s MiniRV=%-12s VCS=%s",
                                                entry.field(),
                                                entry.status(),
                                                entry.miniRvValue(),
                                                entry.vcsValue());

                                stream.println(
                                        comparisonLine);

                                if (entry.note() != null
                                        && !entry.note().isBlank()
                                        && entry.status()
                                                == SiwaDifferentialComparator
                                                        .ComparisonStatus
                                                        .NOT_COMPARABLE) {

                                    stream.println(
                                            "  Nota: "
                                                    + entry.note());
                                }
                            }

                            /*
                             * Persist a structured JSON report.
                             */
                            Path reportFile =
                                    SiwaDifferentialReportWriter
                                            .write(
                                                    project,
                                                    report);

                            stream.println();

                            stream.println(
                                    "RESUMEN");

                            stream.println(
                                    "-------");

                            stream.println(
                                    "MATCH: "
                                            + report.matchCount());

                            stream.println(
                                    "MISMATCH: "
                                            + report.mismatchCount());

                            stream.println(
                                    "NOT_COMPARABLE: "
                                            + report.notComparableCount());

                            stream.println(
                                    "Resultado general: "
                                            + report.overallStatus());

                            stream.println();

                            stream.println(
                                    "Reporte:");

                            stream.println(
                                    "  "
                                            + reportFile);

                            /*
                             * A report may contain NOT_COMPARABLE
                             * fields without being considered a
                             * differential failure.
                             */
                            if (report.mismatchCount()
                                    == 0) {

                                stream.println();

                                stream.println(
                                        "[OK] No se detectaron diferencias "
                                                + "arquitectónicas comparables.");

                            } else {

                                stream.println();

                                stream.println(
                                        "[MISMATCH] Se detectaron diferencias "
                                                + "arquitectónicas.");
                            }

                            stream.println(
                                    "============================================================");

                            /*
                             * Refresh the Eclipse workspace so the
                             * generated report becomes visible.
                             */
                            project.refreshLocal(
                                    IResource.DEPTH_INFINITE,
                                    monitor);

                            return Status.OK_STATUS;

                        } catch (Exception exception) {

                            stream.println();

                            stream.println(
                                    "[ERROR] "
                                            + exception.getMessage());

                            return Status.error(
                                    "No fue posible realizar "
                                            + "la comparación diferencial.",
                                    exception);

                        } finally {

                            /*
                             * MessageConsoleStream.close() may throw
                             * IOException, so the close operation must
                             * be handled explicitly.
                             */
                            try {

                                stream.close();

                            } catch (IOException exception) {

                                /*
                                 * A console-close failure must not
                                 * replace the actual comparison result.
                                 *
                                 * The comparison job has already
                                 * completed its main work at this point.
                                 */
                            }
                        }
                    }
                };

        job.setUser(
                true);

        job.schedule();

        return null;
    }

    /**
     * Ensures that the two selected files have the
     * expected backend-specific schemas.
     */
    private static void validateExpectedSchemas(
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs) {

        if (!SiwaArchitecturalSnapshotReader
                .MINIRV_SCHEMA
                .equals(
                        miniRv.schema())) {

            throw new IllegalArgumentException(
                    "El primer archivo debe usar schema "
                            + "`siwa-minirv-result`.");
        }

        if (!SiwaArchitecturalSnapshotReader
                .VCS_SCHEMA
                .equals(
                        vcs.schema())) {

            throw new IllegalArgumentException(
                    "El segundo archivo debe usar schema "
                            + "`siwa-vcs-result`.");
        }
    }

    /**
     * Prints identification information for the
     * two backend results being compared.
     */
    private static void printSnapshotInfo(
            MessageConsoleStream stream,
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs) {

        stream.println(
                "MiniRV:");

        stream.println(
                "  Execution ID: "
                        + text(
                                miniRv.executionId()));

        stream.println(
                "  Stop reason: "
                        + text(
                                miniRv.stopReason()));

        stream.println();

        stream.println(
                "VCS:");

        stream.println(
                "  Execution ID: "
                        + text(
                                vcs.executionId()));

        stream.println(
                "  Stop reason: "
                        + text(
                                vcs.stopReason()));

        stream.println();
    }

    /**
     * Returns a user-visible value while preserving
     * unknown backend information explicitly.
     */
    private static String text(
            String value) {

        return value == null
                || value.isBlank()
                        ? "UNKNOWN"
                        : value;
    }

    /**
     * Opens a JSON file-selection dialog.
     */
    private static Path selectJson(
            Shell shell,
            String title) {

        FileDialog dialog =
                new FileDialog(
                        shell);

        dialog.setText(
                title);

        dialog.setFilterExtensions(
                new String[] {
                        "*.json",
                        "*"
                });

        dialog.setFilterNames(
                new String[] {
                        "JSON (*.json)",
                        "Todos los archivos"
                });

        String selected =
                dialog.open();

        if (selected == null
                || selected.isBlank()) {

            return null;
        }

        return Path
                .of(
                        selected)
                .toAbsolutePath()
                .normalize();
    }

    /**
     * Resolves the currently selected Eclipse resource
     * to its containing project.
     */
    private static IProject resolveProject(
            ExecutionEvent event) {

        IStructuredSelection selection =
                HandlerUtil.getCurrentStructuredSelection(
                        event);

        if (selection == null
                || selection.isEmpty()) {

            return null;
        }

        Object first =
                selection.getFirstElement();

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