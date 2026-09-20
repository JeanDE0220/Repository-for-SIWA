/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.toolchain;

import java.nio.file.Path;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;

import org.eclipse.core.runtime.CoreException;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaDwarfLineMapper.MappingResult;

/**
 * Resolves DWARF source-line mappings specifically
 * for C source files that belong to one SIWA
 * Eclipse project.
 *
 * Stage 20.13-C.
 *
 * The low-level DWARF information is obtained from:
 *
 * SiwaDwarfLineMapper
 *
 * This class adds project context:
 *
 * ELF DWARF
 *      ->
 * decoded source lines
 *      ->
 * project C files only
 *      ->
 * source line -> PC address list
 *
 * This prevents source files contained inside
 * toolchain runtime libraries such as libgcc from
 * being presented as if they belonged to the user
 * project.
 *
 * IMPORTANT:
 *
 * One source line can map to multiple PC addresses.
 * No address is discarded.
 */
public final class SiwaDwarfProjectMapper {

    private SiwaDwarfProjectMapper() {
        // Utility class.
    }

    // =========================================================
    // PUBLIC API
    // =========================================================

    /**
     * Builds the DWARF mapping for C sources contained
     * in one Eclipse project.
     *
     * @param project SIWA project
     * @param compiler configured GCC executable
     * @param elfFile final SIWA ELF
     * @return project mapping result
     */
    public static ProjectMappingResult map(
            IProject project,
            Path compiler,
            Path elfFile)
            throws CoreException,
            InterruptedException {

        if (project == null
                || !project.isAccessible()) {

            return new ProjectMappingResult(
                    false,
                    false,
                    null,
                    List.of(),
                    0,
                    0,
                    "An accessible Eclipse project is required.");
        }

        MappingResult dwarfResult =
                SiwaDwarfLineMapper
                        .map(
                                compiler,
                                elfFile);

        if (!dwarfResult.executed()
                || !dwarfResult.success()) {

            return new ProjectMappingResult(
                    dwarfResult.executed(),
                    false,
                    dwarfResult,
                    List.of(),
                    0,
                    0,
                    dwarfResult.message());
        }

        List<IFile> cFiles =
                collectProjectCFiles(
                        project);

        List<ProjectSourceMapping> sourceMappings =
                new ArrayList<>();

        int totalMappedLines =
                0;

        int totalAddresses =
                0;

        for (IFile file : cFiles) {

            String projectRelativePath =
                    file
                            .getProjectRelativePath()
                            .toPortableString();

            String fileName =
                    file.getName();

            /*
             * SiwaDwarfLineMapper first attempts an
             * exact name and then performs a basename
             * fallback.
             *
             * GNU readelf decodedline commonly prints:
             *
             * main.c
             *
             * rather than the entire project path.
             */
            Map<Integer, List<Long>> mappings =
                    dwarfResult
                            .mappingsFor(
                                    projectRelativePath);

            if (mappings.isEmpty()
                    && !projectRelativePath.equals(
                            fileName)) {

                mappings =
                        dwarfResult
                                .mappingsFor(
                                        fileName);
            }

            Map<Integer, List<Long>> immutableMappings =
                    createImmutableMapping(
                            mappings);

            int addressCount =
                    immutableMappings
                            .values()
                            .stream()
                            .mapToInt(
                                    List::size)
                            .sum();

            ProjectSourceMapping sourceMapping =
                    new ProjectSourceMapping(
                            projectRelativePath,
                            fileName,
                            immutableMappings,
                            immutableMappings.size(),
                            addressCount);

            sourceMappings.add(
                    sourceMapping);

            totalMappedLines +=
                    sourceMapping.mappedLineCount();

            totalAddresses +=
                    sourceMapping.addressCount();
        }

        boolean success =
                totalMappedLines > 0
                        && totalAddresses > 0;

        String message;

        if (success) {

            message =
                    "DWARF project mapping completed "
                            + "successfully. "
                            + totalMappedLines
                            + " project source line(s) map to "
                            + totalAddresses
                            + " PC address occurrence(s).";

        } else {

            message =
                    "DWARF data exists in the ELF, but "
                            + "no executable C source lines from "
                            + "the Eclipse project could be mapped.";
        }

        return new ProjectMappingResult(
                true,
                success,
                dwarfResult,
                Collections.unmodifiableList(
                        new ArrayList<>(
                                sourceMappings)),
                totalMappedLines,
                totalAddresses,
                message);
    }

    // =========================================================
    // PROJECT SOURCES
    // =========================================================

    /**
     * Collects non-derived C source files belonging
     * to the Eclipse project.
     */
    private static List<IFile> collectProjectCFiles(
            IProject project)
            throws CoreException {

        List<IFile> files =
                new ArrayList<>();

        project.accept(
                resource -> {

                    if (resource.isDerived()) {

                        return false;
                    }

                    if (resource instanceof IFile file
                            && isCSource(
                                    file)) {

                        files.add(
                                file);
                    }

                    return true;
                });

        return files;
    }

    private static boolean isCSource(
            IFile file) {

        if (file == null) {

            return false;
        }

        String extension =
                file.getFileExtension();

        return extension != null
                && extension.equalsIgnoreCase(
                        "c");
    }

    // =========================================================
    // IMMUTABILITY
    // =========================================================

    private static Map<Integer, List<Long>>
            createImmutableMapping(
                    Map<Integer, List<Long>> source) {

        if (source == null
                || source.isEmpty()) {

            return Map.of();
        }

        Map<Integer, List<Long>> copy =
                new LinkedHashMap<>();

        for (Map.Entry<
                Integer,
                List<Long>> entry
                : source.entrySet()) {

            List<Long> addresses =
                    entry.getValue() == null
                            ? List.of()
                            : Collections.unmodifiableList(
                                    new ArrayList<>(
                                            entry.getValue()));

            copy.put(
                    entry.getKey(),
                    addresses);
        }

        return Collections.unmodifiableMap(
                copy);
    }

    // =========================================================
    // RESULTS
    // =========================================================

    /**
     * DWARF mappings belonging to one C source file.
     */
    public record ProjectSourceMapping(
            String projectRelativePath,
            String fileName,
            Map<Integer, List<Long>> lineMappings,
            int mappedLineCount,
            int addressCount) {

        /**
         * Returns every PC associated with one
         * source line.
         */
        public List<Long> addressesForLine(
                int lineNumber) {

            if (lineNumber <= 0) {

                return List.of();
            }

            List<Long> addresses =
                    lineMappings.get(
                            lineNumber);

            return addresses == null
                    ? List.of()
                    : addresses;
        }

        /**
         * True when at least one executable line from
         * this source was found in DWARF.
         */
        public boolean hasMappings() {

            return mappedLineCount > 0
                    && addressCount > 0;
        }
    }

    /**
     * Complete project-level DWARF result.
     */
    public record ProjectMappingResult(
            boolean executed,
            boolean success,
            MappingResult dwarfResult,
            List<ProjectSourceMapping> sourceMappings,
            int totalMappedLines,
            int totalAddresses,
            String message) {

        public int projectSourceCount() {

            return sourceMappings.size();
        }

        public long mappedProjectSourceCount() {

            return sourceMappings
                    .stream()
                    .filter(
                            ProjectSourceMapping::hasMappings)
                    .count();
        }

        /**
         * Finds one project source by either its
         * project-relative path or filename.
         */
        public ProjectSourceMapping findSource(
                String pathOrName) {

            if (pathOrName == null
                    || pathOrName.isBlank()) {

                return null;
            }

            String normalized =
                    pathOrName
                            .trim()
                            .replace(
                                    '\\',
                                    '/');

            for (ProjectSourceMapping mapping
                    : sourceMappings) {

                if (mapping
                        .projectRelativePath()
                        .equals(
                                normalized)
                        || mapping
                                .fileName()
                                .equals(
                                        normalized)) {

                    return mapping;
                }
            }

            return null;
        }

        /**
         * Convenience API required by the next
         * breakpoint integration stage.
         *
         * Example:
         *
         * addressesFor("main.c", 6)
         *
         * ->
         *
         * 0x00000040
         * 0x00000050
         */
        public List<Long> addressesFor(
                String sourceFile,
                int lineNumber) {

            ProjectSourceMapping source =
                    findSource(
                            sourceFile);

            if (source == null) {

                return List.of();
            }

            return source
                    .addressesForLine(
                            lineNumber);
        }
    }
}
