/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Puente entre el estado actual de un proyecto SIWA en Eclipse
 * y una solicitud de ejecución independiente del backend.
 *
 * <p>La clase permanece en el paquete de construcción porque depende
 * directamente de tipos del workspace de Eclipse y de los marcadores
 * persistentes utilizados para representar breakpoints lógicos.
 *
 * <p>El flujo general combina:
 * <ul>
 *   <li>El {@link IProject} activo.</li>
 *   <li>Los artefactos ejecutables generados para SIWA.</li>
 *   <li>Los breakpoints lógicos persistentes del proyecto.</li>
 * </ul>
 *
 * <p>Con esa información construye un {@link SiwaExecutionRequest}
 * neutral que posteriormente puede entregarse a cualquier backend
 * compatible con el contrato de ejecución SIWA.
 *
 * <p>Solo se incluyen breakpoints habilitados y resueltos contra el
 * mismo ELF autoritativo utilizado por la solicitud. Esto impide que
 * direcciones PC pertenecientes a una construcción anterior lleguen
 * accidentalmente a un backend de ejecución.
 */
public final class SiwaExecutionRequestFactory {

    /**
     * Impide crear instancias de la fábrica.
     */
    private SiwaExecutionRequestFactory() {
        // Clase de utilidad.
    }

    /**
     * Prepara una solicitud de ejecución independiente del backend
     * a partir del estado actual del proyecto Eclipse.
     *
     * <p>Antes de construir la solicitud se valida el proyecto y el
     * conjunto común de artefactos ejecutables. Posteriormente se
     * recopilan los breakpoints persistentes y se filtran aquellos
     * que no estén habilitados, no posean resolución DWARF válida o
     * hayan sido resueltos contra un ELF diferente.
     *
     * <p>Las direcciones PC válidas se almacenan en un
     * {@link LinkedHashSet} para conservar el orden de inserción y
     * evitar duplicados antes de incorporarlas a la solicitud.
     *
     * @param project proyecto SIWA que se desea ejecutar
     * @param artifacts artefactos ejecutables asociados con el proyecto
     * @param traceRequested indica si la solicitud requiere traza
     * @return resultado de preparación con la solicitud construida y
     *         las estadísticas de breakpoints procesados
     * @throws CoreException si falla la consulta del estado del proyecto
     * @throws SiwaExecutionException si el proyecto o los artefactos no
     *         cumplen las condiciones necesarias para ejecutar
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
             * Cada resolución DWARF conserva el ELF contra el cual
             * fue resuelta la línea fuente.
             *
             * La dirección solo puede enviarse al backend cuando ese
             * ELF coincide exactamente con el ELF autoritativo de la
             * solicitud actual.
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
    // VALIDACIÓN DEL PROYECTO
    // =========================================================

    /**
     * Verifica que el proyecto sea accesible y esté configurado
     * actualmente como un proyecto SIWA.
     *
     * @param project proyecto que se desea validar
     * @throws CoreException si falla la consulta de configuración
     * @throws SiwaExecutionException si el proyecto no es válido
     *         para una solicitud de ejecución SIWA
     */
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
    // CONSISTENCIA DEL ELF
    // =========================================================

    /**
     * Comprueba que la resolución DWARF de un breakpoint pertenezca
     * al mismo ELF autoritativo utilizado por la solicitud actual.
     *
     * <p>Ambas rutas se comparan en forma absoluta y normalizada.
     * Una ruta ausente, vacía o sintácticamente inválida se considera
     * incompatible con el ELF actual.
     *
     * @param breakpoint breakpoint cuya resolución se desea comprobar
     * @param currentElf ruta normalizada del ELF autoritativo actual
     * @return {@code true} si ambas rutas identifican el mismo ELF
     */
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
    // RESULTADO
    // =========================================================

    /**
     * Resultado de convertir el estado del proyecto Eclipse en una
     * solicitud neutral de ejecución SIWA.
     *
     * @param success indica si la preparación fue satisfactoria
     * @param request solicitud de ejecución construida
     * @param artifactValidation resultado de validar los artefactos comunes
     * @param totalBreakpoints cantidad total de breakpoints encontrados
     * @param enabledBreakpoints cantidad de breakpoints habilitados
     * @param includedBreakpoints cantidad de breakpoints incorporados
     *        efectivamente a la solicitud
     * @param unresolvedEnabledBreakpoints cantidad de breakpoints habilitados
     *        que permanecen sin resolución
     * @param staleEnabledBreakpoints cantidad de breakpoints habilitados cuya
     *        resolución pertenece a otro ELF
     * @param uniquePcAddresses cantidad de direcciones PC únicas incluidas
     * @param message mensaje descriptivo del resultado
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

        /**
         * Normaliza el mensaje para evitar valores nulos en el resultado.
         */
        public PreparationResult {

            message =
                    message == null
                            ? ""
                            : message;
        }
    }
}