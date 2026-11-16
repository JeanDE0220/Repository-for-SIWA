/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.model;

import java.util.Collections;
import java.util.List;

/**
 * Perfil arquitectónico global de SIWA.
 *
 * Los valores arquitectónicos se cargan desde:
 *
 * resources/siwa/architecture.json
 *
 * Esta clase no contiene directamente el mapa de CSR,
 * la lista de instrucciones ni el mapa de memoria. Esos
 * elementos se almacenan en sus respectivos recursos JSON.
 */
public final class SiwaArchitectureProfile {

    public enum Endianness {
        LITTLE,
        BIG
    }

    public enum MemoryOrganization {
        SINGLE_PORT,
        DUAL_PORT,
        MULTI_PORT
    }

    public enum MemoryPortRole {
        FETCH,
        DATA,
        OTHER
    }

    private String schemaVersion;
    private String profileId;
    private String displayName;

    private int coreCount;
    private int xlen;

    private Endianness endianness;

    private String abi;

    private IsaProfile isa;

    private List<PhysicalMemory> physicalMemories;

    private Resources resources;

    public String getSchemaVersion() {
        return schemaVersion;
    }

    public String getProfileId() {
        return profileId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public int getCoreCount() {
        return coreCount;
    }

    public int getXlen() {
        return xlen;
    }

    public Endianness getEndianness() {
        return endianness;
    }

    public String getAbi() {
        return abi;
    }

    public IsaProfile getIsa() {
        return isa;
    }

    public List<PhysicalMemory> getPhysicalMemories() {

        if (physicalMemories == null) {
            return List.of();
        }

        return Collections.unmodifiableList(
                physicalMemories);
    }

    public Resources getResources() {
        return resources;
    }

    /**
     * Obtiene una memoria física a partir de su identificador.
     *
     * @param id identificador de la memoria física
     * @return memoria encontrada o {@code null} si no existe
     */
    public PhysicalMemory getPhysicalMemory(
            String id) {

        if (id == null) {
            return null;
        }

        return getPhysicalMemories()
                .stream()
                .filter(memory ->
                        id.equalsIgnoreCase(
                                memory.getId()))
                .findFirst()
                .orElse(null);
    }

    // =========================================================
    // PERFIL ISA
    // =========================================================

    public static final class IsaProfile {

        private String description;
        private String gccMarch;
        private List<String> extensions;

        public String getDescription() {
            return description;
        }

        public String getGccMarch() {
            return gccMarch;
        }

        public List<String> getExtensions() {

            if (extensions == null) {
                return List.of();
            }

            return Collections.unmodifiableList(
                    extensions);
        }
    }

    // =========================================================
    // MEMORIA FÍSICA
    // =========================================================

    public static final class PhysicalMemory {

        private String id;

        private long capacityBytes;

        private MemoryOrganization organization;

        private List<MemoryPort> ports;

        public String getId() {
            return id;
        }

        public long getCapacityBytes() {
            return capacityBytes;
        }

        public MemoryOrganization getOrganization() {
            return organization;
        }

        public List<MemoryPort> getPorts() {

            if (ports == null) {
                return List.of();
            }

            return Collections.unmodifiableList(
                    ports);
        }
    }

    public static final class MemoryPort {

        private String name;

        private MemoryPortRole role;

        public String getName() {
            return name;
        }

        public MemoryPortRole getRole() {
            return role;
        }
    }

    // =========================================================
    // UBICACIÓN DE RECURSOS
    // =========================================================

    public static final class Resources {

        private String instructions;
        private String csrs;
        private String memory;
        private String functions;
        private String libraries;

        public String getInstructions() {
            return instructions;
        }

        public String getCsrs() {
            return csrs;
        }

        public String getMemory() {
            return memory;
        }

        public String getFunctions() {
            return functions;
        }

        public String getLibraries() {
            return libraries;
        }
    }
}