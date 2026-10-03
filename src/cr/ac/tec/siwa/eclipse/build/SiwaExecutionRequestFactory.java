/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.build;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IProject;

import org.eclipse.core.runtime.CoreException;

import cr.ac.tec.siwa.eclipse.breakpoints
        .SiwaBreakpoint;

import cr.ac.tec.siwa.eclipse.breakpoints
        .SiwaBreakpointManager;

import cr.ac.tec.siwa.eclipse.core
        .SiwaProjectService;

import cr.ac.tec.siwa.eclipse.execution
        .SiwaExecutableArtifacts;

import cr.ac.tec.siwa.eclipse.execution
        .SiwaExecutableArtifactsValidator;

import cr.ac.tec.siwa.eclipse.execution
        .SiwaExecutableArtifactsValidator.ValidationResult;

import cr.ac.tec.siwa.eclipse.execution
        .SiwaExecutionException;

import cr.ac.tec.siwa.eclipse.execution
        .SiwaExecutionRequest;

/**
 * Eclipse-side bridge that converts one current SIWA
 * project into a backend-independent execution
 * request.
 *
 * Stage 20.14-C.
 *
 * This class is deliberately outside the execution
 * package because it depends on Eclipse workspace
 * types and persistent SIWA breakpoint markers.
 *
 * Flow:
 *
 * Eclipse IProject
 *      +
 * SiwaExecutableArtifacts
 *      +
 * logical SIWA breakpoints
 *
 *              ↓
 *
 * SiwaExecutionRequest
 *
 *              ↓
 *
 * SiwaExecutionBackend
 *
 * IMPORTANT:
 *
 * Only enabled breakpoints resolved against the
 * SAME authoritative ELF are included.
 *
 * This prevents stale PC addresses from an older ELF
 * from reaching an execution backend.
 */
public final class SiwaExecutionRequestFactory {

    private SiwaExecutionRequestFactory() {
        // Utility class.
    }

    /**
     * Creates a backend-independent execution request
     * from the current Eclipse project state.
     */
    public static PreparationResult prepare(
            IProject project,
            SiwaExecutableArtifacts artifacts,
            boolean traceRequested)
            throws CoreException,
            SiwaExecutionException {

        validateProject(
                project);

        ValidationResult artifactValidation =
                SiwaExecutableArtifactsValidator
                        .validateCommonBundle(
                                artifacts);

        if (!artifactValidation.success()) {

            throw new SiwaExecutionException(
                    artifactValidation.message());
        }

        if (project.getLocation() == null) {

            throw new SiwaExecutionException(
                    "Unable to resolve the filesystem "
                            + "location of SIWA project '"
                            + project.getName()
                            + "'.");
        }

        Path currentElf =
                artifacts
                        .getAuthoritativeArtifact()
                        .toAbsolutePath()
                        .normalize();

        List<SiwaBreakpoint> breakpoints =
                SiwaBreakpointManager
                        .getBreakpoints(
                                project);

        int totalBreakpoints =
                breakpoints.size();

        int enabledBreakpoints =
                0;

        int includedBreakpoints =
                0;

        int unresolvedEnabledBreakpoints =
                0;

        int staleEnabledBreakpoints =
                0;

        Set<Long> addresses =
                new LinkedHashSet<>();

        for (SiwaBreakpoint breakpoint
                : breakpoints) {

            if (!breakpoint.isEnabled()) {

                continue;
            }

            enabledBreakpoints++;

            if (!breakpoint.isResolved()
                    || breakpoint
                            .getPcAddresses()
                            .isEmpty()) {

                unresolvedEnabledBreakpoints++;

                continue;
            }

            /*
             * Stage 20.13-D stores the ELF against
             * which the source line was resolved.
             *
             * The address can only be passed to the
             * backend when that ELF is exactly the
             * authoritative ELF of this request.
             */
            if (!belongsToCurrentElf(
                    breakpoint,
                    currentElf)) {

                staleEnabledBreakpoints++;

                continue;
            }

            addresses.addAll(
                    breakpoint
                            .getPcAddresses());

            includedBreakpoints++;
        }

        SiwaExecutionRequest request =
                SiwaExecutionRequest
                        .builder(
                                project.getName(),
                                project
                                        .getLocation()
                                        .toFile()
                                        .toPath(),
                                artifacts)
                        .breakpointAddresses(
                                List.copyOf(
                                        addresses))
                        .traceRequested(
                                traceRequested)
                        .build();

        String message =
                "SIWA execution request prepared successfully. "
                        + includedBreakpoints
                        + " enabled/resolved breakpoint(s) "
                        + "contributed "
                        + addresses.size()
                        + " unique PC address(es).";

        if (unresolvedEnabledBreakpoints > 0) {

            message +=
                    " "
                            + unresolvedEnabledBreakpoints
                            + " enabled breakpoint(s) remain "
                            + "UNRESOLVED.";
        }

        if (staleEnabledBreakpoints > 0) {

            message +=
                    " "
                            + staleEnabledBreakpoints
                            + " enabled breakpoint(s) were ignored "
                            + "because their DWARF resolution "
                            + "belongs to another ELF.";
        }

        return new PreparationResult(
                true,
                request,
                artifactValidation,
                totalBreakpoints,
                enabledBreakpoints,
                includedBreakpoints,
                unresolvedEnabledBreakpoints,
                staleEnabledBreakpoints,
                addresses.size(),
                message);
    }

    // =========================================================
    // PROJECT
    // =========================================================

    private static void validateProject(
            IProject project)
            throws CoreException,
            SiwaExecutionException {

        if (project == null
                || !project.isAccessible()) {

            throw new SiwaExecutionException(
                    "SIWA execution requires an "
                            + "accessible Eclipse project.");
        }

        if (!SiwaProjectService
                .isSiwaProject(
                        project)) {

            throw new SiwaExecutionException(
                    "Project '"
                            + project.getName()
                            + "' is not currently configured "
                            + "as a SIWA project.");
        }
    }

    // =========================================================
    // ELF CONSISTENCY
    // =========================================================

    private static boolean belongsToCurrentElf(
            SiwaBreakpoint breakpoint,
            Path currentElf) {

        String breakpointElf =
                breakpoint.getElfPath();

        if (breakpointElf == null
                || breakpointElf.isBlank()) {

            return false;
        }

        try {

            Path resolvedElf =
                    Path.of(
                            breakpointElf)
                            .toAbsolutePath()
                            .normalize();

            return resolvedElf.equals(
                    currentElf);

        } catch (InvalidPathException exception) {

            return false;
        }
    }

    // =========================================================
    // RESULT
    // =========================================================

    /**
     * Result of converting Eclipse project state into
     * a neutral SIWA execution request.
     */
    public record PreparationResult(
            boolean success,
            SiwaExecutionRequest request,
            ValidationResult artifactValidation,
            int totalBreakpoints,
            int enabledBreakpoints,
            int includedBreakpoints,
            int unresolvedEnabledBreakpoints,
            int staleEnabledBreakpoints,
            int uniquePcAddresses,
            String message) {

        public PreparationResult {

            message =
                    message == null
                            ? ""
                            : message;
        }
    }
}