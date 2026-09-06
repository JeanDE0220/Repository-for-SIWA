/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import cr.ac.tec.siwa.eclipse.model.SiwaCSR;
import cr.ac.tec.siwa.eclipse.model.SiwaFunction;
import cr.ac.tec.siwa.eclipse.model.SiwaInstruction;
import cr.ac.tec.siwa.eclipse.model.SiwaLibrary;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion;

/**
 * Central representation of the SIWA architecture.
 *
 * Architectural information is loaded from the
 * JSON configuration files contained in resources/siwa.
 */
public final class SiwaArchitecture {

    private static final SiwaArchitecture INSTANCE =
            new SiwaArchitecture();

    private final List<SiwaInstruction> instructions;
    private final List<SiwaCSR> csrs;
    private final List<SiwaMemoryRegion> memoryRegions;
    private final List<SiwaFunction> functions;
    private final List<SiwaLibrary> libraries;

    /**
     * Creates and loads the central SIWA architecture model.
     */
    private SiwaArchitecture() {

        instructions = new ArrayList<>();
        csrs = new ArrayList<>();
        memoryRegions = new ArrayList<>();
        functions = new ArrayList<>();
        libraries = new ArrayList<>();

        loadConfiguration();
    }

    /**
     * Loads the complete SIWA architecture from JSON resources.
     */
    private void loadConfiguration() {

        memoryRegions.addAll(
                SiwaConfigurationLoader
                        .loadMemoryRegions());

        csrs.addAll(
                SiwaConfigurationLoader
                        .loadCSRs());

        instructions.addAll(
                SiwaConfigurationLoader
                        .loadInstructions());

        functions.addAll(
                SiwaConfigurationLoader
                        .loadFunctions());

        libraries.addAll(
                SiwaConfigurationLoader
                        .loadLibraries());
    }

    public static SiwaArchitecture getInstance() {

        return INSTANCE;
    }

    // =========================================================
    // MEMORY
    // =========================================================

    public SiwaMemoryRegion getMemoryRegion(
            long address) {

        return memoryRegions.stream()
                .filter(region ->
                        region.contains(address))
                .findFirst()
                .orElse(null);
    }

    // =========================================================
    // CSR
    // =========================================================

    public SiwaCSR getCSRByAddress(
            int address) {

        return csrs.stream()
                .filter(csr ->
                        csr.getAddress() == address)
                .findFirst()
                .orElse(null);
    }

    public SiwaCSR getCSRByName(
            String name) {

        if (name == null) {
            return null;
        }

        return csrs.stream()
                .filter(csr ->
                        csr.getName()
                                .equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);
    }

    // =========================================================
    // INSTRUCTIONS
    // =========================================================

    public SiwaInstruction getInstructionByName(
            String name) {

        if (name == null) {
            return null;
        }

        return instructions.stream()
                .filter(instruction ->
                        instruction.getName()
                                .equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);
    }

    // =========================================================
    // FUNCTIONS
    // =========================================================

    public SiwaFunction getFunctionByName(
            String name) {

        if (name == null) {
            return null;
        }

        return functions.stream()
                .filter(function ->
                        function.getName()
                                .equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);
    }

    // =========================================================
    // LIBRARIES
    // =========================================================

    public SiwaLibrary getLibraryByName(
            String name) {

        if (name == null) {
            return null;
        }

        return libraries.stream()
                .filter(library ->
                        library.getName()
                                .equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);
    }

    // =========================================================
    // GETTERS
    // =========================================================

    public List<SiwaInstruction> getInstructions() {

        return Collections.unmodifiableList(
                instructions);
    }

    public List<SiwaCSR> getCSRs() {

        return Collections.unmodifiableList(
                csrs);
    }

    public List<SiwaMemoryRegion> getMemoryRegions() {

        return Collections.unmodifiableList(
                memoryRegions);
    }

    public List<SiwaFunction> getFunctions() {

        return Collections.unmodifiableList(
                functions);
    }

    public List<SiwaLibrary> getLibraries() {

        return Collections.unmodifiableList(
                libraries);
    }
}