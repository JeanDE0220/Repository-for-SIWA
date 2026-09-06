/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.model;

/**
 * Represents one region of the SIWA memory map.
 */
public final class SiwaMemoryRegion {

    private final String name;
    private final long startAddress;
    private final long endAddress;
    private final String type;
    private final boolean valid;

    /**
     * Backward-compatible constructor.
     *
     * @param name region name
     * @param startAddress first address
     * @param endAddress last address
     * @param valid whether the region is valid
     */
    public SiwaMemoryRegion(
            String name,
            long startAddress,
            long endAddress,
            boolean valid) {

        this(
                name,
                startAddress,
                endAddress,
                "UNKNOWN",
                valid);
    }

    /**
     * Creates a complete SIWA memory region.
     *
     * @param name region name
     * @param startAddress first address
     * @param endAddress last address
     * @param type region type
     * @param valid whether the region is valid
     */
    public SiwaMemoryRegion(
            String name,
            long startAddress,
            long endAddress,
            String type,
            boolean valid) {

        this.name = name;
        this.startAddress = startAddress;
        this.endAddress = endAddress;
        this.type = type;
        this.valid = valid;
    }

    public String getName() {
        return name;
    }

    public long getStartAddress() {
        return startAddress;
    }

    public long getEndAddress() {
        return endAddress;
    }

    public String getType() {
        return type;
    }

    public boolean isValid() {
        return valid;
    }

    /**
     * Checks whether an address belongs to this region.
     *
     * @param address address to test
     * @return true if the address belongs to the region
     */
    public boolean contains(long address) {

        return address >= startAddress
                && address <= endAddress;
    }

    /**
     * Returns the size of this region in bytes.
     *
     * @return region size
     */
    public long getSize() {

        return endAddress
                - startAddress
                + 1;
    }
}