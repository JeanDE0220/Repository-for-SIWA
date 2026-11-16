/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Resuelve los breakpoints lógicos o puntos de prueba persistentes
 * de SIWA utilizando el mapeo DWARF correspondiente al ELF final actual.
 *
 * <p>El flujo de resolución transforma una combinación de archivo fuente
 * y línea en una o varias direcciones PC a partir del mapeo DWARF
 * del proyecto.
 *
 * <p>Esta clase no implementa mecanismos físicos o de bajo nivel como
 * detención de hardware, JTAG, DMI o RISC-V Debug Module. Tampoco
 * implementa las operaciones Continue o Step. Su responsabilidad se
 * limita a resolver y persistir la relación entre código fuente y
 * direcciones ejecutables.
 */
public final class SiwaBreakpointDwarfResolver {

    /**
     * Impide crear instancias de la clase.
     */
    private SiwaBreakpointDwarfResolver() {
        // Clase de utilidad.
    }

    /**
     * Resuelve todos los breakpoints lógicos pertenecientes al proyecto.
     *
     * @param project proyecto SIWA que contiene los marcadores
     * @param dwarfMapping mapeo DWARF obtenido del ELF actual
     * @param elfFile ruta del ELF utilizado en la resolución
     * @return resultado agregado de la resolución del proyecto
     * @throws CoreException si no puede accederse a los marcadores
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
         * El indicador success confirma que el resolvedor pudo ejecutarse.
         *
         * Una línea fuente sin resolución constituye un resultado válido
         * y no significa que la construcción del ELF sea inválida.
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
     * Invalida direcciones PC asociadas con un ELF anterior.
     *
     * @param project proyecto cuyos resultados deben invalidarse
     * @param message mensaje que describe la causa de invalidación
     * @throws CoreException si no pueden actualizarse los marcadores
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
    // MARCADOR INDIVIDUAL
    // =========================================================

    /**
     * Resuelve un marcador individual contra el mapeo DWARF.
     *
     * @param marker marcador persistente
     * @param dwarfMapping mapeo DWARF del proyecto
     * @param elfFile ELF actual
     * @return resultado de resolución del marcador
     * @throws CoreException si no puede persistirse el resultado
     */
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
         * El mapeo DWARF actual del proyecto resuelve archivos C.
         *
         * Los puntos lógicos ubicados en Assembly siguen siendo válidos
         * como puntos de prueba, pero permanecen sin resolución mientras
         * el flujo de construcción no genere también ese mapeo.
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
         * decodedline puede contener únicamente el nombre base del archivo.
         * Por esta razón, si la primera búsqueda no produce resultados,
         * se intenta nuevamente utilizando file.getName().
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

    /**
     * Persiste un resultado sin resolución para un marcador.
     *
     * @param marker marcador que debe actualizarse
     * @param elfFile ELF utilizado durante el intento
     * @param message mensaje descriptivo
     * @throws CoreException si Eclipse no puede actualizar el marcador
     */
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
    // RESULTADOS
    // =========================================================

    /**
     * Resultado de resolver un breakpoint lógico individual.
     *
     * @param sourceFile archivo fuente
     * @param lineNumber línea fuente
     * @param status estado de resolución
     * @param addresses direcciones PC obtenidas
     * @param message mensaje descriptivo
     */
    public record BreakpointResolution(
            String sourceFile,
            int lineNumber,
            ResolutionStatus status,
            List<Long> addresses,
            String message) {

        /**
         * Indica si la resolución fue satisfactoria.
         *
         * @return {@code true} si el estado es RESOLVED
         */
        public boolean resolved() {

            return status
                    == ResolutionStatus.RESOLVED;
        }

        /**
         * Genera una representación legible de las direcciones PC.
         *
         * @return direcciones separadas por coma o {@code "-"}
         */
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

    /**
     * Resultado agregado del proceso de resolución de un proyecto.
     *
     * @param executed indica si el resolvedor pudo ejecutarse
     * @param success indica si la operación general fue satisfactoria
     * @param totalBreakpoints cantidad total de puntos procesados
     * @param resolvedBreakpoints cantidad de puntos resueltos
     * @param unresolvedBreakpoints cantidad de puntos sin resolver
     * @param resolutions resultados individuales
     * @param message mensaje descriptivo
     */
    public record ProjectResolutionResult(
            boolean executed,
            boolean success,
            int totalBreakpoints,
            int resolvedBreakpoints,
            int unresolvedBreakpoints,
            List<BreakpointResolution> resolutions,
            String message) {

        /**
         * Indica si todos los puntos definidos fueron resueltos.
         *
         * <p>El valor es informativo y no determina la compatibilidad
         * del ELF.
         *
         * @return {@code true} si la resolución se ejecutó y no
         *         quedaron breakpoints sin resolver
         */
        public boolean complete() {

            return executed
                    && unresolvedBreakpoints == 0;
        }
    }
}