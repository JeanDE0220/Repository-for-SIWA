/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.model;

import java.util.Collections;
import java.util.List;

/**
 * Describe una región arquitectónica de memoria de SIWA.
 *
 * El modelo separa el rango de direcciones arquitectónicas,
 * la capacidad física y la información de enrutamiento del bus.
 */
public final class SiwaMemoryRegion {

    public enum RegionType {
        INSTRUCTION_LOCAL,
        DATA_LOCAL,
        INVALID_LOCAL,
        SPI_ENDPOINT,
        UART_ENDPOINT,
        SELF_FETCH_ENDPOINT,
        INVALID_SINGLE_CORE
    }

    public enum AccessWidth {
        BYTE,
        HALFWORD,
        WORD
    }

    public enum AlignmentPolicy {
        NATURAL_BY_WIDTH,
        ENDPOINT_DEFINED,
        NONE
    }

    public enum IssueStatus {
        KNOWN_PECULIARITY,
        PROBABLE_RTL_ISSUE,
        NEEDS_ADDITIONAL_SIMULATION,
        TEST_GAP
    }

    public enum Operation {
        READ,
        WRITE
    }

    public enum AccessRisk {
        NORMAL,
        SPECIAL,
        DESTRUCTIVE
    }

    private final String name;

    private final long startAddress;

    private final long declaredEnd;

    private final RegionType regionType;

    private final String description;

    private final boolean routingWindow;

    private final Long routingWindowSizeBytes;

    private final Long physicalCapacityBytes;

    private final String backingMemoryId;

    private final boolean readable;

    private final boolean writable;

    private final boolean executable;

    private final List<AccessWidth> accessWidths;

    private final AlignmentPolicy alignmentPolicy;

    private final String busEndpoint;

    private final List<KnownIssue> knownIssues;

    private final List<SpecialAccessSemantic>
            specialAccessSemantics;

    /**
     * Constructor arquitectónico completo.
     */
    public SiwaMemoryRegion(
            String name,
            long startAddress,
            long declaredEnd,
            RegionType regionType,
            String description,
            boolean routingWindow,
            Long routingWindowSizeBytes,
            Long physicalCapacityBytes,
            String backingMemoryId,
            boolean readable,
            boolean writable,
            boolean executable,
            List<AccessWidth> accessWidths,
            AlignmentPolicy alignmentPolicy,
            String busEndpoint,
            List<KnownIssue> knownIssues,
            List<SpecialAccessSemantic>
                    specialAccessSemantics) {

        if (declaredEnd < startAddress) {

            throw new IllegalArgumentException(
                    "Memory region end cannot be "
                            + "smaller than its start.");
        }

        this.name =
                name;

        this.startAddress =
                startAddress;

        this.declaredEnd =
                declaredEnd;

        this.regionType =
                regionType;

        this.description =
                description;

        this.routingWindow =
                routingWindow;

        this.routingWindowSizeBytes =
                routingWindowSizeBytes;

        this.physicalCapacityBytes =
                physicalCapacityBytes;

        this.backingMemoryId =
                backingMemoryId;

        this.readable =
                readable;

        this.writable =
                writable;

        this.executable =
                executable;

        this.accessWidths =
                accessWidths == null
                        ? List.of()
                        : List.copyOf(
                                accessWidths);

        this.alignmentPolicy =
                alignmentPolicy;

        this.busEndpoint =
                busEndpoint;

        this.knownIssues =
                knownIssues == null
                        ? List.of()
                        : List.copyOf(
                                knownIssues);

        this.specialAccessSemantics =
                specialAccessSemantics == null
                        ? List.of()
                        : List.copyOf(
                                specialAccessSemantics);
    }

    /**
     * Constructor de compatibilidad utilizado por código existente.
     *
     * Este constructor no es utilizado por el cargador central
     * de arquitectura.
     */
    public SiwaMemoryRegion(
            String name,
            long startAddress,
            long endAddress,
            String type,
            boolean valid) {

        this(
                name,
                startAddress,
                endAddress,
                mapLegacyType(
                        type,
                        valid),
                null,
                false,
                null,
                null,
                null,
                valid,
                valid,
                false,
                List.of(
                        AccessWidth.BYTE,
                        AccessWidth.HALFWORD,
                        AccessWidth.WORD),
                AlignmentPolicy.NATURAL_BY_WIDTH,
                null,
                List.of(),
                List.of());
    }

    private static RegionType mapLegacyType(
            String type,
            boolean valid) {

        if (!valid) {
            return RegionType.INVALID_LOCAL;
        }

        if (type == null) {
            return RegionType.DATA_LOCAL;
        }

        if ("RAM".equalsIgnoreCase(
                type)) {

            return RegionType.DATA_LOCAL;
        }

        if ("INVALID".equalsIgnoreCase(
                type)) {

            return RegionType.INVALID_LOCAL;
        }

        return RegionType.DATA_LOCAL;
    }

    public String getName() {
        return name;
    }

    public long getStartAddress() {
        return startAddress;
    }

    /**
     * Método de acceso de compatibilidad.
     *
     * Devuelve el final del rango declarado arquitectónicamente.
     *
     * @return dirección final declarada
     */
    public long getEndAddress() {
        return declaredEnd;
    }

    public long getDeclaredEnd() {
        return declaredEnd;
    }

    public RegionType getRegionType() {
        return regionType;
    }

    /**
     * Obtiene la representación de tipo conservada para vistas y
     * validadores que utilizan la interfaz de compatibilidad.
     *
     * @return tipo de región compatible con consumidores existentes
     */
    public String getType() {

        return switch (regionType) {

            case DATA_LOCAL ->
                "RAM";

            case INSTRUCTION_LOCAL ->
                "INSTRUCTION";

            case INVALID_LOCAL,
                 INVALID_SINGLE_CORE ->
                "INVALID";

            case SPI_ENDPOINT,
                 UART_ENDPOINT,
                 SELF_FETCH_ENDPOINT ->
                "IO";
        };
    }

    public String getDescription() {
        return description;
    }

    public boolean isRoutingWindow() {
        return routingWindow;
    }

    public Long getRoutingWindowSizeBytes() {
        return routingWindowSizeBytes;
    }

    public Long getPhysicalCapacityBytes() {
        return physicalCapacityBytes;
    }

    public String getBackingMemoryId() {
        return backingMemoryId;
    }

    public boolean isReadable() {
        return readable;
    }

    public boolean isWritable() {
        return writable;
    }

    public boolean isExecutable() {
        return executable;
    }

    public List<AccessWidth> getAccessWidths() {

        return Collections.unmodifiableList(
                accessWidths);
    }

    public AlignmentPolicy getAlignmentPolicy() {
        return alignmentPolicy;
    }

    public String getBusEndpoint() {
        return busEndpoint;
    }

    public List<KnownIssue> getKnownIssues() {

        return Collections.unmodifiableList(
                knownIssues);
    }

    public List<SpecialAccessSemantic>
            getSpecialAccessSemantics() {

        return Collections.unmodifiableList(
                specialAccessSemantics);
    }

    public boolean isValid() {

        return regionType
                != RegionType.INVALID_LOCAL
                && regionType
                != RegionType.INVALID_SINGLE_CORE;
    }

    public boolean contains(
            long address) {

        return address >= startAddress
                && address <= declaredEnd;
    }

    public long getSize() {

        return declaredEnd
                - startAddress
                + 1L;
    }

    // =========================================================
    // PROBLEMA CONOCIDO
    // =========================================================

    public static final class KnownIssue {

        private final String id;
        private final IssueStatus status;
        private final String description;

        public KnownIssue(
                String id,
                IssueStatus status,
                String description) {

            this.id =
                    id;

            this.status =
                    status;

            this.description =
                    description;
        }

        public String getId() {
            return id;
        }

        public IssueStatus getStatus() {
            return status;
        }

        public String getDescription() {
            return description;
        }
    }

    // =========================================================
    // SEMÁNTICA ESPECIAL DE ACCESO
    // =========================================================

    public static final class SpecialAccessSemantic {

        private final Operation operation;

        private final AccessWidth accessWidth;

        private final String semantic;

        private final AccessRisk risk;

        public SpecialAccessSemantic(
                Operation operation,
                AccessWidth accessWidth,
                String semantic,
                AccessRisk risk) {

            this.operation =
                    operation;

            this.accessWidth =
                    accessWidth;

            this.semantic =
                    semantic;

            this.risk =
                    risk;
        }

        public Operation getOperation() {
            return operation;
        }

        public AccessWidth getAccessWidth() {
            return accessWidth;
        }

        public String getSemantic() {
            return semantic;
        }

        public AccessRisk getRisk() {
            return risk;
        }
    }
}