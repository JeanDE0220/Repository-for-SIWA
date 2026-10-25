/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import java.nio.file.Files;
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

import org.eclipse.ui.console.MessageConsole;
import org.eclipse.ui.console.MessageConsoleStream;

import org.eclipse.ui.handlers.HandlerUtil;

import cr.ac.tec.siwa.eclipse.execution.differential.SiwaArchitecturalSnapshot;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaArchitecturalSnapshotReader;

import cr.ac.tec.siwa.eclipse.execution.differential.SiwaComparisonContractValidator;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaComparisonContractValidator.ValidationEntry;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaComparisonContractValidator.ValidationResult;

import cr.ac.tec.siwa.eclipse.execution.differential.SiwaDifferentialComparator;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaDifferentialComparator.ComparisonEntry;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaDifferentialComparator.ComparisonStatus;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaDifferentialComparator.DifferentialReport;

import cr.ac.tec.siwa.eclipse.execution.differential.SiwaDifferentialConsole;
import cr.ac.tec.siwa.eclipse.execution.differential.SiwaDifferentialReportWriter;

/**
 * Compares the latest SIWA MiniRV architectural snapshot
 * with a manually selected VCS/RTL result.
 *
 * Modern VCS results are validated against the MiniRV
 * comparison contract before architectural state is compared.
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

        Shell shell =
                HandlerUtil.getActiveShell(
                        event);

        if (project == null) {

            MessageDialog.openError(
                    shell,
                    "SIWA Differential",
                    "Seleccione un proyecto SIWA.");

            return null;
        }

        Path miniRvFile =
                resolveLatestMiniRvSnapshot(
                        project);

        if (miniRvFile == null
                || !Files.isRegularFile(
                        miniRvFile)) {

            MessageDialog.openWarning(
                    shell,
                    "SIWA Differential",
                    "No existe un snapshot arquitectónico "
                            + "de SIWA MiniRV para el proyecto.\n\n"
                            + "Ejecute primero:\n"
                            + "SIWA -> Ejecutar con SIWA MiniRV");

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

                            stream.println(
                                    "Snapshot MiniRV automático:");

                            stream.println(
                                    "  "
                                            + miniRvFile);

                            stream.println();

                            stream.println(
                                    "Resultado VCS:");

                            stream.println(
                                    "  "
                                            + vcsFile);

                            stream.println();

                            SiwaArchitecturalSnapshot miniRv =
                                    SiwaArchitecturalSnapshotReader
                                            .read(
                                                    miniRvFile);

                            SiwaArchitecturalSnapshot vcs =
                                    SiwaArchitecturalSnapshotReader
                                            .read(
                                                    vcsFile);

                            validateExpectedSchemas(
                                    miniRv,
                                    vcs);

                            validateProject(
                                    project,
                                    miniRv,
                                    "MiniRV");

                            validateProject(
                                    project,
                                    vcs,
                                    "VCS");

                            ValidationResult contract =
                                    SiwaComparisonContractValidator
                                            .validate(
                                                    miniRvFile,
                                                    vcsFile);

                            printContractValidation(
                                    stream,
                                    contract);

                            if (!contract.safeToProceed()) {

                                throw new IllegalArgumentException(
                                        "El resultado VCS no cumple "
                                                + "el contrato de comparación. "
                                                + "La comparación arquitectónica "
                                                + "fue bloqueada.");
                            }

                            DifferentialReport report =
                                    SiwaDifferentialComparator
                                            .compare(
                                                    miniRv,
                                                    vcs);

                            printSnapshotInfo(
                                    stream,
                                    miniRv,
                                    vcs);

                            stream.println(
                                    "RESULTADOS");

                            stream.println(
                                    "----------");

                            for (ComparisonEntry entry
                                    : report.entries()) {

                                stream.println(
                                        String.format(
                                                "%-30s %-16s MiniRV=%-12s VCS=%s",
                                                entry.field(),
                                                entry.status(),
                                                entry.miniRvValue(),
                                                entry.vcsValue()));

                                if (entry.note() != null
                                        && !entry.note().isBlank()) {

                                    stream.println(
                                            "  Nota: "
                                                    + entry.note());
                                }
                            }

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

                            printOverallResult(
                                    stream,
                                    report.overallStatus());

                            stream.println(
                                    "============================================================");

                            project.refreshLocal(
                                    IResource.DEPTH_INFINITE,
                                    monitor);

                            return Status.OK_STATUS;

                        } catch (Exception exception) {

                            stream.println();

                            stream.println(
                                    "[ERROR] "
                                            + exception.getMessage());

                            stream.println(
                                    "============================================================");

                            return Status.error(
                                    "No fue posible realizar "
                                            + "la comparación diferencial.",
                                    exception);

                        } finally {

                            try {

                                stream.close();

                            } catch (java.io.IOException exception) {

                                /*
                                 * Closing the Eclipse console must not
                                 * change the comparison result.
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

    private static void printContractValidation(
            MessageConsoleStream stream,
            ValidationResult result) {

        stream.println(
                "VALIDACIÓN DEL CONTRATO");

        stream.println(
                "-----------------------");

        for (ValidationEntry entry
                : result.entries()) {

            stream.println(
                    String.format(
                            "%-42s %-16s Esperado=%-18s Actual=%s",
                            entry.field(),
                            entry.status(),
                            entry.expectedValue(),
                            entry.actualValue()));

            if (entry.note() != null
                    && !entry.note().isBlank()) {

                stream.println(
                        "  Nota: "
                                + entry.note());
            }
        }

        stream.println();

        stream.println(
                "Contrato: "
                        + result.status());

        if (result.legacyMode()) {

            stream.println(
                    "[LEGACY] El resultado no contiene "
                            + "comparisonTarget.");

            stream.println(
                    "[LEGACY] Se continuará utilizando las "
                            + "protecciones diferenciales disponibles "
                            + "en el formato anterior.");
        } else if (result.safeToProceed()) {

            stream.println(
                    "[OK] Artefactos y punto de ejecución "
                            + "corresponden al snapshot MiniRV.");
        } else {

            stream.println(
                    "[BLOCKED] El estado arquitectónico "
                            + "no será comparado.");
        }

        stream.println();
    }

    private static void printOverallResult(
            MessageConsoleStream stream,
            ComparisonStatus status) {

        stream.println();

        if (status
                == ComparisonStatus.MATCH) {

            stream.println(
                    "[OK] No se detectaron diferencias "
                            + "arquitectónicas comparables.");

            return;
        }

        if (status
                == ComparisonStatus.MISMATCH) {

            stream.println(
                    "[MISMATCH] Se detectaron diferencias "
                            + "en la correspondencia o en el "
                            + "estado arquitectónico.");

            return;
        }

        stream.println(
                "[NOT_COMPARABLE] No fue posible establecer "
                        + "correspondencia suficiente para comparar "
                        + "el estado arquitectónico.");
    }

    private static void validateExpectedSchemas(
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs) {

        if (!SiwaArchitecturalSnapshotReader.MINIRV_SCHEMA
                .equals(
                        miniRv.schema())) {

            throw new IllegalArgumentException(
                    "El snapshot automático debe usar schema "
                            + "`siwa-minirv-result`.");
        }

        if (!SiwaArchitecturalSnapshotReader.VCS_SCHEMA
                .equals(
                        vcs.schema())) {

            throw new IllegalArgumentException(
                    "El resultado seleccionado debe usar schema "
                            + "`siwa-vcs-result`.");
        }
    }

    private static void validateProject(
            IProject project,
            SiwaArchitecturalSnapshot snapshot,
            String backendName) {

        if (snapshot.project() == null
                || !project
                        .getName()
                        .equals(
                                snapshot.project())) {

            throw new IllegalArgumentException(
                    "El resultado "
                            + backendName
                            + " no pertenece al proyecto seleccionado. "
                            + "Proyecto Eclipse=`"
                            + project.getName()
                            + "`, resultado=`"
                            + text(
                                    snapshot.project())
                            + "`.");
        }
    }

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

    private static Path resolveLatestMiniRvSnapshot(
            IProject project) {

        if (project == null
                || project.getLocation() == null) {

            return null;
        }

        return project
                .getLocation()
                .toFile()
                .toPath()
                .resolve(".siwa")
                .resolve("minirv")
                .resolve("latest")
                .resolve("siwa-minirv-result.json")
                .toAbsolutePath()
                .normalize();
    }

    private static String text(
            String value) {

        return value == null
                || value.isBlank()
                        ? "UNKNOWN"
                        : value;
    }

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