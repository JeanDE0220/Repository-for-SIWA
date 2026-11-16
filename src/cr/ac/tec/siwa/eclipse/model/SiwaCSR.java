/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.model;

/**
 * Describe un registro de control y estado (CSR) de SIWA.
 *
 * La dirección arquitectónica visible para el software se mantiene
 * separada del índice interno utilizado por el banco de CSR de SIWA.
 */
public final class SiwaCSR {

    public enum Status {
        CURRENT,
        LEGACY,
        NOT_IMPLEMENTED
    }

    public enum Access {
        READ_ONLY,
        WRITE_ONLY,
        READ_WRITE,
        DYNAMIC,
        UNKNOWN
    }

    public enum Source {
        STANDARD_RISCV,
        SIWA_CUSTOM,
        SIWA_LEGACY
    }

    private final String name;

    private final int architecturalAddress;

    private final Integer internalIndex;

    private final int width;

    private final String reset;

    private final Status status;

    private final Access access;

    private final String readOnlyMask;

    private final Integer alignment;

    private final Source source;

    private final String description;

    /**
     * Constructor completo utilizado por el cargador de arquitectura JSON.
     *
     * @param name nombre del CSR
     * @param architecturalAddress dirección arquitectónica visible al software
     * @param internalIndex índice interno del banco CSR, cuando corresponde
     * @param width ancho del registro en bits
     * @param reset valor de reinicio
     * @param status estado de implementación
     * @param access tipo de acceso permitido
     * @param readOnlyMask máscara de bits de solo lectura
     * @param alignment requisito de alineamiento, cuando corresponde
     * @param source origen arquitectónico del CSR
     * @param description descripción del registro
     */
    public SiwaCSR(
            String name,
            int architecturalAddress,
            Integer internalIndex,
            int width,
            String reset,
            Status status,
            Access access,
            String readOnlyMask,
            Integer alignment,
            Source source,
            String description) {

        this.name =
                name;

        this.architecturalAddress =
                architecturalAddress;

        this.internalIndex =
                internalIndex;

        this.width =
                width;

        this.reset =
                reset;

        this.status =
                status;

        this.access =
                access;

        this.readOnlyMask =
                readOnlyMask;

        this.alignment =
                alignment;

        this.source =
                source;

        this.description =
                description;
    }

    /**
     * Constructor de compatibilidad conservado para consumidores existentes
     * del complemento.
     *
     * @param name nombre del CSR
     * @param address dirección arquitectónica del CSR
     */
    public SiwaCSR(
            String name,
            int address) {

        this(
                name,
                address,
                null,
                32,
                null,
                Status.CURRENT,
                Access.UNKNOWN,
                null,
                null,
                Source.SIWA_CUSTOM,
                null);
    }

    public String getName() {
        return name;
    }

    public int getArchitecturalAddress() {
        return architecturalAddress;
    }

    /**
     * Alias de compatibilidad para obtener la dirección del CSR.
     *
     * El código existente interpreta {@code address} como la dirección
     * arquitectónica visible para el software, no como el índice interno
     * del banco CSR.
     *
     * @return dirección arquitectónica del CSR
     */
    public int getAddress() {
        return architecturalAddress;
    }

    public Integer getInternalIndex() {
        return internalIndex;
    }

    public int getWidth() {
        return width;
    }

    public String getReset() {
        return reset;
    }

    public Status getStatus() {
        return status;
    }

    public Access getAccess() {
        return access;
    }

    public String getReadOnlyMask() {
        return readOnlyMask;
    }

    public Integer getAlignment() {
        return alignment;
    }

    public Source getSource() {
        return source;
    }

    public String getDescription() {
        return description;
    }

    public boolean isCurrent() {
        return status == Status.CURRENT;
    }

    public boolean isLegacy() {
        return status == Status.LEGACY;
    }

    public boolean isImplemented() {

        return status == Status.CURRENT
                || status == Status.LEGACY;
    }

    @Override
    public String toString() {

        return name
                + " (0x"
                + String.format(
                        "%03X",
                        architecturalAddress)
                + ")";
    }
}