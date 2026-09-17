/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.assembly;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

import java.nio.charset.StandardCharsets;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Central GNU Assembly syntax profile used by the
 * SIWA Eclipse plugin.
 *
 * Important:
 *
 * This class does NOT describe hardware instructions.
 *
 * Hardware instructions remain exclusively in:
 *
 * resources/siwa/instructions.json
 *
 * This class loads:
 *
 * - GNU assembler pseudo-instructions
 * - GNU assembler directives
 */
public final class SiwaAssemblySyntax {

    private static final String PSEUDO_RESOURCE =
            "resources/siwa/pseudo_instructions.json";

    private static final String DIRECTIVE_RESOURCE =
            "resources/siwa/assembly_directives.json";

    private static final SiwaAssemblySyntax INSTANCE =
            new SiwaAssemblySyntax();

    private final Set<String> pseudoInstructions;

    private final Set<String> directives;

    private SiwaAssemblySyntax() {

        pseudoInstructions =
                loadNameSet(
                        PSEUDO_RESOURCE,
                        "pseudoInstructions",
                        false);

        directives =
                loadNameSet(
                        DIRECTIVE_RESOURCE,
                        "directives",
                        true);

        validateModel();
    }

    public static SiwaAssemblySyntax getInstance() {

        return INSTANCE;
    }

    public Set<String> getPseudoInstructions() {

        return Collections.unmodifiableSet(
                pseudoInstructions);
    }

    public Set<String> getDirectives() {

        return Collections.unmodifiableSet(
                directives);
    }

    public boolean isPseudoInstruction(
            String mnemonic) {

        if (mnemonic == null
                || mnemonic.isBlank()) {

            return false;
        }

        return pseudoInstructions.contains(
                normalize(
                        mnemonic));
    }

    public boolean isDirective(
            String directive) {

        if (directive == null
                || directive.isBlank()) {

            return false;
        }

        return directives.contains(
                normalize(
                        directive));
    }

    private static Set<String> loadNameSet(
            String resourcePath,
            String arrayName,
            boolean requireLeadingDot) {

        JsonElement root =
                loadJsonResource(
                        resourcePath);

        if (!root.isJsonObject()) {

            throw new IllegalStateException(
                    "Invalid SIWA Assembly JSON root: "
                            + resourcePath);
        }

        JsonObject object =
                root.getAsJsonObject();

        JsonElement member =
                object.get(
                        arrayName);

        if (member == null
                || !member.isJsonArray()) {

            throw new IllegalStateException(
                    "SIWA Assembly resource "
                            + resourcePath
                            + " does not contain array '"
                            + arrayName
                            + "'.");
        }

        JsonArray array =
                member.getAsJsonArray();

        Set<String> values =
                new LinkedHashSet<>();

        for (JsonElement element : array) {

            if (!element.isJsonPrimitive()) {

                throw new IllegalStateException(
                        "Invalid entry in "
                                + resourcePath
                                + ".");
            }

            String value =
                    normalize(
                            element.getAsString());

            if (value.isBlank()) {

                throw new IllegalStateException(
                        "Blank Assembly syntax entry in "
                                + resourcePath
                                + ".");
            }

            if (requireLeadingDot
                    && !value.startsWith(".")) {

                throw new IllegalStateException(
                        "Assembler directive must begin "
                                + "with '.': "
                                + value);
            }

            if (!values.add(
                    value)) {

                throw new IllegalStateException(
                        "Duplicate Assembly syntax entry: "
                                + value);
            }
        }

        return values;
    }

    private void validateModel() {

        /*
         * Pseudo-instructions must never be confused
         * with assembler directives.
         */
        for (String pseudo
                : pseudoInstructions) {

            if (pseudo.startsWith(".")) {

                throw new IllegalStateException(
                        "Pseudo-instruction cannot be "
                                + "an assembler directive: "
                                + pseudo);
            }
        }
    }

    private static JsonElement loadJsonResource(
            String resourcePath) {

        String normalizedPath =
                resourcePath.startsWith("/")
                        ? resourcePath
                        : "/" + resourcePath;

        try (
            InputStream input =
                    SiwaAssemblySyntax.class
                            .getResourceAsStream(
                                    normalizedPath)
        ) {

            if (input == null) {

                throw new IllegalStateException(
                        "Unable to find SIWA Assembly resource: "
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
                    "Unable to read SIWA Assembly resource: "
                            + resourcePath,
                    exception);
        }
    }

    private static String normalize(
            String value) {

        if (value == null) {

            return "";
        }

        return value
                .trim()
                .toLowerCase(
                        Locale.ROOT);
    }
}
