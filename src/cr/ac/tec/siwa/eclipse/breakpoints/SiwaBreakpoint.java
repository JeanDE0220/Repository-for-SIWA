/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.breakpoints;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import org.eclipse.core.resources.IFile;

/**
 * Representa un breakpoint lógico o punto de prueba de SIWA.
 *
 * <p>El breakpoint se asocia con un archivo fuente del workspace y con
 * una línea específica. Puede habilitarse o deshabilitarse y persiste
 * mediante marcadores de recursos de Eclipse.
 *
 * <p>Cuando existe información DWARF del ELF actual, el punto lógico
 * puede resolverse a una o varias direcciones de contador de programa
 * (PC). Por ejemplo, una misma línea de código fuente puede corresponder
 * a múltiples direcciones ejecutables.
 *
 * <p>Una dirección PC resuelta no implica que SIWA proporcione por sí
 * mismo mecanismos de detención de hardware o depuración física.
 */
public final class SiwaBreakpoint {

    /**
     * Etiqueta descriptiva utilizada para identificar el tipo
     * de breakpoint administrado por SIWA.
     */
    public static final String KIND_LABEL =
            "Logical breakpoint / test point";

    /**
     * Descripción de la forma en que el punto lógico se relaciona
     * con una dirección ejecutable.
     */
    public static final String EXECUTION_SEMANTICS =
            "Source-level marker resolved through ELF/DWARF";

    /**
     * Descripción que aclara que el punto lógico no representa
     * por sí mismo una detención física del hardware.
     */
    public static final String HARDWARE_SEMANTICS =
            "No hardware halt is currently associated "
                    + "with this point";

    /**
     * Descripción del comportamiento arquitectónico asociado
     * con la instrucción EBREAK.
     */
    public static final String EBREAK_SEMANTICS =
            "EBREAK generates a BREAKPOINT trap";

    /**
     * Resume la relación conceptual entre una línea fuente,
     * su resolución ELF/DWARF y la instrumentación de ejecución.
     */
    public static final String FUTURE_BACKEND =
            "Source line -> ELF/DWARF -> PC -> "
                    + "simulation instrumentation";

    /**
     * Estado de resolución del breakpoint mediante información DWARF.
     */
    public enum ResolutionStatus {

        /**
         * No se ha realizado una resolución ELF/DWARF para
         * este punto lógico.
         */
        NOT_RESOLVED,

        /**
         * Se obtuvo al menos una dirección PC a partir
         * del DWARF del ELF actual.
         */
        RESOLVED,

        /**
         * Se intentó la resolución, pero la línea fuente
         * no posee una asociación PC disponible.
         */
        UNRESOLVED
    }

    /**
     * Archivo fuente del workspace asociado con el breakpoint.
     */
    private final IFile file;

    /**
     * Número de línea fuente asociado con el breakpoint.
     */
    private final int lineNumber;

    /**
     * Indica si el breakpoint se encuentra habilitado.
     */
    private boolean enabled;

    /**
     * Estado actual de resolución ELF/DWARF.
     */
    private final ResolutionStatus resolutionStatus;

    /**
     * Direcciones PC obtenidas para la línea fuente.
     */
    private final List<Long> pcAddresses;

    /**
     * Ruta del ELF utilizado durante la resolución.
     */
    private final String elfPath;

    /**
     * Mensaje descriptivo asociado con el resultado
     * de la resolución.
     */
    private final String resolutionMessage;

    /**
     * Crea un punto lógico habilitado sin resolución DWARF actual.
     *
     * @param file archivo fuente asociado
     * @param lineNumber número de línea del breakpoint
     */
    public SiwaBreakpoint(
            IFile file,
            int lineNumber) {

        this(
                file,
                lineNumber,
                true);
    }

    /**
     * Crea un punto lógico sin resolución DWARF actual.
     *
     * @param file archivo fuente asociado
     * @param lineNumber número de línea del breakpoint
     * @param enabled estado inicial de habilitación
     */
    public SiwaBreakpoint(
            IFile file,
            int lineNumber,
            boolean enabled) {

        this(
                file,
                lineNumber,
                enabled,
                ResolutionStatus.NOT_RESOLVED,
                List.of(),
                "",
                "");
    }

    /**
     * Construye el modelo completo de un breakpoint lógico.
     *
     * @param file archivo fuente asociado
     * @param lineNumber número de línea del breakpoint
     * @param enabled indica si el punto está habilitado
     * @param resolutionStatus estado de resolución DWARF
     * @param pcAddresses direcciones PC asociadas
     * @param elfPath ruta del ELF utilizado para resolver el punto
     * @param resolutionMessage mensaje descriptivo de la resolución
     */
    public SiwaBreakpoint(
            IFile file,
            int lineNumber,
            boolean enabled,
            ResolutionStatus resolutionStatus,
            List<Long> pcAddresses,
            String elfPath,
            String resolutionMessage) {

        if (file == null) {

            throw new IllegalArgumentException(
                    "Breakpoint file cannot be null.");
        }

        if (lineNumber <= 0) {

            throw new IllegalArgumentException(
                    "Breakpoint line must be greater than zero.");
        }

        this.file =
                file;

        this.lineNumber =
                lineNumber;

        this.enabled =
                enabled;

        this.resolutionStatus =
                resolutionStatus == null
                        ? ResolutionStatus.NOT_RESOLVED
                        : resolutionStatus;

        this.pcAddresses =
                pcAddresses == null
                        ? List.of()
                        : List.copyOf(
                                pcAddresses);

        this.elfPath =
                elfPath == null
                        ? ""
                        : elfPath;

        this.resolutionMessage =
                resolutionMessage == null
                        ? ""
                        : resolutionMessage;
    }

    // =========================================================
    // ORIGEN
    // =========================================================

    /**
     * Obtiene el archivo fuente asociado con el breakpoint.
     *
     * @return archivo fuente
     */
    public IFile getFile() {

        return file;
    }

    /**
     * Obtiene el número de línea asociado con el breakpoint.
     *
     * @return número de línea fuente
     */
    public int getLineNumber() {

        return lineNumber;
    }

    // =========================================================
    // ESTADO DE HABILITACIÓN
    // =========================================================

    /**
     * Indica si el breakpoint se encuentra habilitado.
     *
     * @return {@code true} si está habilitado
     */
    public boolean isEnabled() {

        return enabled;
    }

    /**
     * Modifica el estado de habilitación del breakpoint.
     *
     * @param enabled nuevo estado
     */
    public void setEnabled(
            boolean enabled) {

        this.enabled =
                enabled;
    }

    /**
     * Habilita el breakpoint.
     */
    public void enable() {

        enabled =
                true;
    }

    /**
     * Deshabilita el breakpoint.
     */
    public void disable() {

        enabled =
                false;
    }

    // =========================================================
    // SEMÁNTICA
    // =========================================================

    /**
     * Obtiene la etiqueta descriptiva del tipo de punto.
     *
     * @return etiqueta del breakpoint
     */
    public String getKindLabel() {

        return KIND_LABEL;
    }

    // =========================================================
    // RESOLUCIÓN DWARF
    // =========================================================

    /**
     * Obtiene el estado actual de resolución DWARF.
     *
     * @return estado de resolución
     */
    public ResolutionStatus getResolutionStatus() {

        return resolutionStatus;
    }

    /**
     * Indica si el breakpoint posee una resolución DWARF válida
     * y al menos una dirección PC.
     *
     * @return {@code true} si está resuelto
     */
    public boolean isResolved() {

        return resolutionStatus
                == ResolutionStatus.RESOLVED
                && !pcAddresses.isEmpty();
    }

    /**
     * Obtiene las direcciones PC asociadas con la línea fuente.
     *
     * @return lista de direcciones PC
     */
    public List<Long> getPcAddresses() {

        return pcAddresses;
    }

    /**
     * Obtiene la cantidad de direcciones PC asociadas.
     *
     * @return cantidad de direcciones
     */
    public int getPcAddressCount() {

        return pcAddresses.size();
    }

    /**
     * Obtiene la ruta del ELF utilizado para resolver el punto.
     *
     * @return ruta del ELF
     */
    public String getElfPath() {

        return elfPath;
    }

    /**
     * Obtiene el mensaje asociado con la resolución DWARF.
     *
     * @return mensaje de resolución
     */
    public String getResolutionMessage() {

        return resolutionMessage;
    }

    /**
     * Obtiene una representación legible del estado de resolución.
     *
     * @return etiqueta del estado
     */
    public String getResolutionLabel() {

        return switch (resolutionStatus) {

            case RESOLVED ->
                    "Resolved";

            case UNRESOLVED ->
                    "Unresolved";

            case NOT_RESOLVED ->
                    "Not resolved";
        };
    }

    /**
     * Genera una representación textual de las direcciones PC.
     *
     * @return direcciones separadas por coma o {@code "-"} si no existen
     */
    public String getFormattedPcAddresses() {

        if (pcAddresses.isEmpty()) {

            return "-";
        }

        return pcAddresses
                .stream()
                .map(
                        SiwaBreakpoint::formatAddress)
                .collect(
                        Collectors.joining(
                                ", "));
    }

    /**
     * Formatea una dirección como un valor hexadecimal de 32 bits.
     *
     * @param address dirección que se desea representar
     * @return dirección hexadecimal
     */
    private static String formatAddress(
            long address) {

        return String.format(
                "0x%08X",
                address);
    }

    // =========================================================
    // IDENTIDAD
    // =========================================================

    /**
     * Compara la identidad lógica de dos breakpoints.
     *
     * <p>La identidad depende únicamente del archivo y la línea.
     * El estado ELF/DWARF no forma parte de la identidad para evitar
     * que una reconstrucción del programa convierta el mismo punto
     * lógico en un breakpoint diferente.
     *
     * @param object objeto que se desea comparar
     * @return {@code true} si ambos representan el mismo punto lógico
     */
    @Override
    public boolean equals(
            Object object) {

        if (this == object) {

            return true;
        }

        if (!(object
                instanceof SiwaBreakpoint other)) {

            return false;
        }

        return lineNumber
                == other.lineNumber
                && file.equals(
                        other.file);
    }

    /**
     * Calcula el hash utilizando los mismos elementos
     * empleados para determinar la identidad.
     *
     * @return valor hash
     */
    @Override
    public int hashCode() {

        return Objects.hash(
                file,
                lineNumber);
    }

    /**
     * Genera una representación textual del breakpoint.
     *
     * @return descripción del punto lógico
     */
    @Override
    public String toString() {

        return file.getProjectRelativePath()
                + ":"
                + lineNumber
                + " [logical/test point, "
                + (enabled
                        ? "enabled"
                        : "disabled")
                + ", "
                + getResolutionLabel()
                + "]";
    }
}