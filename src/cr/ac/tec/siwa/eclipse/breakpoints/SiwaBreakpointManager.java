/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.breakpoints;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;

import cr.ac.tec.siwa.eclipse.breakpoints
        .SiwaBreakpoint.ResolutionStatus;

/**
 * Administra los marcadores persistentes utilizados para representar
 * breakpoints lógicos o puntos de prueba de SIWA.
 *
 * <p>Además del archivo, la línea y el estado de habilitación, cada
 * marcador puede almacenar metadatos de resolución ELF/DWARF sin
 * alterar la identidad del breakpoint ni su semántica a nivel de
 * código fuente.
 *
 * <p>Esta clase concentra las operaciones de creación, eliminación,
 * habilitación, consulta, persistencia y reconstrucción de los
 * breakpoints lógicos almacenados mediante marcadores de Eclipse.
 */
public final class SiwaBreakpointManager {

    /**
     * Identificador persistente del marcador Eclipse utilizado por SIWA.
     *
     * <p>No debe modificarse porque la persistencia de marcadores
     * existentes depende directamente de este valor.
     */
    public static final String MARKER_ID =
            "cr.ac.tec.siwa.eclipse.siwaBreakpoint";

    /**
     * Atributo persistente que indica si el breakpoint está habilitado.
     */
    public static final String ATTR_ENABLED =
            "cr.ac.tec.siwa.eclipse.breakpoint.enabled";

    // =========================================================
    // ATRIBUTOS DWARF
    // =========================================================

    /**
     * Atributo persistente con el estado de resolución DWARF.
     */
    public static final String ATTR_DWARF_STATUS =
            "cr.ac.tec.siwa.eclipse.breakpoint.dwarfStatus";

    /**
     * Atributo persistente con las direcciones PC resueltas.
     */
    public static final String ATTR_DWARF_PCS =
            "cr.ac.tec.siwa.eclipse.breakpoint.dwarfPcs";

    /**
     * Atributo persistente con la cantidad de direcciones PC resueltas.
     */
    public static final String ATTR_DWARF_PC_COUNT =
            "cr.ac.tec.siwa.eclipse.breakpoint.dwarfPcCount";

    /**
     * Atributo persistente con la ruta del ELF utilizado
     * durante la resolución.
     */
    public static final String ATTR_DWARF_ELF =
            "cr.ac.tec.siwa.eclipse.breakpoint.dwarfElf";

    /**
     * Atributo persistente con el mensaje asociado con la resolución.
     */
    public static final String ATTR_DWARF_MESSAGE =
            "cr.ac.tec.siwa.eclipse.breakpoint.dwarfMessage";

    /**
     * Impide crear instancias del administrador.
     */
    private SiwaBreakpointManager() {
        // Clase de utilidad.
    }

    // =========================================================
    // AGREGAR
    // =========================================================

    /**
     * Crea o reactiva un breakpoint lógico en una línea fuente.
     *
     * <p>Si ya existe un marcador para el mismo archivo y línea,
     * no se crea un duplicado; el marcador existente se habilita.
     *
     * @param file archivo fuente
     * @param lineNumber número de línea
     * @return modelo del breakpoint persistido
     * @throws CoreException si la ubicación no es válida o no puede persistirse
     */
    public static SiwaBreakpoint addBreakpoint(
            IFile file,
            int lineNumber)
            throws CoreException {

        validateLocation(
                file,
                lineNumber);

        IMarker existing =
                findMarker(
                        file,
                        lineNumber);

        /*
         * El mismo archivo y la misma línea representan
         * el mismo punto lógico.
         */
        if (existing != null) {

            setMarkerEnabled(
                    existing,
                    true);

            return toBreakpoint(
                    existing);
        }

        IMarker marker =
                file.createMarker(
                        MARKER_ID);

        marker.setAttribute(
                IMarker.LINE_NUMBER,
                lineNumber);

        marker.setAttribute(
                ATTR_ENABLED,
                true);

        /*
         * Un breakpoint recién creado todavía no está
         * asociado con el ELF actual.
         */
        initializeResolutionAttributes(
                marker);

        marker.setAttribute(
                IMarker.MESSAGE,
                createMessage(
                        file,
                        lineNumber,
                        true));

        return toBreakpoint(
                marker);
    }

    // =========================================================
    // ELIMINAR
    // =========================================================

    /**
     * Elimina el marcador asociado con un breakpoint lógico.
     *
     * @param breakpoint breakpoint que se desea eliminar
     * @throws CoreException si Eclipse no puede eliminar el marcador
     */
    public static void removeBreakpoint(
            SiwaBreakpoint breakpoint)
            throws CoreException {

        if (breakpoint == null) {

            return;
        }

        removeBreakpoint(
                breakpoint.getFile(),
                breakpoint.getLineNumber());
    }

    /**
     * Elimina el breakpoint correspondiente a un archivo y línea.
     *
     * @param file archivo fuente
     * @param lineNumber número de línea
     * @throws CoreException si Eclipse no puede consultar o eliminar el marcador
     */
    public static void removeBreakpoint(
            IFile file,
            int lineNumber)
            throws CoreException {

        IMarker marker =
                findMarker(
                        file,
                        lineNumber);

        if (marker != null
                && marker.exists()) {

            marker.delete();
        }
    }

    // =========================================================
    // HABILITAR / DESHABILITAR
    // =========================================================

    /**
     * Modifica el estado de habilitación de un breakpoint persistente.
     *
     * @param breakpoint breakpoint que se desea modificar
     * @param enabled nuevo estado
     * @throws CoreException si el marcador no existe o no puede actualizarse
     */
    public static void setEnabled(
            SiwaBreakpoint breakpoint,
            boolean enabled)
            throws CoreException {

        if (breakpoint == null) {

            return;
        }

        IMarker marker =
                findMarker(
                        breakpoint.getFile(),
                        breakpoint.getLineNumber());

        if (marker == null) {

            throw new CoreException(
                    Status.error(
                            "SIWA logical breakpoint / test point "
                                    + "could not be found."));
        }

        setMarkerEnabled(
                marker,
                enabled);

        breakpoint.setEnabled(
                enabled);
    }

    /**
     * Invierte el estado actual de habilitación de un breakpoint.
     *
     * @param breakpoint breakpoint que se desea alternar
     * @throws CoreException si el marcador no puede actualizarse
     */
    public static void toggleBreakpoint(
            SiwaBreakpoint breakpoint)
            throws CoreException {

        if (breakpoint == null) {

            return;
        }

        setEnabled(
                breakpoint,
                !breakpoint.isEnabled());
    }

    /**
     * Actualiza el atributo persistente de habilitación del marcador
     * y su mensaje descriptivo.
     *
     * @param marker marcador Eclipse
     * @param enabled nuevo estado
     * @throws CoreException si no puede actualizarse el marcador
     */
    private static void setMarkerEnabled(
            IMarker marker,
            boolean enabled)
            throws CoreException {

        marker.setAttribute(
                ATTR_ENABLED,
                enabled);

        IResource resource =
                marker.getResource();

        if (resource
                instanceof IFile file) {

            int line =
                    marker.getAttribute(
                            IMarker.LINE_NUMBER,
                            -1);

            marker.setAttribute(
                    IMarker.MESSAGE,
                    createMessage(
                            file,
                            line,
                            enabled));
        }
    }

    // =========================================================
    // CONSULTA
    // =========================================================

    /**
     * Obtiene los breakpoints persistentes de un proyecto SIWA.
     *
     * <p>Los resultados se ordenan primero por la ruta relativa
     * del archivo y posteriormente por número de línea.
     *
     * @param project proyecto consultado
     * @return lista ordenada de breakpoints
     * @throws CoreException si no pueden consultarse los marcadores
     */
    public static List<SiwaBreakpoint> getBreakpoints(
            IProject project)
            throws CoreException {

        List<SiwaBreakpoint> result =
                new ArrayList<>();

        if (project == null
                || !project.isAccessible()) {

            return result;
        }

        IMarker[] markers =
                project.findMarkers(
                        MARKER_ID,
                        true,
                        IResource.DEPTH_INFINITE);

        for (IMarker marker : markers) {

            if (!marker.exists()) {

                continue;
            }

            IResource resource =
                    marker.getResource();

            if (!(resource
                    instanceof IFile)) {

                continue;
            }

            result.add(
                    toBreakpoint(
                            marker));
        }

        result.sort(
                Comparator
                        .comparing(
                                (SiwaBreakpoint breakpoint) ->
                                        breakpoint
                                                .getFile()
                                                .getProjectRelativePath()
                                                .toString())
                        .thenComparingInt(
                                SiwaBreakpoint
                                        ::getLineNumber));

        return result;
    }

    /**
     * Determina si existe un breakpoint en una ubicación concreta.
     *
     * @param file archivo fuente
     * @param lineNumber número de línea
     * @return {@code true} si existe un marcador correspondiente
     * @throws CoreException si Eclipse no puede consultar los marcadores
     */
    public static boolean hasBreakpoint(
            IFile file,
            int lineNumber)
            throws CoreException {

        return findMarker(
                file,
                lineNumber) != null;
    }

    /**
     * Elimina todos los breakpoints persistentes de un proyecto.
     *
     * @param project proyecto cuyos puntos deben eliminarse
     * @throws CoreException si Eclipse no puede eliminar los marcadores
     */
    public static void clearBreakpoints(
            IProject project)
            throws CoreException {

        if (project == null
                || !project.isAccessible()) {

            return;
        }

        project.deleteMarkers(
                MARKER_ID,
                true,
                IResource.DEPTH_INFINITE);
    }

    /**
     * Obtiene todos los marcadores persistentes pertenecientes
     * al proyecto seleccionado.
     *
     * @param project proyecto cuyos marcadores se desean consultar
     * @return arreglo con los marcadores de breakpoint encontrados
     * @throws CoreException si Eclipse no puede consultar los recursos
     */
    public static IMarker[] getBreakpointMarkers(
            IProject project)
            throws CoreException {

        if (project == null
                || !project.isAccessible()) {

            return new IMarker[0];
        }

        return project.findMarkers(
                MARKER_ID,
                true,
                IResource.DEPTH_INFINITE);
    }

    // =========================================================
    // METADATOS DE RESOLUCIÓN
    // =========================================================

    /**
     * Persiste el resultado de resolución ELF/DWARF de un marcador.
     *
     * @param marker marcador que se actualizará
     * @param status estado de resolución
     * @param addresses direcciones PC asociadas
     * @param elfPath ruta del ELF utilizado
     * @param message mensaje descriptivo del resultado
     * @throws CoreException si Eclipse no puede actualizar el marcador
     */
    public static void setResolution(
            IMarker marker,
            ResolutionStatus status,
            List<Long> addresses,
            String elfPath,
            String message)
            throws CoreException {

        if (marker == null
                || !marker.exists()) {

            return;
        }

        ResolutionStatus effectiveStatus =
                status == null
                        ? ResolutionStatus.NOT_RESOLVED
                        : status;

        List<Long> effectiveAddresses =
                addresses == null
                        ? List.of()
                        : addresses;

        marker.setAttribute(
                ATTR_DWARF_STATUS,
                effectiveStatus.name());

        marker.setAttribute(
                ATTR_DWARF_PCS,
                formatAddressesForMarker(
                        effectiveAddresses));

        marker.setAttribute(
                ATTR_DWARF_PC_COUNT,
                effectiveAddresses.size());

        marker.setAttribute(
                ATTR_DWARF_ELF,
                elfPath == null
                        ? ""
                        : elfPath);

        marker.setAttribute(
                ATTR_DWARF_MESSAGE,
                message == null
                        ? ""
                        : message);
    }

    /**
     * Invalida todas las resoluciones PC previas de un proyecto.
     *
     * <p>Debe ejecutarse cuando corresponde descartar direcciones
     * asociadas con un ELF anterior, evitando mostrarlas como si
     * pertenecieran a una construcción nueva.
     *
     * @param project proyecto cuyos resultados deben invalidarse
     * @param message mensaje que describe la invalidación
     * @throws CoreException si no pueden actualizarse los marcadores
     */
    public static void clearResolutions(
            IProject project,
            String message)
            throws CoreException {

        for (IMarker marker
                : getBreakpointMarkers(
                        project)) {

            if (!marker.exists()) {

                continue;
            }

            setResolution(
                    marker,
                    ResolutionStatus.NOT_RESOLVED,
                    List.of(),
                    "",
                    message);
        }
    }

    // =========================================================
    // RESOLUCIÓN DE MARCADORES
    // =========================================================

    /**
     * Busca el marcador correspondiente a un archivo y línea.
     *
     * @param file archivo fuente
     * @param lineNumber número de línea
     * @return marcador encontrado o {@code null}
     * @throws CoreException si Eclipse no puede consultar los marcadores
     */
    private static IMarker findMarker(
            IFile file,
            int lineNumber)
            throws CoreException {

        if (file == null
                || !file.exists()) {

            return null;
        }

        IMarker[] markers =
                file.findMarkers(
                        MARKER_ID,
                        true,
                        IResource.DEPTH_ZERO);

        for (IMarker marker : markers) {

            int markerLine =
                    marker.getAttribute(
                            IMarker.LINE_NUMBER,
                            -1);

            if (markerLine
                    == lineNumber) {

                return marker;
            }
        }

        return null;
    }

    /**
     * Convierte un marcador persistente de Eclipse al modelo completo
     * {@link SiwaBreakpoint}.
     *
     * @param marker marcador que contiene los atributos persistidos
     * @return modelo lógico reconstruido
     * @throws CoreException si los atributos no pueden leerse
     */
    private static SiwaBreakpoint toBreakpoint(
            IMarker marker)
            throws CoreException {

        IResource resource =
                marker.getResource();

        if (!(resource
                instanceof IFile file)) {

            throw new CoreException(
                    Status.error(
                            "SIWA logical breakpoint marker "
                                    + "is not associated with a file."));
        }

        int lineNumber =
                marker.getAttribute(
                        IMarker.LINE_NUMBER,
                        -1);

        boolean enabled =
                marker.getAttribute(
                        ATTR_ENABLED,
                        true);

        ResolutionStatus status =
                parseResolutionStatus(
                        marker.getAttribute(
                                ATTR_DWARF_STATUS,
                                ResolutionStatus
                                        .NOT_RESOLVED
                                        .name()));

        List<Long> addresses =
                parseAddresses(
                        marker.getAttribute(
                                ATTR_DWARF_PCS,
                                ""));

        String elfPath =
                marker.getAttribute(
                        ATTR_DWARF_ELF,
                        "");

        String resolutionMessage =
                marker.getAttribute(
                        ATTR_DWARF_MESSAGE,
                        "");

        return new SiwaBreakpoint(
                file,
                lineNumber,
                enabled,
                status,
                addresses,
                elfPath,
                resolutionMessage);
    }

    // =========================================================
    // INICIALIZACIÓN
    // =========================================================

    /**
     * Inicializa los atributos de resolución de un marcador nuevo.
     *
     * @param marker marcador recién creado
     * @throws CoreException si no puede actualizarse
     */
    private static void initializeResolutionAttributes(
            IMarker marker)
            throws CoreException {

        setResolution(
                marker,
                ResolutionStatus.NOT_RESOLVED,
                List.of(),
                "",
                "Build the SIWA ELF to resolve this "
                        + "logical point through DWARF.");
    }

    // =========================================================
    // CONVERSIÓN DE DATOS
    // =========================================================

    /**
     * Convierte la representación persistida del estado DWARF
     * al valor correspondiente del enumerado.
     *
     * @param value valor almacenado
     * @return estado reconocido o NOT_RESOLVED
     */
    private static ResolutionStatus
            parseResolutionStatus(
                    String value) {

        if (value == null
                || value.isBlank()) {

            return ResolutionStatus.NOT_RESOLVED;
        }

        try {

            return ResolutionStatus.valueOf(
                    value);

        } catch (IllegalArgumentException exception) {

            return ResolutionStatus.NOT_RESOLVED;
        }
    }

    /**
     * Convierte la representación persistida de las direcciones
     * en una lista de valores numéricos.
     *
     * @param value direcciones separadas por coma
     * @return lista inmutable de direcciones válidas
     */
    private static List<Long> parseAddresses(
            String value) {

        if (value == null
                || value.isBlank()) {

            return List.of();
        }

        List<Long> addresses =
                new ArrayList<>();

        for (String token
                : value.split(
                        ",")) {

            Long address =
                    parseAddress(
                            token);

            if (address != null) {

                addresses.add(
                        address);
            }
        }

        return List.copyOf(
                addresses);
    }

    /**
     * Convierte una dirección hexadecimal en un valor numérico.
     *
     * @param text dirección hexadecimal
     * @return dirección convertida o {@code null} si no es válida
     */
    private static Long parseAddress(
            String text) {

        if (text == null
                || text.isBlank()) {

            return null;
        }

        String normalized =
                text.trim();

        if (normalized.startsWith(
                "0x")
                || normalized.startsWith(
                        "0X")) {

            normalized =
                    normalized.substring(
                            2);
        }

        try {

            return Long.parseUnsignedLong(
                    normalized,
                    16);

        } catch (NumberFormatException exception) {

            return null;
        }
    }

    /**
     * Convierte una lista de direcciones PC al formato
     * utilizado por los atributos del marcador.
     *
     * @param addresses direcciones que se desean persistir
     * @return direcciones hexadecimales separadas por coma
     */
    private static String formatAddressesForMarker(
            List<Long> addresses) {

        if (addresses == null
                || addresses.isEmpty()) {

            return "";
        }

        StringBuilder builder =
                new StringBuilder();

        for (long address : addresses) {

            if (builder.length() > 0) {

                builder.append(
                        ",");
            }

            builder.append(
                    String.format(
                            "0x%08X",
                            address));
        }

        return builder.toString();
    }

    // =========================================================
    // VALIDACIÓN
    // =========================================================

    /**
     * Valida que una ubicación pueda utilizarse como breakpoint lógico.
     *
     * @param file archivo fuente
     * @param lineNumber número de línea
     * @throws CoreException si la ubicación no cumple las condiciones
     */
    private static void validateLocation(
            IFile file,
            int lineNumber)
            throws CoreException {

        if (file == null
                || !file.exists()) {

            throw new CoreException(
                    Status.error(
                            "Select an existing source file."));
        }

        if (!isSupportedSourceFile(
                file)) {

            throw new CoreException(
                    Status.error(
                            "SIWA logical breakpoints / test points "
                                    + "can currently be added only "
                                    + "to C or assembly source files."));
        }

        if (lineNumber <= 0) {

            throw new CoreException(
                    Status.error(
                            "Breakpoint line must be "
                                    + "greater than zero."));
        }

        int lineCount =
                countLines(
                        file);

        if (lineNumber > lineCount) {

            throw new CoreException(
                    Status.error(
                            "Breakpoint line "
                                    + lineNumber
                                    + " does not exist in file '"
                                    + file.getName()
                                    + "'."));
        }
    }

    /**
     * Determina si un archivo pertenece a un tipo fuente
     * admitido para breakpoints lógicos.
     *
     * @param file archivo que se desea comprobar
     * @return {@code true} para fuentes C o Assembly
     */
    private static boolean isSupportedSourceFile(
            IFile file) {

        String extension =
                file.getFileExtension();

        if (extension == null) {

            return false;
        }

        return extension.equalsIgnoreCase(
                "c")
                || extension.equalsIgnoreCase(
                        "s");
    }

    /**
     * Cuenta las líneas presentes en un archivo fuente.
     *
     * @param file archivo que se desea leer
     * @return cantidad de líneas
     * @throws CoreException si el archivo no puede leerse
     */
    private static int countLines(
            IFile file)
            throws CoreException {

        int count =
                0;

        try (
            InputStream input =
                    file.getContents();

            BufferedReader reader =
                    new BufferedReader(
                            new InputStreamReader(
                                    input,
                                    StandardCharsets.UTF_8))
        ) {

            while (reader.readLine()
                    != null) {

                count++;
            }

        } catch (IOException exception) {

            throw new CoreException(
                    Status.error(
                            "Unable to read source file '"
                                    + file.getName()
                                    + "'.",
                            exception));
        }

        return count;
    }

    // =========================================================
    // MENSAJE DEL MARCADOR
    // =========================================================

    /**
     * Construye el mensaje descriptivo almacenado en el marcador.
     *
     * @param file archivo asociado
     * @param lineNumber número de línea
     * @param enabled estado de habilitación
     * @return mensaje persistente del breakpoint
     */
    private static String createMessage(
            IFile file,
            int lineNumber,
            boolean enabled) {

        return "SIWA logical breakpoint / test point - "
                + file.getName()
                + ":"
                + lineNumber
                + " ["
                + (enabled
                        ? "enabled"
                        : "disabled")
                + "] - source-level marker; "
                + "DWARF PC resolution available after "
                + "a successful ELF build; "
                + "no hardware halt.";
    }
}