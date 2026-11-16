/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Representación central de la arquitectura SIWA.
 *
 * <p>Los datos arquitectónicos no se encuentran codificados directamente
 * en esta clase. El perfil principal se carga desde
 * {@code resources/siwa/architecture.json}, y dicho perfil referencia
 * los demás recursos JSON que describen instrucciones, CSR, memoria
 * y registros base de compatibilidad.
 *
 * <p>La clase mantiene una única instancia compartida y valida la
 * coherencia del modelo cargado antes de exponerlo al resto del complemento.
 */
public final class SiwaArchitecture {

    /**
     * Recurso principal que describe el perfil arquitectónico SIWA
     * y referencia los demás archivos JSON.
     */
    private static final String PROFILE_RESOURCE =
            "resources/siwa/architecture.json";

    /**
     * Instancia de Gson utilizada para deserializar el perfil central.
     */
    private static final Gson GSON =
            new Gson();

    /**
     * Instancia única y compartida de la arquitectura SIWA.
     */
    private static final SiwaArchitecture INSTANCE =
            new SiwaArchitecture();

    /**
     * Perfil arquitectónico global cargado desde el recurso central.
     */
    private final SiwaArchitectureProfile profile;

    /**
     * Instrucciones de hardware verificadas para la configuración SIWA.
     */
    private final List<SiwaInstruction> instructions;

    /**
     * Contiene los metadatos de CSR con estado
     * {@code CURRENT}, {@code LEGACY} y {@code NOT_IMPLEMENTED}.
     */
    private final List<SiwaCSR> allCsrs;

    /**
     * Regiones de memoria definidas por el perfil arquitectónico.
     */
    private final List<SiwaMemoryRegion> memoryRegions;

    /**
     * Registro base de funciones compatibles.
     *
     * <p>Se mantiene intencionalmente vacío para la configuración
     * verificada actual de SIWA. La compatibilidad específica de cada
     * proyecto se almacena de manera independiente.
     */
    private final List<SiwaFunction> functions;

    /**
     * Registro base de bibliotecas compatibles.
     *
     * <p>Se mantiene intencionalmente vacío para la configuración
     * verificada actual de SIWA. La compatibilidad específica de cada
     * proyecto se almacena de manera independiente.
     */
    private final List<SiwaLibrary> libraries;

    /**
     * Carga la configuración arquitectónica central completa de SIWA.
     *
     * <p>Inicializa el perfil, las instrucciones, los CSR, las regiones
     * de memoria y los registros base de compatibilidad. Finalmente
     * valida que el modelo resultante sea coherente.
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
         * La configuración verificada actual de SIWA no define
         * un HAL, SDK, registro oficial de funciones C ni un
         * registro base de compatibilidad de bibliotecas.
         *
         * Por esa razón, los registros base permanecen vacíos.
         */
        functions =
                new ArrayList<>();

        libraries =
                new ArrayList<>();

        /*
         * Verificar que los recursos JSON correspondientes también
         * permanezcan vacíos para impedir que el modelo Java se
         * desvíe silenciosamente de la configuración verificada.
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
     * Obtiene la instancia compartida de la arquitectura SIWA.
     *
     * @return instancia única de {@code SiwaArchitecture}
     */
    public static SiwaArchitecture getInstance() {

        return INSTANCE;
    }

    // =========================================================
    // PERFIL
    // =========================================================

    /**
     * Obtiene el perfil arquitectónico global de SIWA.
     *
     * @return perfil cargado desde el recurso central
     */
    public SiwaArchitectureProfile getProfile() {

        return profile;
    }

    /**
     * Carga el perfil arquitectónico central de SIWA.
     *
     * @return perfil deserializado desde el recurso principal
     * @throws IllegalStateException si el recurso no puede interpretarse
     *         o no define los archivos de recursos requeridos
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
    // INSTRUCCIONES
    // =========================================================

    /**
     * Carga desde JSON el conjunto de instrucciones de hardware de SIWA.
     *
     * <p>El cargador admite tanto el formato simple basado en cadenas
     * como el formato enriquecido basado en objetos con descripción.
     *
     * @param resourcePath ruta del recurso JSON de instrucciones
     * @return lista de instrucciones cargadas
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
             * Admitir tanto el formato simple original:
             *
             * [
             *   "LUI",
             *   "AUIPC"
             * ]
             *
             * como el formato enriquecido basado en objetos:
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
     * Busca una instrucción de hardware por su mnemónico.
     *
     * @param name nombre de la instrucción
     * @return instrucción encontrada o {@code null} si no existe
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
     * Obtiene el conjunto verificado de instrucciones de hardware SIWA.
     *
     * @return vista no modificable de las instrucciones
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
     * Carga desde JSON los metadatos completos de CSR.
     *
     * <p>La lista resultante incluye entradas con estado
     * {@code CURRENT}, {@code LEGACY} y {@code NOT_IMPLEMENTED}.
     *
     * @param resourcePath ruta del recurso JSON de CSR
     * @return lista completa de metadatos CSR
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
     * Obtiene los CSR implementados utilizados por los consumidores
     * existentes del complemento.
     *
     * <p>Se devuelven los CSR con estado {@code CURRENT} y
     * {@code LEGACY}. Los metadatos {@code NOT_IMPLEMENTED} se excluyen
     * intencionalmente para que los validadores no los consideren
     * soportados.
     *
     * @return lista de CSR implementados
     */
    public List<SiwaCSR> getCSRs() {

        return allCsrs
                .stream()
                .filter(
                        SiwaCSR::isImplemented)
                .toList();
    }

    /**
     * Obtiene los metadatos completos de CSR, incluyendo las entradas
     * con estado {@code NOT_IMPLEMENTED}.
     *
     * @return vista no modificable de todos los metadatos CSR
     */
    public List<SiwaCSR> getAllCSRs() {

        return Collections.unmodifiableList(
                allCsrs);
    }

    /**
     * Busca un CSR implementado por dirección arquitectónica.
     *
     * <p>La búsqueda considera únicamente CSR {@code CURRENT}
     * y {@code LEGACY}.
     *
     * @param address dirección arquitectónica
     * @return CSR encontrado o {@code null}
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
     * Busca un CSR implementado por nombre.
     *
     * <p>La búsqueda considera únicamente CSR {@code CURRENT}
     * y {@code LEGACY}.
     *
     * @param name nombre del CSR
     * @return CSR encontrado o {@code null}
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
     * Obtiene metadatos de CSR sin filtrar por estado de soporte.
     *
     * @param address dirección arquitectónica del CSR
     * @return metadatos encontrados o {@code null}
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
     * Obtiene metadatos de CSR por nombre sin filtrar por estado de soporte.
     *
     * @param name nombre del CSR
     * @return metadatos encontrados o {@code null}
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
    // MEMORIA
    // =========================================================

    /**
     * Carga las regiones de memoria arquitectónicas desde JSON.
     *
     * @param resourcePath ruta del recurso de memoria
     * @return regiones de memoria cargadas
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
     * Carga los anchos de acceso admitidos por una región de memoria.
     *
     * @param object objeto JSON que describe la región
     * @return lista de anchos de acceso; vacía si no se especifican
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
     * Carga los problemas conocidos de RTL o diseño asociados
     * con una región de memoria.
     *
     * @param object objeto JSON que describe la región
     * @return lista de problemas conocidos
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
     * Carga semánticas especiales de acceso asociadas con un endpoint
     * específico de memoria.
     *
     * @param object objeto JSON que describe la región
     * @return lista de semánticas especiales de acceso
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
     * Obtiene la región arquitectónica que contiene una dirección.
     *
     * @param address dirección que se desea localizar
     * @return región correspondiente o {@code null} si no existe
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
     * Obtiene todas las regiones de memoria definidas por la arquitectura.
     *
     * @return vista no modificable de las regiones de memoria
     */
    public List<SiwaMemoryRegion>
            getMemoryRegions() {

        return Collections.unmodifiableList(
                memoryRegions);
    }

    // =========================================================
    // REGISTROS BASE DE COMPATIBILIDAD
    // =========================================================

    /**
     * Obtiene el registro base de compatibilidad de funciones SIWA.
     *
     * <p>La configuración verificada actual mantiene esta lista
     * intencionalmente vacía porque no se ha definido un registro
     * oficial de funciones HAL/SDK para SIWA.
     *
     * @return vista no modificable del registro base de funciones
     */
    public List<SiwaFunction> getFunctions() {

        return Collections.unmodifiableList(
                functions);
    }

    /**
     * Obtiene el registro base de compatibilidad de bibliotecas SIWA.
     *
     * <p>La configuración verificada actual mantiene esta lista
     * intencionalmente vacía.
     *
     * @return vista no modificable del registro base de bibliotecas
     */
    public List<SiwaLibrary> getLibraries() {

        return Collections.unmodifiableList(
                libraries);
    }

    /**
     * Busca una función en el registro BASE de compatibilidad SIWA.
     *
     * <p>El método se conserva porque componentes existentes del
     * complemento, como {@code SiwaCompatibilityService}, dependen de él.
     * Las funciones registradas específicamente por un proyecto no se
     * buscan aquí y continúan bajo responsabilidad de
     * {@code SiwaCompatibilityStore}.
     *
     * @param name nombre de la función
     * @return función encontrada o {@code null}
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
     * Busca una biblioteca en el registro BASE de compatibilidad SIWA.
     *
     * <p>El método se conserva porque componentes existentes del
     * complemento, como {@code SiwaCompatibilityService}, dependen de él.
     * Las bibliotecas registradas específicamente por un proyecto no se
     * buscan aquí y continúan bajo responsabilidad de
     * {@code SiwaCompatibilityStore}.
     *
     * @param name nombre de la biblioteca
     * @return biblioteca encontrada o {@code null}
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
     * Verifica que un registro base de compatibilidad permanezca vacío.
     *
     * @param resourcePath ruta del recurso JSON
     * @param memberName nombre del arreglo que se debe comprobar
     * @throws IllegalStateException si el registro contiene elementos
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
    // VALIDACIÓN DEL MODELO
    // =========================================================

    /**
     * Ejecuta comprobaciones de consistencia sobre la arquitectura
     * cargada desde los recursos JSON.
     *
     * <p>Las verificaciones no modifican el modelo; únicamente rechazan
     * configuraciones incompatibles con los supuestos arquitectónicos
     * utilizados por el complemento.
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
         * Conjunto público verificado de instrucciones de hardware.
         */
        if (instructions.size() != 47) {

            throw new IllegalStateException(
                    "SIWA instruction resource must contain "
                            + "exactly 47 hardware instructions. "
                            + "Found: "
                            + instructions.size());
        }

        /*
         * Modelo actual de metadatos:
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
     * Verifica que no existan nombres de instrucciones duplicados
     * en el recurso arquitectónico central.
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
     * Verifica que no existan direcciones arquitectónicas de CSR duplicadas.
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
     * Comprueba el orden y el solapamiento de las regiones de memoria.
     *
     * <p>La validación no intenta corregir problemas conocidos del RTL,
     * como {@code DATA_UPPER_LIMIT}; únicamente verifica la coherencia
     * estructural del modelo cargado.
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
    // UTILIDADES JSON
    // =========================================================

    /**
     * Carga un recurso JSON incluido con el complemento.
     *
     * @param resourcePath ruta del recurso
     * @return elemento raíz del documento JSON
     * @throws IllegalStateException si la ruta es inválida, el recurso
     *         no existe o no puede leerse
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
     * Obtiene un arreglo JSON admitiendo tanto una raíz que ya sea
     * un arreglo como un objeto que contenga el miembro solicitado.
     *
     * <p>Esta tolerancia conserva compatibilidad con recursos que utilizan
     * el formato simple y con recursos estructurados mediante un miembro
     * con nombre.
     *
     * @param root raíz JSON
     * @param memberName nombre del miembro esperado cuando la raíz es objeto
     * @return arreglo JSON correspondiente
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
     * Obtiene un arreglo JSON opcional.
     *
     * @param object objeto que contiene la propiedad
     * @param name nombre de la propiedad
     * @return arreglo encontrado o {@code null}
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
     * Obtiene una propiedad String obligatoria.
     *
     * @param object objeto JSON
     * @param name nombre de la propiedad
     * @return valor String requerido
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
     * Obtiene una propiedad String opcional.
     *
     * @param object objeto JSON
     * @param name nombre de la propiedad
     * @return valor encontrado o {@code null}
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
     * Obtiene un entero obligatorio.
     *
     * <p>Se admiten valores expresados como texto decimal o hexadecimal.
     *
     * @param object objeto JSON
     * @param name nombre de la propiedad
     * @return valor entero requerido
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
     * Obtiene un entero opcional.
     *
     * @param object objeto JSON
     * @param name nombre de la propiedad
     * @return valor convertido o {@code null}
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
     * Obtiene un valor {@code long} obligatorio.
     *
     * @param object objeto JSON
     * @param name nombre de la propiedad
     * @return valor requerido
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
     * Obtiene un valor {@code long} opcional.
     *
     * @param object objeto JSON
     * @param name nombre de la propiedad
     * @return valor convertido o {@code null}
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
     * Obtiene un valor booleano opcional.
     *
     * @param object objeto JSON
     * @param name nombre de la propiedad
     * @param defaultValue valor utilizado cuando la propiedad no existe
     * @return valor de la propiedad o el valor predeterminado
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
     * Convierte valores enteros decimales o hexadecimales con prefijo
     * {@code 0x}.
     *
     * @param element elemento JSON que contiene el valor
     * @return entero convertido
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
     * Convierte valores {@code long} decimales o hexadecimales con
     * prefijo {@code 0x}.
     *
     * @param element elemento JSON que contiene el valor
     * @return valor convertido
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
     * Obtiene una propiedad obligatoria representada por un enumerado.
     *
     * @param object objeto JSON
     * @param name nombre de la propiedad
     * @param enumType tipo del enumerado esperado
     * @param <E> tipo concreto del enumerado
     * @return valor convertido al enumerado solicitado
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