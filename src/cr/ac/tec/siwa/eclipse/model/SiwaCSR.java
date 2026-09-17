/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.model;

/**
 * Describes one SIWA Control and Status Register.
 *
 * The architectural address used by software is kept
 * separate from the internal SIWA CSR-bank index.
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
     * Complete constructor used by the JSON architecture loader.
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
     * Compatibility constructor kept temporarily for
     * existing plugin consumers.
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
     * Compatibility alias.
     *
     * Existing code previously interpreted "address"
     * as the SIWA CSR address.
     *
     * From Stage 19.5-A onward this always means the
     * architectural/programming-visible CSR address.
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