/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Resuelve mapeos DWARF de líneas fuente específicamente para los archivos C
 * que pertenecen al proyecto SIWA de Eclipse.
 *
 * La información DWARF de bajo nivel se obtiene de SiwaDwarfLineMapper.
 * Esta clase añade el contexto del proyecto:
 *
 * ELF DWARF
 * ->
 * líneas fuente decodificadas
 * ->
 * solo archivos C del proyecto
 * ->
 * línea fuente -> lista de direcciones de PC
 *
 * Esto evita presentar fuentes internas de bibliotecas del runtime, como
 * libgcc, como si pertenecieran al proyecto del usuario.
 *
 * Una línea fuente puede mapear a varias direcciones de PC y ninguna se
 * descarta.
 */
public final class SiwaDwarfProjectMapper {

    private SiwaDwarfProjectMapper() {
        // Clase utilitaria; no debe instanciarse.
    }

    // =========================================================
    // API PÚBLICA
    // =========================================================

    /**
     * Construye el mapeo DWARF para los archivos C contenidos en un proyecto
     * de Eclipse.
     *
     * @param project proyecto SIWA
     * @param compiler ejecutable GCC configurado
     * @param elfFile ELF final de SIWA
     * @return resultado del mapeo del proyecto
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
             * SiwaDwarfLineMapper intenta primero una coincidencia exacta y, si no
             * la encuentra, utiliza el nombre base del archivo.
             *
             * GNU readelf decodedline suele mostrar "main.c" en lugar de la ruta
             * completa dentro del proyecto.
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
    // FUENTES DEL PROYECTO
    // =========================================================

    /**
     * Recolecta los archivos fuente C no derivados que pertenecen al proyecto de Eclipse.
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
    // INMUTABILIDAD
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
    // RESULTADOS
    // =========================================================

    /**
     * Mapeos DWARF correspondientes a un archivo fuente C.
     */
    public record ProjectSourceMapping(
            String projectRelativePath,
            String fileName,
            Map<Integer, List<Long>> lineMappings,
            int mappedLineCount,
            int addressCount) {

        /**
         * Devuelve todas las direcciones de PC asociadas con una línea fuente.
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
         * Indica si DWARF contiene al menos una línea ejecutable de este archivo fuente.
         */
        public boolean hasMappings() {

            return mappedLineCount > 0
                    && addressCount > 0;
        }
    }

    /**
     * Resultado DWARF completo a nivel de proyecto.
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
         * Busca un archivo fuente del proyecto por su ruta relativa o por su nombre.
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
         * API auxiliar para consultar direcciones asociadas con una línea fuente.
         *
         * Ejemplo:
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