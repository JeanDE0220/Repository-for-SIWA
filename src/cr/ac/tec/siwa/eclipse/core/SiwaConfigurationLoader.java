/* Created by: Jean Paul Dobrosky Espinoza */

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
 * Loads the SIWA architecture configuration from
 * JSON resource files bundled with the Eclipse plugin.
 */
public final class SiwaConfigurationLoader {

    private static final String BASE_PATH =
            "resources/siwa/";

    private SiwaConfigurationLoader() {
        // Utility class.
    }

    // =========================================================
    // MEMORY
    // =========================================================

    /**
     * Loads SIWA memory regions from memory.json.
     *
     * @return memory region list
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
     * Loads SIWA CSR definitions from csr.json.
     *
     * @return CSR list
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
    // INSTRUCTIONS
    // =========================================================

    /**
     * Loads SIWA instruction definitions.
     *
     * @return instruction list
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
    // FUNCTIONS
    // =========================================================

    /**
     * Loads registered SIWA-compatible functions.
     *
     * @return function list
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
    // LIBRARIES
    // =========================================================

    /**
     * Loads registered SIWA-compatible libraries.
     *
     * @return library list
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
    // JSON READING
    // =========================================================

    /**
     * Reads one JSON resource bundled with the plugin.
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
    // VALIDATION HELPERS
    // =========================================================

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