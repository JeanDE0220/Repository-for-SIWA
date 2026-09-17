/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import cr.ac.tec.siwa.eclipse.model.SiwaArchitectureProfile;
import cr.ac.tec.siwa.eclipse.model.SiwaCSR;
import cr.ac.tec.siwa.eclipse.model.SiwaFunction;
import cr.ac.tec.siwa.eclipse.model.SiwaInstruction;
import cr.ac.tec.siwa.eclipse.model.SiwaLibrary;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion;

/**
 * Central representation of the SIWA architecture.
 *
 * Stage 19.5-A:
 *
 * Architectural data is no longer hardcoded in this class.
 *
 * The central profile is loaded from:
 *
 * resources/siwa/architecture.json
 *
 * That profile references the remaining JSON resources.
 */
public final class SiwaArchitecture {

    private static final String PROFILE_RESOURCE =
            "resources/siwa/architecture.json";

    private static final Gson GSON =
            new Gson();

    private static final SiwaArchitecture INSTANCE =
            new SiwaArchitecture();

    private final SiwaArchitectureProfile profile;

    private final List<SiwaInstruction> instructions;

    /**
     * Contains CURRENT, LEGACY and NOT_IMPLEMENTED
     * CSR metadata.
     */
    private final List<SiwaCSR> allCsrs;

    private final List<SiwaMemoryRegion> memoryRegions;

    /**
     * Base compatibility registries.
     *
     * They are intentionally empty for the current
     * verified SIWA baseline.
     *
     * Project-specific compatibility remains stored
     * independently through SiwaCompatibilityStore.
     */
    private final List<SiwaFunction> functions;

    private final List<SiwaLibrary> libraries;

    /**
     * Loads the complete central SIWA architectural
     * configuration.
     */
    private SiwaArchitecture() {

        profile =
                loadProfile();

        instructions =
                loadInstructions(
                        profile
                                .getResources()
                                .getInstructions());

        allCsrs =
                loadCsrs(
                        profile
                                .getResources()
                                .getCsrs());

        memoryRegions =
                loadMemoryRegions(
                        profile
                                .getResources()
                                .getMemory());

        /*
         * The verified SIWA baseline currently does not
         * define an official HAL, SDK, C function registry
         * or library compatibility registry.
         *
         * The base registries therefore remain empty.
         */
        functions =
                new ArrayList<>();

        libraries =
                new ArrayList<>();

        /*
         * Validate that the corresponding JSON resources
         * are also empty so the Java model cannot silently
         * diverge from the verified baseline.
         */
        validateEmptyRegistry(
                profile
                        .getResources()
                        .getFunctions(),
                "functions");

        validateEmptyRegistry(
                profile
                        .getResources()
                        .getLibraries(),
                "libraries");

        validateModel();
    }

    /**
     * Returns the shared SIWA architecture instance.
     */
    public static SiwaArchitecture getInstance() {

        return INSTANCE;
    }

    // =========================================================
    // PROFILE
    // =========================================================

    /**
     * Returns the global SIWA architecture profile.
     */
    public SiwaArchitectureProfile getProfile() {

        return profile;
    }

    /**
     * Loads the central architecture profile.
     */
    private static SiwaArchitectureProfile
            loadProfile() {

        JsonElement root =
                loadJsonResource(
                        PROFILE_RESOURCE);

        SiwaArchitectureProfile loadedProfile =
                GSON.fromJson(
                        root,
                        SiwaArchitectureProfile.class);

        if (loadedProfile == null) {

            throw new IllegalStateException(
                    "Unable to parse SIWA architecture profile.");
        }

        if (loadedProfile.getResources() == null) {

            throw new IllegalStateException(
                    "SIWA architecture profile does not "
                            + "define its resource files.");
        }

        return loadedProfile;
    }

    // =========================================================
    // INSTRUCTIONS
    // =========================================================

    /**
     * Loads the hardware instruction set from JSON.
     */
    private static List<SiwaInstruction>
            loadInstructions(
                    String resourcePath) {

        JsonArray array =
                getNamedArray(
                        loadJsonResource(
                                resourcePath),
                        "instructions");

        List<SiwaInstruction> result =
                new ArrayList<>();

        for (JsonElement element : array) {

            String name;
            String description;

            /*
             * Support the original simple format:
             *
             * [
             *   "LUI",
             *   "AUIPC"
             * ]
             *
             * and the richer object format:
             *
             * {
             *   "name": "LUI",
             *   "description": "..."
             * }
             */
            if (element.isJsonPrimitive()) {

                name =
                        element.getAsString();

                description =
                        "Supported by SIWA";

            } else {

                JsonObject object =
                        element.getAsJsonObject();

                name =
                        getRequiredString(
                                object,
                                "name");

                description =
                        getOptionalString(
                                object,
                                "description");

                if (description == null
                        || description.isBlank()) {

                    description =
                            "Supported by SIWA";
                }
            }

            result.add(
                    new SiwaInstruction(
                            name,
                            description));
        }

        return result;
    }

    /**
     * Finds a hardware instruction by mnemonic.
     */
    public SiwaInstruction getInstructionByName(
            String name) {

        if (name == null
                || name.isBlank()) {

            return null;
        }

        return instructions
                .stream()
                .filter(instruction ->
                        instruction
                                .getName()
                                .equalsIgnoreCase(
                                        name))
                .findFirst()
                .orElse(null);
    }

    /**
     * Returns the verified SIWA hardware instruction set.
     */
    public List<SiwaInstruction>
            getInstructions() {

        return Collections.unmodifiableList(
                instructions);
    }

    // =========================================================
    // CSR
    // =========================================================

    /**
     * Loads complete CSR metadata from JSON.
     *
     * The resulting list includes:
     *
     * CURRENT
     * LEGACY
     * NOT_IMPLEMENTED
     *
     * entries.
     */
    private static List<SiwaCSR> loadCsrs(
            String resourcePath) {

        JsonArray array =
                getNamedArray(
                        loadJsonResource(
                                resourcePath),
                        "csrs");

        List<SiwaCSR> result =
                new ArrayList<>();

        for (JsonElement element : array) {

            JsonObject object =
                    element.getAsJsonObject();

            String name =
                    getRequiredString(
                            object,
                            "name");

            int architecturalAddress =
                    getRequiredInt(
                            object,
                            "architecturalAddress");

            Integer internalIndex =
                    getOptionalInt(
                            object,
                            "internalIndex");

            int width =
                    getRequiredInt(
                            object,
                            "width");

            String reset =
                    getOptionalString(
                            object,
                            "reset");

            SiwaCSR.Status status =
                    getRequiredEnum(
                            object,
                            "status",
                            SiwaCSR.Status.class);

            SiwaCSR.Access access =
                    getRequiredEnum(
                            object,
                            "access",
                            SiwaCSR.Access.class);

            String readOnlyMask =
                    getOptionalString(
                            object,
                            "readOnlyMask");

            Integer alignment =
                    getOptionalInt(
                            object,
                            "alignment");

            SiwaCSR.Source source =
                    getRequiredEnum(
                            object,
                            "source",
                            SiwaCSR.Source.class);

            String description =
                    getOptionalString(
                            object,
                            "description");

            result.add(
                    new SiwaCSR(
                            name,
                            architecturalAddress,
                            internalIndex,
                            width,
                            reset,
                            status,
                            access,
                            readOnlyMask,
                            alignment,
                            source,
                            description));
        }

        return result;
    }

    /**
     * Compatibility getter used by existing plugin
     * consumers.
     *
     * CURRENT and LEGACY CSR are returned.
     *
     * NOT_IMPLEMENTED metadata is intentionally excluded
     * so existing validators do not accidentally consider
     * removed CSR to be supported before Stage 19.5-B.
     */
    public List<SiwaCSR> getCSRs() {

        return allCsrs
                .stream()
                .filter(
                        SiwaCSR::isImplemented)
                .toList();
    }

    /**
     * Returns complete CSR metadata including
     * NOT_IMPLEMENTED entries.
     *
     * Stage 19.5-B will use this information to apply
     * CURRENT / LEGACY / NOT_IMPLEMENTED validation rules.
     */
    public List<SiwaCSR> getAllCSRs() {

        return Collections.unmodifiableList(
                allCsrs);
    }

    /**
     * Compatibility lookup.
     *
     * Only CURRENT and LEGACY CSR are returned.
     */
    public SiwaCSR getCSRByAddress(
            int address) {

        return getCSRs()
                .stream()
                .filter(csr ->
                        csr.getArchitecturalAddress()
                                == address)
                .findFirst()
                .orElse(null);
    }

    /**
     * Compatibility lookup.
     *
     * Only CURRENT and LEGACY CSR are returned.
     */
    public SiwaCSR getCSRByName(
            String name) {

        if (name == null
                || name.isBlank()) {

            return null;
        }

        return getCSRs()
                .stream()
                .filter(csr ->
                        csr.getName()
                                .equalsIgnoreCase(
                                        name))
                .findFirst()
                .orElse(null);
    }

    /**
     * Returns CSR metadata regardless of its support
     * status.
     */
    public SiwaCSR getCSRMetadataByAddress(
            int address) {

        return allCsrs
                .stream()
                .filter(csr ->
                        csr.getArchitecturalAddress()
                                == address)
                .findFirst()
                .orElse(null);
    }

    /**
     * Returns CSR metadata regardless of its support
     * status.
     */
    public SiwaCSR getCSRMetadataByName(
            String name) {

        if (name == null
                || name.isBlank()) {

            return null;
        }

        return allCsrs
                .stream()
                .filter(csr ->
                        csr.getName()
                                .equalsIgnoreCase(
                                        name))
                .findFirst()
                .orElse(null);
    }

    // =========================================================
    // MEMORY
    // =========================================================

    /**
     * Loads the architectural memory regions.
     */
    private static List<SiwaMemoryRegion>
            loadMemoryRegions(
                    String resourcePath) {

        JsonArray array =
                getNamedArray(
                        loadJsonResource(
                                resourcePath),
                        "regions");

        List<SiwaMemoryRegion> result =
                new ArrayList<>();

        for (JsonElement element : array) {

            JsonObject object =
                    element.getAsJsonObject();

            String name =
                    getRequiredString(
                            object,
                            "name");

            long start =
                    getRequiredLong(
                            object,
                            "start");

            long declaredEnd =
                    getRequiredLong(
                            object,
                            "declaredEnd");

            SiwaMemoryRegion.RegionType type =
                    getRequiredEnum(
                            object,
                            "type",
                            SiwaMemoryRegion
                                    .RegionType.class);

            String description =
                    getOptionalString(
                            object,
                            "description");

            boolean routingWindow =
                    getOptionalBoolean(
                            object,
                            "routingWindow",
                            false);

            Long routingWindowSizeBytes =
                    getOptionalLong(
                            object,
                            "routingWindowSizeBytes");

            Long physicalCapacityBytes =
                    getOptionalLong(
                            object,
                            "physicalCapacityBytes");

            String backingMemoryId =
                    getOptionalString(
                            object,
                            "backingMemoryId");

            boolean readable =
                    getOptionalBoolean(
                            object,
                            "readable",
                            false);

            boolean writable =
                    getOptionalBoolean(
                            object,
                            "writable",
                            false);

            boolean executable =
                    getOptionalBoolean(
                            object,
                            "executable",
                            false);

            List<SiwaMemoryRegion.AccessWidth>
                    accessWidths =
                            loadAccessWidths(
                                    object);

            SiwaMemoryRegion.AlignmentPolicy
                    alignmentPolicy =
                            getRequiredEnum(
                                    object,
                                    "alignmentPolicy",
                                    SiwaMemoryRegion
                                            .AlignmentPolicy.class);

            String busEndpoint =
                    getOptionalString(
                            object,
                            "busEndpoint");

            List<SiwaMemoryRegion.KnownIssue>
                    knownIssues =
                            loadKnownIssues(
                                    object);

            List<SiwaMemoryRegion.SpecialAccessSemantic>
                    specialAccessSemantics =
                            loadSpecialAccessSemantics(
                                    object);

            result.add(
                    new SiwaMemoryRegion(
                            name,
                            start,
                            declaredEnd,
                            type,
                            description,
                            routingWindow,
                            routingWindowSizeBytes,
                            physicalCapacityBytes,
                            backingMemoryId,
                            readable,
                            writable,
                            executable,
                            accessWidths,
                            alignmentPolicy,
                            busEndpoint,
                            knownIssues,
                            specialAccessSemantics));
        }

        return result;
    }

    /**
     * Loads the supported access widths for one
     * memory region.
     */
    private static List<SiwaMemoryRegion.AccessWidth>
            loadAccessWidths(
                    JsonObject object) {

        JsonArray array =
                getOptionalArray(
                        object,
                        "accessWidths");

        if (array == null) {

            return List.of();
        }

        List<SiwaMemoryRegion.AccessWidth> result =
                new ArrayList<>();

        for (JsonElement element : array) {

            result.add(
                    SiwaMemoryRegion
                            .AccessWidth
                            .valueOf(
                                    element
                                            .getAsString()));
        }

        return result;
    }

    /**
     * Loads known RTL/design issues associated with
     * a memory region.
     */
    private static List<SiwaMemoryRegion.KnownIssue>
            loadKnownIssues(
                    JsonObject object) {

        JsonArray array =
                getOptionalArray(
                        object,
                        "knownIssues");

        if (array == null) {

            return List.of();
        }

        List<SiwaMemoryRegion.KnownIssue> result =
                new ArrayList<>();

        for (JsonElement element : array) {

            JsonObject issue =
                    element.getAsJsonObject();

            result.add(
                    new SiwaMemoryRegion.KnownIssue(
                            getRequiredString(
                                    issue,
                                    "id"),
                            getRequiredEnum(
                                    issue,
                                    "status",
                                    SiwaMemoryRegion
                                            .IssueStatus.class),
                            getOptionalString(
                                    issue,
                                    "description")));
        }

        return result;
    }

    /**
     * Loads endpoint-specific access semantics.
     *
     * Stage 19.5-C will make MemoryValidator consume
     * this information.
     */
    private static List<
            SiwaMemoryRegion.SpecialAccessSemantic>
            loadSpecialAccessSemantics(
                    JsonObject object) {

        JsonArray array =
                getOptionalArray(
                        object,
                        "specialAccessSemantics");

        if (array == null) {

            return List.of();
        }

        List<SiwaMemoryRegion.SpecialAccessSemantic>
                result =
                        new ArrayList<>();

        for (JsonElement element : array) {

            JsonObject semantic =
                    element.getAsJsonObject();

            result.add(
                    new SiwaMemoryRegion
                            .SpecialAccessSemantic(
                                    getRequiredEnum(
                                            semantic,
                                            "operation",
                                            SiwaMemoryRegion
                                                    .Operation.class),
                                    getRequiredEnum(
                                            semantic,
                                            "accessWidth",
                                            SiwaMemoryRegion
                                                    .AccessWidth.class),
                                    getRequiredString(
                                            semantic,
                                            "semantic"),
                                    getRequiredEnum(
                                            semantic,
                                            "risk",
                                            SiwaMemoryRegion
                                                    .AccessRisk.class)));
        }

        return result;
    }

    /**
     * Returns the architectural region containing
     * the supplied address.
     */
    public SiwaMemoryRegion getMemoryRegion(
            long address) {

        return memoryRegions
                .stream()
                .filter(region ->
                        region.contains(
                                address))
                .findFirst()
                .orElse(null);
    }

    /**
     * Returns every architecture memory region.
     */
    public List<SiwaMemoryRegion>
            getMemoryRegions() {

        return Collections.unmodifiableList(
                memoryRegions);
    }

    // =========================================================
    // COMPATIBILITY BASE REGISTRIES
    // =========================================================

    /**
     * Returns the base SIWA function compatibility
     * registry.
     *
     * The current verified baseline intentionally keeps
     * this list empty because no official SIWA HAL/SDK
     * function registry has been confirmed.
     */
    public List<SiwaFunction> getFunctions() {

        return Collections.unmodifiableList(
                functions);
    }

    /**
     * Returns the base SIWA library compatibility
     * registry.
     *
     * The current verified baseline intentionally keeps
     * this list empty.
     */
    public List<SiwaLibrary> getLibraries() {

        return Collections.unmodifiableList(
                libraries);
    }

    /**
     * Finds a function in the BASE SIWA compatibility
     * registry.
     *
     * This method is preserved because existing plugin
     * components such as SiwaCompatibilityService use it.
     *
     * Project-specific functions are not searched here.
     * They remain the responsibility of
     * SiwaCompatibilityStore.
     */
    public SiwaFunction getFunctionByName(
            String name) {

        if (name == null
                || name.isBlank()) {

            return null;
        }

        return functions
                .stream()
                .filter(function ->
                        function
                                .getName()
                                .equalsIgnoreCase(
                                        name))
                .findFirst()
                .orElse(null);
    }

    /**
     * Finds a library in the BASE SIWA compatibility
     * registry.
     *
     * This method is preserved because existing plugin
     * components such as SiwaCompatibilityService use it.
     *
     * Project-specific libraries are not searched here.
     * They remain the responsibility of
     * SiwaCompatibilityStore.
     */
    public SiwaLibrary getLibraryByName(
            String name) {

        if (name == null
                || name.isBlank()) {

            return null;
        }

        return libraries
                .stream()
                .filter(library ->
                        library
                                .getName()
                                .equalsIgnoreCase(
                                        name))
                .findFirst()
                .orElse(null);
    }

    /**
     * Verifies that a baseline compatibility registry
     * is empty.
     */
    private static void validateEmptyRegistry(
            String resourcePath,
            String memberName) {

        JsonArray array =
                getNamedArray(
                        loadJsonResource(
                                resourcePath),
                        memberName);

        if (!array.isEmpty()) {

            throw new IllegalStateException(
                    "The verified SIWA baseline requires "
                            + resourcePath
                            + " to contain an empty base registry.");
        }
    }

    // =========================================================
    // MODEL VALIDATION
    // =========================================================

    /**
     * Performs consistency checks on the architecture
     * loaded from the JSON resources.
     *
     * These checks do not modify the architecture.
     */
    private void validateModel() {

        if (profile.getCoreCount() != 1) {

            throw new IllegalStateException(
                    "Current SIWA profile must define one core.");
        }

        if (profile.getXlen() != 32) {

            throw new IllegalStateException(
                    "Current SIWA profile must define XLEN=32.");
        }

        if (profile.getEndianness()
                != SiwaArchitectureProfile
                        .Endianness
                        .LITTLE) {

            throw new IllegalStateException(
                    "Current SIWA profile must be little-endian.");
        }

        if (!"ILP32".equalsIgnoreCase(
                profile.getAbi())) {

            throw new IllegalStateException(
                    "Current SIWA profile must use ILP32.");
        }

        /*
         * Current verified public hardware instruction
         * set.
         */
        if (instructions.size() != 47) {

            throw new IllegalStateException(
                    "SIWA instruction resource must contain "
                            + "exactly 47 hardware instructions. "
                            + "Found: "
                            + instructions.size());
        }

        /*
         * Current metadata model:
         *
         * 14 CURRENT
         *  3 LEGACY
         *  4 NOT_IMPLEMENTED
         *
         * Total = 21
         */
        if (allCsrs.size() != 21) {

            throw new IllegalStateException(
                    "SIWA CSR metadata must contain "
                            + "21 entries. Found: "
                            + allCsrs.size());
        }

        validateInstructionNames();

        validateCsrAddresses();

        validateMemoryRegions();
    }

    /**
     * Prevents duplicated instruction names in the
     * central architecture resource.
     */
    private void validateInstructionNames() {

        Set<String> names =
                new HashSet<>();

        for (SiwaInstruction instruction
                : instructions) {

            String normalized =
                    instruction
                            .getName()
                            .toUpperCase();

            if (!names.add(
                    normalized)) {

                throw new IllegalStateException(
                        "Duplicate SIWA instruction: "
                                + instruction.getName());
            }
        }
    }

    /**
     * Prevents duplicated architectural CSR addresses.
     */
    private void validateCsrAddresses() {

        Set<Integer> addresses =
                new HashSet<>();

        for (SiwaCSR csr : allCsrs) {

            if (!addresses.add(
                    csr.getArchitecturalAddress())) {

                throw new IllegalStateException(
                        "Duplicate SIWA CSR address: 0x"
                                + Integer.toHexString(
                                        csr.getArchitecturalAddress()));
            }
        }
    }

    /**
     * Checks ordering and overlap of memory regions.
     *
     * It intentionally does not attempt to "fix"
     * known RTL issues such as DATA_UPPER_LIMIT.
     */
    private void validateMemoryRegions() {

        long previousEnd =
                -1L;

        for (SiwaMemoryRegion region
                : memoryRegions) {

            if (region.getStartAddress()
                    > region.getDeclaredEnd()) {

                throw new IllegalStateException(
                        "Invalid SIWA memory region: "
                                + region.getName());
            }

            if (previousEnd >= 0
                    && region.getStartAddress()
                    <= previousEnd) {

                throw new IllegalStateException(
                        "Overlapping SIWA memory regions near: "
                                + region.getName());
            }

            previousEnd =
                    region.getDeclaredEnd();
        }
    }

    // =========================================================
    // JSON UTILITIES
    // =========================================================

    /**
     * Loads a JSON resource bundled with the plugin.
     */
    private static JsonElement loadJsonResource(
            String resourcePath) {

        if (resourcePath == null
                || resourcePath.isBlank()) {

            throw new IllegalStateException(
                    "SIWA resource path is missing.");
        }

        String normalizedPath =
                resourcePath.startsWith("/")
                        ? resourcePath
                        : "/" + resourcePath;

        try (
            InputStream input =
                    SiwaArchitecture.class
                            .getResourceAsStream(
                                    normalizedPath)
        ) {

            if (input == null) {

                throw new IllegalStateException(
                        "Unable to find SIWA resource: "
                                + resourcePath);
            }

            try (
                InputStreamReader reader =
                        new InputStreamReader(
                                input,
                                StandardCharsets.UTF_8)
            ) {

                return JsonParser.parseReader(
                        reader);
            }

        } catch (IOException exception) {

            throw new IllegalStateException(
                    "Unable to read SIWA resource: "
                            + resourcePath,
                    exception);
        }
    }

    /**
     * Supports both:
     *
     * { "items": [...] }
     *
     * and:
     *
     * [...]
     *
     * This keeps the loader tolerant of the simple
     * resource format used in previous plugin stages.
     */
    private static JsonArray getNamedArray(
            JsonElement root,
            String memberName) {

        if (root == null
                || root.isJsonNull()) {

            throw new IllegalStateException(
                    "Empty SIWA JSON resource.");
        }

        if (root.isJsonArray()) {

            return root.getAsJsonArray();
        }

        if (!root.isJsonObject()) {

            throw new IllegalStateException(
                    "Invalid SIWA JSON root.");
        }

        JsonObject object =
                root.getAsJsonObject();

        JsonElement member =
                object.get(
                        memberName);

        if (member == null
                || !member.isJsonArray()) {

            throw new IllegalStateException(
                    "SIWA JSON resource does not contain "
                            + "array '"
                            + memberName
                            + "'.");
        }

        return member.getAsJsonArray();
    }

    /**
     * Returns an optional JSON array.
     */
    private static JsonArray getOptionalArray(
            JsonObject object,
            String name) {

        JsonElement element =
                object.get(
                        name);

        if (element == null
                || element.isJsonNull()) {

            return null;
        }

        if (!element.isJsonArray()) {

            throw new IllegalStateException(
                    "Expected JSON array: "
                            + name);
        }

        return element.getAsJsonArray();
    }

    /**
     * Returns a required string property.
     */
    private static String getRequiredString(
            JsonObject object,
            String name) {

        String result =
                getOptionalString(
                        object,
                        name);

        if (result == null
                || result.isBlank()) {

            throw new IllegalStateException(
                    "Missing required JSON value: "
                            + name);
        }

        return result;
    }

    /**
     * Returns an optional string property.
     */
    private static String getOptionalString(
            JsonObject object,
            String name) {

        JsonElement element =
                object.get(
                        name);

        if (element == null
                || element.isJsonNull()) {

            return null;
        }

        return element.getAsString();
    }

    /**
     * Returns a required integer.
     *
     * Decimal and hexadecimal strings are supported.
     */
    private static int getRequiredInt(
            JsonObject object,
            String name) {

        JsonElement element =
                object.get(
                        name);

        if (element == null
                || element.isJsonNull()) {

            throw new IllegalStateException(
                    "Missing required integer: "
                            + name);
        }

        return parseInteger(
                element);
    }

    /**
     * Returns an optional integer.
     */
    private static Integer getOptionalInt(
            JsonObject object,
            String name) {

        JsonElement element =
                object.get(
                        name);

        if (element == null
                || element.isJsonNull()) {

            return null;
        }

        return parseInteger(
                element);
    }

    /**
     * Returns a required long.
     */
    private static long getRequiredLong(
            JsonObject object,
            String name) {

        JsonElement element =
                object.get(
                        name);

        if (element == null
                || element.isJsonNull()) {

            throw new IllegalStateException(
                    "Missing required long value: "
                            + name);
        }

        return parseLong(
                element);
    }

    /**
     * Returns an optional long.
     */
    private static Long getOptionalLong(
            JsonObject object,
            String name) {

        JsonElement element =
                object.get(
                        name);

        if (element == null
                || element.isJsonNull()) {

            return null;
        }

        return parseLong(
                element);
    }

    /**
     * Returns an optional boolean.
     */
    private static boolean getOptionalBoolean(
            JsonObject object,
            String name,
            boolean defaultValue) {

        JsonElement element =
                object.get(
                        name);

        if (element == null
                || element.isJsonNull()) {

            return defaultValue;
        }

        return element.getAsBoolean();
    }

    /**
     * Parses decimal or 0x-prefixed integer values.
     */
    private static int parseInteger(
            JsonElement element) {

        String text =
                element
                        .getAsString()
                        .trim();

        if (text.startsWith("0x")
                || text.startsWith("0X")) {

            return (int)
                    Long.parseUnsignedLong(
                            text.substring(2),
                            16);
        }

        return Integer.parseInt(
                text);
    }

    /**
     * Parses decimal or 0x-prefixed long values.
     */
    private static long parseLong(
            JsonElement element) {

        String text =
                element
                        .getAsString()
                        .trim();

        if (text.startsWith("0x")
                || text.startsWith("0X")) {

            return Long.parseUnsignedLong(
                    text.substring(2),
                    16);
        }

        return Long.parseLong(
                text);
    }

    /**
     * Loads a required enum property.
     */
    private static <E extends Enum<E>> E
            getRequiredEnum(
                    JsonObject object,
                    String name,
                    Class<E> enumType) {

        String value =
                getRequiredString(
                        object,
                        name);

        try {

            return Enum.valueOf(
                    enumType,
                    value);

        } catch (IllegalArgumentException exception) {

            throw new IllegalStateException(
                    "Invalid "
                            + enumType.getSimpleName()
                            + " value '"
                            + value
                            + "' for JSON property "
                            + name
                            + ".",
                    exception);
        }
    }
}