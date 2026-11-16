/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Mantiene el perfil central de sintaxis GNU Assembly utilizado por
 * el complemento SIWA para reconocer elementos propios del ensamblador.
 *
 * <p>Esta clase no define ni valida las instrucciones implementadas por
 * el hardware SIWA. Las instrucciones reales de la arquitectura continúan
 * definidas exclusivamente en {@code resources/siwa/instructions.json}.
 *
 * <p>El perfil cargado por esta clase se limita a:
 * <ul>
 *   <li>Pseudoinstrucciones aceptadas por GNU assembler.</li>
 *   <li>Directivas de ensamblador reconocidas por el complemento.</li>
 * </ul>
 *
 * <p>Los datos se obtienen desde recursos JSON internos del plugin,
 * se normalizan a minúsculas y se validan al crear la instancia única
 * de la clase.
 */
public final class SiwaAssemblySyntax {

    /**
     * Ruta del recurso JSON que contiene las pseudoinstrucciones
     * reconocidas por el perfil Assembly de SIWA.
     */
    private static final String PSEUDO_RESOURCE =
            "resources/siwa/pseudo_instructions.json";

    /**
     * Ruta del recurso JSON que contiene las directivas GNU assembler
     * reconocidas por el perfil Assembly de SIWA.
     */
    private static final String DIRECTIVE_RESOURCE =
            "resources/siwa/assembly_directives.json";

    /**
     * Instancia única del perfil de sintaxis Assembly.
     */
    private static final SiwaAssemblySyntax INSTANCE =
            new SiwaAssemblySyntax();

    /**
     * Conjunto normalizado de pseudoinstrucciones GNU disponibles.
     */
    private final Set<String> pseudoInstructions;

    /**
     * Conjunto normalizado de directivas GNU assembler disponibles.
     */
    private final Set<String> directives;

    /**
     * Construye y valida el perfil de sintaxis Assembly.
     */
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

    /**
     * Obtiene la instancia única del perfil de sintaxis.
     *
     * @return instancia compartida de {@code SiwaAssemblySyntax}
     */
    public static SiwaAssemblySyntax getInstance() {

        return INSTANCE;
    }

    /**
     * Obtiene las pseudoinstrucciones reconocidas.
     *
     * @return vista de solo lectura del conjunto de pseudoinstrucciones
     */
    public Set<String> getPseudoInstructions() {

        return Collections.unmodifiableSet(
                pseudoInstructions);
    }

    /**
     * Obtiene las directivas GNU reconocidas.
     *
     * @return vista de solo lectura del conjunto de directivas
     */
    public Set<String> getDirectives() {

        return Collections.unmodifiableSet(
                directives);
    }

    /**
     * Comprueba si un mnemónico corresponde a una pseudoinstrucción.
     *
     * @param mnemonic mnemónico que se desea consultar
     * @return {@code true} si pertenece al perfil de pseudoinstrucciones
     */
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

    /**
     * Comprueba si un texto corresponde a una directiva GNU registrada.
     *
     * @param directive directiva que se desea consultar
     * @return {@code true} si pertenece al perfil de directivas
     */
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

    /**
     * Carga un conjunto de nombres desde un arreglo de un recurso JSON.
     *
     * @param resourcePath ruta del recurso JSON
     * @param arrayName nombre del arreglo
     * @param requireLeadingDot indica si las entradas deben comenzar con punto
     * @return conjunto de entradas normalizadas
     */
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

        /*
         * Conserva el orden definido en el recurso y permite
         * detectar entradas duplicadas.
         */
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

            /*
             * Las directivas GNU deben comenzar con punto.
             */
            if (requireLeadingDot
                    && !value.startsWith(".")) {

                throw new IllegalStateException(
                        "Assembler directive must begin "
                                + "with '.': "
                                + value);
            }

            /*
             * Una inserción fallida indica una entrada duplicada.
             */
            if (!values.add(
                    value)) {

                throw new IllegalStateException(
                        "Duplicate Assembly syntax entry: "
                                + value);
            }
        }

        return values;
    }

    /**
     * Verifica la coherencia del perfil cargado.
     */
    private void validateModel() {

        /*
         * Una pseudoinstrucción nunca debe confundirse
         * con una directiva del ensamblador.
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

    /**
     * Lee un recurso JSON incluido dentro del complemento.
     *
     * @param resourcePath ruta del recurso
     * @return elemento raíz del JSON
     */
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

    /**
     * Normaliza nombres de sintaxis para realizar comparaciones consistentes.
     *
     * @param value valor original
     * @return valor sin espacios exteriores y convertido a minúsculas
     */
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