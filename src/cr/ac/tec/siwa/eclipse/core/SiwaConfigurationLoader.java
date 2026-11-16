/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import cr.ac.tec.siwa.eclipse.model.SiwaCSR;
import cr.ac.tec.siwa.eclipse.model.SiwaFunction;
import cr.ac.tec.siwa.eclipse.model.SiwaInstruction;
import cr.ac.tec.siwa.eclipse.model.SiwaLibrary;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion;

/**
 * Carga la configuración arquitectónica de SIWA desde los recursos JSON
 * incluidos con el complemento de Eclipse.
 *
 * <p>La clase centraliza la lectura de regiones de memoria, CSR,
 * instrucciones, funciones y bibliotecas definidas en los recursos
 * ubicados bajo {@code resources/siwa/}.
 *
 * <p>También concentra las validaciones básicas de estructura y formato
 * necesarias antes de construir los objetos del modelo SIWA.
 */
public final class SiwaConfigurationLoader {

    /**
     * Ruta base de los recursos de configuración SIWA incluidos
     * en el complemento.
     */
    private static final String BASE_PATH =
            "resources/siwa/";

    private SiwaConfigurationLoader() {
        // Clase de utilidad; no requiere instancias.
    }

    // =========================================================
    // MEMORIA
    // =========================================================

    /**
     * Carga las regiones de memoria SIWA desde {@code memory.json}.
     *
     * <p>Valida la presencia de las propiedades requeridas y comprueba
     * que la dirección final de cada región no sea menor que su dirección
     * inicial.
     *
     * @return lista de regiones de memoria cargadas
     */
    public static List<SiwaMemoryRegion> loadMemoryRegions() {

        JsonObject root =
                readJson(
                        BASE_PATH + "memory.json");

        JsonArray regions =
                requireArray(
                        root,
                        "regions",
                        "memory.json");

        List<SiwaMemoryRegion> result =
                new ArrayList<>();

        for (JsonElement element : regions) {

            JsonObject object =
                    element.getAsJsonObject();

            String name =
                    requireString(
                            object,
                            "name",
                            "memory.json");

            String startText =
                    requireString(
                            object,
                            "start",
                            "memory.json");

            String endText =
                    requireString(
                            object,
                            "end",
                            "memory.json");

            String type =
                    requireString(
                            object,
                            "type",
                            "memory.json");

            boolean valid =
                    requireBoolean(
                            object,
                            "valid",
                            "memory.json");

            long start =
                    parseHexLong(
                            startText,
                            "memory.json");

            long end =
                    parseHexLong(
                            endText,
                            "memory.json");

            if (end < start) {

                throw configurationError(
                        "memory.json",
                        "Region '"
                                + name
                                + "' has an end address "
                                + "lower than its start address.");
            }

            result.add(
                    new SiwaMemoryRegion(
                            name,
                            start,
                            end,
                            type,
                            valid));
        }

        return result;
    }

    // =========================================================
    // CSR
    // =========================================================

    /**
     * Carga las definiciones de CSR de SIWA desde {@code csr.json}.
     *
     * <p>Las direcciones se interpretan como valores hexadecimales y se
     * verifica que puedan representarse mediante un entero Java.
     *
     * @return lista de CSR cargados
     */
    public static List<SiwaCSR> loadCSRs() {

        JsonObject root =
                readJson(
                        BASE_PATH + "csr.json");

        JsonArray csrs =
                requireArray(
                        root,
                        "csrs",
                        "csr.json");

        List<SiwaCSR> result =
                new ArrayList<>();

        for (JsonElement element : csrs) {

            JsonObject object =
                    element.getAsJsonObject();

            String name =
                    requireString(
                            object,
                            "name",
                            "csr.json");

            String addressText =
                    requireString(
                            object,
                            "address",
                            "csr.json");

            long parsedAddress =
                    parseHexLong(
                            addressText,
                            "csr.json");

            if (parsedAddress > Integer.MAX_VALUE) {

                throw configurationError(
                        "csr.json",
                        "CSR address is too large: "
                                + addressText);
            }

            result.add(
                    new SiwaCSR(
                            name,
                            (int) parsedAddress));
        }

        return result;
    }

    // =========================================================
    // INSTRUCCIONES
    // =========================================================

    /**
     * Carga las definiciones de instrucciones SIWA desde
     * {@code instructions.json}.
     *
     * @return lista de instrucciones cargadas
     */
    public static List<SiwaInstruction> loadInstructions() {

        JsonObject root =
                readJson(
                        BASE_PATH + "instructions.json");

        JsonArray instructions =
                requireArray(
                        root,
                        "instructions",
                        "instructions.json");

        List<SiwaInstruction> result =
                new ArrayList<>();

        for (JsonElement element : instructions) {

            JsonObject object =
                    element.getAsJsonObject();

            String name =
                    requireString(
                            object,
                            "name",
                            "instructions.json");

            String operation =
                    requireString(
                            object,
                            "operation",
                            "instructions.json");

            result.add(
                    new SiwaInstruction(
                            name,
                            operation));
        }

        return result;
    }

    // =========================================================
    // FUNCIONES
    // =========================================================

    /**
     * Carga las funciones registradas como compatibles con SIWA desde
     * {@code functions.json}.
     *
     * @return lista de funciones cargadas
     */
    public static List<SiwaFunction> loadFunctions() {

        JsonObject root =
                readJson(
                        BASE_PATH + "functions.json");

        JsonArray functions =
                requireArray(
                        root,
                        "functions",
                        "functions.json");

        List<SiwaFunction> result =
                new ArrayList<>();

        for (JsonElement element : functions) {

            JsonObject object =
                    element.getAsJsonObject();

            String name =
                    requireString(
                            object,
                            "name",
                            "functions.json");

            String description = "";

            if (object.has("description")
                    && !object.get("description")
                            .isJsonNull()) {

                description =
                        object.get("description")
                                .getAsString();
            }

            result.add(
                    new SiwaFunction(
                            name,
                            description));
        }

        return result;
    }

    // =========================================================
    // BIBLIOTECAS
    // =========================================================

    /**
     * Carga las bibliotecas registradas como compatibles con SIWA desde
     * {@code libraries.json}.
     *
     * @return lista de bibliotecas cargadas
     */
    public static List<SiwaLibrary> loadLibraries() {

        JsonObject root =
                readJson(
                        BASE_PATH + "libraries.json");

        JsonArray libraries =
                requireArray(
                        root,
                        "libraries",
                        "libraries.json");

        List<SiwaLibrary> result =
                new ArrayList<>();

        for (JsonElement element : libraries) {

            JsonObject object =
                    element.getAsJsonObject();

            String name =
                    requireString(
                            object,
                            "name",
                            "libraries.json");

            result.add(
                    new SiwaLibrary(
                            name));
        }

        return result;
    }

    // =========================================================
    // LECTURA DE JSON
    // =========================================================

    /**
     * Lee un recurso JSON incluido con el complemento.
     *
     * <p>El recurso se obtiene mediante el {@link ClassLoader} de la clase,
     * se interpreta como UTF-8 y se exige que la raíz del documento sea
     * un objeto JSON.
     *
     * @param resourcePath ruta del recurso dentro del classpath
     * @return objeto raíz del recurso JSON
     * @throws IllegalStateException si el recurso no existe, no puede
     *         leerse o contiene una estructura JSON inválida
     */
    private static JsonObject readJson(
            String resourcePath) {

        ClassLoader classLoader =
                SiwaConfigurationLoader.class
                        .getClassLoader();

        try (
            InputStream input =
                    classLoader.getResourceAsStream(
                            resourcePath)
        ) {

            if (input == null) {

                throw new IllegalStateException(
                        "SIWA configuration resource not found: "
                                + resourcePath
                                + ". Check build.properties.");
            }

            try (
                Reader reader =
                        new InputStreamReader(
                                input,
                                StandardCharsets.UTF_8)
            ) {

                JsonElement element =
                        JsonParser.parseReader(
                                reader);

                if (!element.isJsonObject()) {

                    throw new IllegalStateException(
                            "Invalid SIWA JSON root object: "
                                    + resourcePath);
                }

                return element.getAsJsonObject();
            }

        } catch (IOException exception) {

            throw new IllegalStateException(
                    "Unable to read SIWA configuration: "
                            + resourcePath,
                    exception);

        } catch (RuntimeException exception) {

            if (exception
                    instanceof IllegalStateException) {

                throw exception;
            }

            throw new IllegalStateException(
                    "Invalid SIWA JSON configuration: "
                            + resourcePath,
                    exception);
        }
    }

    // =========================================================
    // UTILIDADES DE VALIDACIÓN
    // =========================================================

    /**
     * Obtiene una propiedad obligatoria de tipo arreglo JSON.
     *
     * @param object objeto que contiene la propiedad
     * @param property nombre de la propiedad
     * @param fileName archivo utilizado para contextualizar el error
     * @return arreglo JSON requerido
     * @throws IllegalStateException si la propiedad no existe o no es un arreglo
     */
    private static JsonArray requireArray(
            JsonObject object,
            String property,
            String fileName) {

        if (!object.has(property)
                || !object.get(property)
                        .isJsonArray()) {

            throw configurationError(
                    fileName,
                    "Missing JSON array '"
                            + property
                            + "'.");
        }

        return object.getAsJsonArray(
                property);
    }

    /**
     * Obtiene una propiedad String obligatoria.
     *
     * @param object objeto que contiene la propiedad
     * @param property nombre de la propiedad
     * @param fileName archivo utilizado para contextualizar el error
     * @return valor String requerido
     * @throws IllegalStateException si la propiedad no existe o es nula
     */
    private static String requireString(
            JsonObject object,
            String property,
            String fileName) {

        if (!object.has(property)
                || object.get(property)
                        .isJsonNull()) {

            throw configurationError(
                    fileName,
                    "Missing property '"
                            + property
                            + "'.");
        }

        return object.get(property)
                .getAsString();
    }

    /**
     * Obtiene una propiedad booleana obligatoria.
     *
     * @param object objeto que contiene la propiedad
     * @param property nombre de la propiedad
     * @param fileName archivo utilizado para contextualizar el error
     * @return valor booleano requerido
     * @throws IllegalStateException si la propiedad no existe o es nula
     */
    private static boolean requireBoolean(
            JsonObject object,
            String property,
            String fileName) {

        if (!object.has(property)
                || object.get(property)
                        .isJsonNull()) {

            throw configurationError(
                    fileName,
                    "Missing property '"
                            + property
                            + "'.");
        }

        return object.get(property)
                .getAsBoolean();
    }

    /**
     * Convierte una cadena hexadecimal a un valor {@code long}.
     *
     * <p>El prefijo {@code 0x} o {@code 0X} es opcional.
     *
     * @param value texto que contiene el valor hexadecimal
     * @param fileName archivo utilizado para contextualizar el error
     * @return valor convertido
     * @throws IllegalStateException si el texto no representa un hexadecimal válido
     */
    private static long parseHexLong(
            String value,
            String fileName) {

        String normalized =
                value.trim();

        if (normalized.startsWith("0x")
                || normalized.startsWith("0X")) {

            normalized =
                    normalized.substring(2);
        }

        try {

            return Long.parseUnsignedLong(
                    normalized,
                    16);

        } catch (NumberFormatException exception) {

            throw configurationError(
                    fileName,
                    "Invalid hexadecimal value '"
                            + value
                            + "'.");
        }
    }

    /**
     * Construye una excepción uniforme para errores de configuración SIWA.
     *
     * @param fileName archivo donde se detectó el problema
     * @param message detalle del error
     * @return excepción con el contexto del archivo
     */
    private static IllegalStateException configurationError(
            String fileName,
            String message) {

        return new IllegalStateException(
                "Invalid SIWA configuration in "
                        + fileName
                        + ": "
                        + message);
    }
}