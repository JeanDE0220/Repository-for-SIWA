/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.breakpoints;

import java.nio.file.Path;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;

import org.eclipse.core.runtime.CoreException;

import cr.ac.tec.siwa.eclipse.breakpoints
        .SiwaBreakpoint.ResolutionStatus;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaDwarfProjectMapper.ProjectMappingResult;

/**
 * Resolves persistent SIWA logical breakpoint /
 * test-point markers against the DWARF mapping
 * of the current final ELF.
 *
 * Stage 20.13-D.
 *
 * This class performs:
 *
 * source file + line
 *      ->
 * DWARF project mapping
 *      ->
 * one or more PC addresses
 *
 * It does NOT implement:
 *
 * - hardware halt
 * - JTAG
 * - DMI
 * - RISC-V Debug Module
 * - Continue
 * - Step
 */
public final class SiwaBreakpointDwarfResolver {

    private SiwaBreakpointDwarfResolver() {
        // Utility class.
    }

    /**
     * Resolves every logical breakpoint belonging
     * to the selected project.
     */
    public static ProjectResolutionResult resolve(
            IProject project,
            ProjectMappingResult dwarfMapping,
            Path elfFile)
            throws CoreException {

        if (project == null
                || !project.isAccessible()) {

            return new ProjectResolutionResult(
                    false,
                    false,
                    0,
                    0,
                    0,
                    List.of(),
                    "An accessible SIWA project is required.");
        }

        if (dwarfMapping == null
                || !dwarfMapping.success()) {

            return new ProjectResolutionResult(
                    false,
                    false,
                    0,
                    0,
                    0,
                    List.of(),
                    "A successful DWARF project mapping "
                            + "is required.");
        }

        if (elfFile == null) {

            return new ProjectResolutionResult(
                    false,
                    false,
                    0,
                    0,
                    0,
                    List.of(),
                    "The current SIWA ELF path "
                            + "is unavailable.");
        }

        IMarker[] markers =
                SiwaBreakpointManager
                        .getBreakpointMarkers(
                                project);

        List<BreakpointResolution> resolutions =
                new ArrayList<>();

        int resolved =
                0;

        int unresolved =
                0;

        for (IMarker marker : markers) {

            if (!marker.exists()) {

                continue;
            }

            BreakpointResolution result =
                    resolveMarker(
                            marker,
                            dwarfMapping,
                            elfFile);

            resolutions.add(
                    result);

            if (result.resolved()) {

                resolved++;

            } else {

                unresolved++;
            }
        }

        String message;

        if (resolutions.isEmpty()) {

            message =
                    "No SIWA logical breakpoint / test "
                            + "point is currently defined.";

        } else {

            message =
                    resolved
                            + " logical breakpoint(s) resolved; "
                            + unresolved
                            + " unresolved.";
        }

        /*
         * success means that the resolver itself ran.
         *
         * Unresolved source lines are a legitimate
         * breakpoint result and do not mean that the
         * ELF build is invalid.
         */
        return new ProjectResolutionResult(
                true,
                true,
                resolutions.size(),
                resolved,
                unresolved,
                List.copyOf(
                        resolutions),
                message);
    }

    /**
     * Removes PC addresses belonging to a previous ELF.
     */
    public static void invalidate(
            IProject project,
            String message)
            throws CoreException {

        SiwaBreakpointManager
                .clearResolutions(
                        project,
                        message);
    }

    // =========================================================
    // SINGLE MARKER
    // =========================================================

    private static BreakpointResolution resolveMarker(
            IMarker marker,
            ProjectMappingResult dwarfMapping,
            Path elfFile)
            throws CoreException {

        IResource resource =
                marker.getResource();

        if (!(resource
                instanceof IFile file)) {

            String message =
                    "The logical breakpoint marker is not "
                            + "associated with a source file.";

            persistUnresolved(
                    marker,
                    elfFile,
                    message);

            return new BreakpointResolution(
                    "",
                    -1,
                    ResolutionStatus.UNRESOLVED,
                    List.of(),
                    message);
        }

        int lineNumber =
                marker.getAttribute(
                        IMarker.LINE_NUMBER,
                        -1);

        String projectRelativePath =
                file
                        .getProjectRelativePath()
                        .toPortableString();

        if (lineNumber <= 0) {

            String message =
                    "The logical breakpoint does not "
                            + "contain a valid source line.";

            persistUnresolved(
                    marker,
                    elfFile,
                    message);

            return new BreakpointResolution(
                    projectRelativePath,
                    lineNumber,
                    ResolutionStatus.UNRESOLVED,
                    List.of(),
                    message);
        }

        /*
         * 20.13-C currently maps project C files.
         *
         * Assembly logical points remain valid as
         * source test points, but they will be
         * UNRESOLVED until the build pipeline also
         * emits project Assembly DWARF mappings.
         */
        String extension =
                file.getFileExtension();

        if (extension == null
                || !extension.equalsIgnoreCase(
                        "c")) {

            String message =
                    projectRelativePath
                            + ":"
                            + lineNumber
                            + " remains a logical source point. "
                            + "Current project DWARF mapping resolves "
                            + "C sources only.";

            persistUnresolved(
                    marker,
                    elfFile,
                    message);

            return new BreakpointResolution(
                    projectRelativePath,
                    lineNumber,
                    ResolutionStatus.UNRESOLVED,
                    List.of(),
                    message);
        }

        List<Long> addresses =
                dwarfMapping.addressesFor(
                        projectRelativePath,
                        lineNumber);

        /*
         * decodedline may contain only the basename.
         */
        if (addresses.isEmpty()) {

            addresses =
                    dwarfMapping.addressesFor(
                            file.getName(),
                            lineNumber);
        }

        List<Long> finalAddresses =
                List.copyOf(
                        addresses);

        if (finalAddresses.isEmpty()) {

            String message =
                    "No executable PC address is associated "
                            + "with "
                            + projectRelativePath
                            + ":"
                            + lineNumber
                            + " in the current ELF.";

            persistUnresolved(
                    marker,
                    elfFile,
                    message);

            return new BreakpointResolution(
                    projectRelativePath,
                    lineNumber,
                    ResolutionStatus.UNRESOLVED,
                    List.of(),
                    message);
        }

        String message =
                projectRelativePath
                        + ":"
                        + lineNumber
                        + " resolved to "
                        + finalAddresses.size()
                        + " PC address(es).";

        SiwaBreakpointManager
                .setResolution(
                        marker,
                        ResolutionStatus.RESOLVED,
                        finalAddresses,
                        elfFile
                                .toAbsolutePath()
                                .normalize()
                                .toString(),
                        message);

        return new BreakpointResolution(
                projectRelativePath,
                lineNumber,
                ResolutionStatus.RESOLVED,
                finalAddresses,
                message);
    }

    private static void persistUnresolved(
            IMarker marker,
            Path elfFile,
            String message)
            throws CoreException {

        SiwaBreakpointManager
                .setResolution(
                        marker,
                        ResolutionStatus.UNRESOLVED,
                        List.of(),
                        elfFile == null
                                ? ""
                                : elfFile
                                        .toAbsolutePath()
                                        .normalize()
                                        .toString(),
                        message);
    }

    // =========================================================
    // RESULTS
    // =========================================================

    public record BreakpointResolution(
            String sourceFile,
            int lineNumber,
            ResolutionStatus status,
            List<Long> addresses,
            String message) {

        public boolean resolved() {

            return status
                    == ResolutionStatus.RESOLVED;
        }

        public String formattedAddresses() {

            if (addresses.isEmpty()) {

                return "-";
            }

            StringBuilder builder =
                    new StringBuilder();

            for (long address : addresses) {

                if (builder.length() > 0) {

                    builder.append(
                            ", ");
                }

                builder.append(
                        String.format(
                                "0x%08X",
                                address));
            }

            return builder.toString();
        }
    }

    public record ProjectResolutionResult(
            boolean executed,
            boolean success,
            int totalBreakpoints,
            int resolvedBreakpoints,
            int unresolvedBreakpoints,
            List<BreakpointResolution> resolutions,
            String message) {

        /**
         * True only when every defined point was
         * resolved.
         *
         * This is informative and must NOT determine
         * ELF compatibility.
         */
        public boolean complete() {

            return executed
                    && unresolvedBreakpoints == 0;
        }
    }
}