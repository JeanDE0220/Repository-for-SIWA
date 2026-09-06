//* Created by: Jean Paul Dobrosky Espinoza */
package cr.ac.tec.siwa.eclipse.build;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.resources.IResourceDeltaVisitor;
import org.eclipse.core.resources.IResourceVisitor;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;

import cr.ac.tec.siwa.eclipse.markers.SiwaMarkerManager;
import cr.ac.tec.siwa.eclipse.validation.SiwaDiagnostic;
import cr.ac.tec.siwa.eclipse.validation.SiwaValidator;

/**
 * Incremental builder responsible for running SIWA validation
 * on supported source files.
 */
public class SiwaBuilder extends IncrementalProjectBuilder {

    public static final String BUILDER_ID =
            "cr.ac.tec.siwa.eclipse.siwaBuilder";

    @Override
    protected IProject[] build(
            int kind,
            Map<String, String> args,
            IProgressMonitor monitor)
            throws CoreException {

        if (kind == FULL_BUILD) {

            fullBuild(monitor);

        } else {

            IResourceDelta delta =
                    getDelta(getProject());

            if (delta == null) {

                fullBuild(monitor);

            } else {

                incrementalBuild(
                        delta,
                        monitor);
            }
        }

        return null;
    }

    /**
     * Validates every supported source file
     * in the project.
     */
    private void fullBuild(
            IProgressMonitor monitor)
            throws CoreException {

        getProject().accept(
                new IResourceVisitor() {

                    @Override
                    public boolean visit(
                            IResource resource)
                            throws CoreException {

                        if (monitor != null
                                && monitor.isCanceled()) {

                            return false;
                        }

                        if (resource
                                instanceof IFile file) {

                            validateFile(
                                    file);
                        }

                        return true;
                    }
                });
    }

    /**
     * Validates only files affected by
     * the current resource delta.
     */
    private void incrementalBuild(
            IResourceDelta delta,
            IProgressMonitor monitor)
            throws CoreException {

        delta.accept(
                new IResourceDeltaVisitor() {

                    @Override
                    public boolean visit(
                            IResourceDelta resourceDelta)
                            throws CoreException {

                        if (monitor != null
                                && monitor.isCanceled()) {

                            return false;
                        }

                        IResource resource =
                                resourceDelta
                                        .getResource();

                        if (resource
                                instanceof IFile file) {

                            switch (
                                    resourceDelta
                                            .getKind()) {

                                case IResourceDelta.ADDED:
                                case IResourceDelta.CHANGED:

                                    validateFile(
                                            file);

                                    break;

                                case IResourceDelta.REMOVED:

                                    break;

                                default:

                                    break;
                            }
                        }

                        return true;
                    }
                });
    }

    /**
     * Executes SIWA validation for one
     * supported source file.
     */
    private void validateFile(
            IFile file)
            throws CoreException {

        if (!isSupportedSourceFile(
                file)) {

            return;
        }

        /*
         * Remove previous SIWA markers before
         * generating the new validation results.
         */
        SiwaMarkerManager.clearMarkers(
                file);

        String sourceCode;

        try {

            sourceCode =
                    readFile(
                            file);

        } catch (IOException exception) {

            throw new CoreException(
                    org.eclipse.core.runtime.Status.error(
                            "Unable to read file: "
                                    + file.getFullPath(),
                            exception));
        }

        /*
         * Stage 14:
         *
         * The current Eclipse project is passed
         * to SiwaValidator.
         *
         * This allows compatibility validation
         * to consider:
         *
         * Project/.siwa/functions.json
         * Project/.siwa/libraries.json
         */
        List<SiwaDiagnostic> diagnostics =
                SiwaValidator.validate(
                        sourceCode,
                        file.getFileExtension(),
                        file.getProject());

        for (SiwaDiagnostic diagnostic
                : diagnostics) {

            SiwaMarkerManager.createMarker(
                    file,
                    diagnostic);
        }
    }

    /**
     * Returns true for files that will be
     * analyzed by SIWA.
     */
    private boolean isSupportedSourceFile(
            IFile file) {

        String extension =
                file.getFileExtension();

        if (extension == null) {

            return false;
        }

        return extension.equalsIgnoreCase(
                "c")
                || extension.equalsIgnoreCase(
                        "h")
                || extension.equalsIgnoreCase(
                        "s");
    }

    /**
     * Reads the complete contents of an
     * Eclipse workspace file.
     */
    private String readFile(
            IFile file)
            throws CoreException,
            IOException {

        try (
            InputStream input =
                    file.getContents();

            BufferedReader reader =
                    new BufferedReader(
                            new InputStreamReader(
                                    input,
                                    StandardCharsets.UTF_8))
        ) {

            return reader.lines()
                    .collect(
                            Collectors.joining(
                                    System.lineSeparator()));
        }
    }

    /**
     * Removes all SIWA problem markers when
     * the project is cleaned.
     */
    @Override
    protected void clean(
            IProgressMonitor monitor)
            throws CoreException {

        getProject().deleteMarkers(
                SiwaMarkerManager.MARKER_ID,
                true,
                IResource.DEPTH_INFINITE);
    }
}