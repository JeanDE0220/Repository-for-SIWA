/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.validation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion.AccessRisk;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion.AccessWidth;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion.AlignmentPolicy;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion.Operation;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion.SpecialAccessSemantic;

/**
 * =============================================================
 * VALIDADOR DE MEMORIA SIWA
 * =============================================================
 *
 * DESCRIPCIÓN:
 *
 * Analiza accesos explícitos al mapa de memoria de SIWA
 * presentes en programas escritos en lenguaje C.
 *
 * RESPONSABILIDADES:
 *
 * 1. Identificar punteros asociados con direcciones literales.
 * 2. Distinguir declaraciones de punteros de accesos reales.
 * 3. Validar la región arquitectónica correspondiente.
 * 4. Comprobar el ancho de acceso.
 * 5. Verificar el alineamiento natural.
 * 6. Comprobar los permisos de lectura y escritura.
 * 7. Conservar advertencias de operaciones SPI destructivas.
 * 8. Detectar la particularidad del límite DATA en el RTL.
 *
 * ORIGEN DE LA INFORMACIÓN ARQUITECTÓNICA:
 *
 * memory.json
 *      |
 *      v
 * SiwaArchitecture
 *      |
 *      v
 * SiwaMemoryRegion
 *
 * IMPORTANTE:
 *
 * Esta clase no define directamente los límites de memoria.
 *
 * Dichos límites se obtienen del perfil arquitectónico SIWA.
 *
 * =============================================================
 * VARIABLES Y CAMPOS PRINCIPALES
 * =============================================================
 *
 * C_TYPE_PATTERN:
 *     Expresión que identifica los tipos escalares C
 *     reconocidos por el validador.
 *
 * MEMORY_ACCESS_PATTERN:
 *     Identifica conversiones explícitas de direcciones
 *     hexadecimales a punteros.
 *
 * POINTER_DECLARATION_PATTERN:
 *     Identifica declaraciones de punteros inicializados
 *     mediante una dirección literal.
 *
 * diagnostics:
 *     Lista de errores, advertencias y mensajes informativos
 *     que posteriormente se muestran en Eclipse.
 *
 * bindings:
 *     Relaciona el nombre de un puntero con su tipo,
 *     dirección, ancho de acceso y posición de declaración.
 *
 * code:
 *     Representación del código C con comentarios y
 *     literales ocultos para evitar coincidencias falsas.
 *
 * accessesOnly:
 *     Representación del código donde las declaraciones
 *     de punteros ya fueron ocultadas.
 *
 * PointerBinding:
 *     Estructura interna que conserva la información
 *     necesaria para validar una desreferenciación.
 *
 * =============================================================
 * ALCANCE Y LIMITACIONES
 * =============================================================
 *
 * Se utiliza un análisis léxico limitado.
 *
 * No sustituye el analizador sintáctico de CDT.
 *
 * No implementa:
 *
 * - Seguimiento general de alias.
 * - Análisis completo de flujo de datos.
 * - Resolución de todas las expresiones de punteros C.
 * - Interpretación completa de macros del preprocesador.
 *
 * La validación definitiva de las instrucciones ejecutables
 * continúa realizándose sobre el ELF generado.
 *
 * CORRECCIÓN:
 *
 * C1 — Auditoría 20.20 — OE5/OE7.
 *
 * Se corrigen los falsos diagnósticos de escritura,
 * las advertencias SPI originadas por declaraciones
 * y el diagnóstico prematuro del límite DATA.
 *
 * =============================================================
 */
public final class MemoryValidator {

    // =============================================================
    // 1. TIPOS C Y EXPRESIONES DE RECONOCIMIENTO
    // =============================================================

    /**
     * Tipos enteros reconocidos por el analizador.
     *
     * El ancho de acceso se interpreta según el perfil
     * RV32/ILP32 utilizado actualmente por SIWA.
     */
    private static final String C_TYPE_PATTERN = "(?:"
            + "unsigned\\s+char|"
            + "signed\\s+char|"
            + "uint8_t|"
            + "int8_t|"
            + "char|"
            + "unsigned\\s+short\\s+int|"
            + "signed\\s+short\\s+int|"
            + "unsigned\\s+short|"
            + "signed\\s+short|"
            + "short\\s+int|"
            + "uint16_t|"
            + "int16_t|"
            + "short|"
            + "unsigned\\s+long\\s+int|"
            + "signed\\s+long\\s+int|"
            + "unsigned\\s+long|"
            + "signed\\s+long|"
            + "long\\s+int|"
            + "unsigned\\s+int|"
            + "signed\\s+int|"
            + "uint32_t|"
            + "int32_t|"
            + "unsigned|"
            + "signed|"
            + "long|"
            + "int"
            + ")";

    /**
     * Calificadores que pueden aparecer antes del tipo C.
     */
    private static final String QUALIFIERS =
            "(?:(?:volatile|const|restrict)\\s+)*";

    /**
     * Calificadores que pueden aparecer después del tipo.
     */
    private static final String TRAILING_QUALIFIERS =
            "(?:\\s+(?:volatile|const|restrict))*";

    // =============================================================
    // 1.1. CONVERSIONES EXPLÍCITAS A PUNTERO
    // =============================================================

    /**
     * Identifica expresiones como:
     *
     * (volatile uint32_t *)0x00000800
     *
     * (unsigned char *)0x00800000
     *
     * IMPORTANTE:
     *
     * La conversión de una dirección a puntero no
     * representa por sí misma una lectura o escritura.
     */
    private static final Pattern MEMORY_ACCESS_PATTERN =
            Pattern.compile(
                    "\\(\\s*"
                    + QUALIFIERS
                    + "(?<type>"
                    + C_TYPE_PATTERN
                    + ")"
                    + TRAILING_QUALIFIERS
                    + "\\s*\\*\\s*\\)"
                    + "\\s*"
                    + "(?<address>0[xX][0-9a-fA-F]+)"
            );

    // =============================================================
    // 1.2. DECLARACIONES DE PUNTEROS
    // =============================================================

    /**
     * Identifica declaraciones como:
     *
     * volatile unsigned int *p =
     *     (volatile unsigned int *)0x00000800;
     *
     * También permite declaraciones distribuidas
     * en varias líneas.
     *
     * Una declaración no debe interpretarse como WRITE.
     */
    private static final Pattern POINTER_DECLARATION_PATTERN =
            Pattern.compile(
                    "(?:(?:volatile|const|restrict|static)\\s+)*"
                    + "(?<declType>"
                    + C_TYPE_PATTERN
                    + ")"
                    + TRAILING_QUALIFIERS
                    + "\\s*\\*\\s*"
                    + "(?<variable>"
                    + "[A-Za-z_][A-Za-z0-9_]*"
                    + ")"
                    + "\\s*=\\s*"
                    + "\\(\\s*"
                    + QUALIFIERS
                    + "(?<castType>"
                    + C_TYPE_PATTERN
                    + ")"
                    + TRAILING_QUALIFIERS
                    + "\\s*\\*\\s*\\)"
                    + "\\s*"
                    + "(?<address>0[xX][0-9a-fA-F]+)"
                    + "\\s*;?"
            );

    /**
     * Constructor privado.
     *
     * MemoryValidator es una clase utilitaria.
     */
    private MemoryValidator() {
    }

    // =============================================================
    // 2. PUNTO DE ENTRADA DE LA VALIDACIÓN
    // =============================================================

    /**
     * Analiza el código C proporcionado y devuelve
     * los diagnósticos encontrados.
     *
     * @param sourceCode Código fuente C completo.
     *
     * @return Lista de diagnósticos SIWA.
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode) {

        List<SiwaDiagnostic> diagnostics =
                new ArrayList<>();

        if (sourceCode == null || sourceCode.isBlank()) {
            return diagnostics;
        }

        /*
         * Ocultar comentarios y literales.
         *
         * Esto evita reconocer como accesos reales
         * las expresiones incluidas en comentarios.
         */
        String code =
                maskNonCode(sourceCode);

        /*
         * Relacionar las variables puntero con
         * sus direcciones arquitectónicas.
         */
        Map<String, PointerBinding> bindings =
                collectPointerBindings(code);

        /*
         * Comprobar direcciones explícitas.
         *
         * Aquí se validan las propiedades del mapeo,
         * pero no se genera una operación READ/WRITE.
         */
        validateExplicitMappings(
                code,
                diagnostics);

        /*
         * Eliminar las declaraciones de punteros
         * del texto utilizado para buscar accesos.
         *
         * Esto evita interpretar:
         *
         * int *p = ...
         *
         * como una operación de escritura.
         */
        String accessesOnly =
                maskPointerDeclarations(code);

        /*
         * Analizar lecturas y escrituras reales
         * realizadas mediante punteros conocidos.
         */
        validatePointerOperations(
                accessesOnly,
                bindings,
                diagnostics);

        /*
         * Analizar accesos directos sin variable
         * puntero intermedia.
         */
        validateDirectCastOperations(
                accessesOnly,
                diagnostics);

        return diagnostics;
    }

    // =============================================================
    // 3. PREPROCESAMIENTO DEL CÓDIGO FUENTE
    // =============================================================

    /**
     * Oculta comentarios, cadenas y caracteres.
     *
     * Conserva los saltos de línea y las posiciones
     * para que Eclipse pueda mostrar la ubicación
     * correcta de cada diagnóstico.
     */
    private static String maskNonCode(
            String source) {

        StringBuilder result =
                new StringBuilder(source);

        /*
         * Estados del analizador:
         *
         * 0 = código normal.
         * 1 = comentario de línea.
         * 2 = comentario de bloque.
         * 3 = cadena de caracteres.
         * 4 = literal de carácter.
         */
        int state = 0;

        for (int i = 0; i < source.length(); i++) {

            char c = source.charAt(i);

            char next =
                    i + 1 < source.length()
                            ? source.charAt(i + 1)
                            : 0;

            if (state == 0) {

                if (c == '/' && (next == '/' || next == '*')) {

                    state = next == '/' ? 1 : 2;

                    result.setCharAt(i, ' ');
                    result.setCharAt(++i, ' ');

                } else if (c == '"' || c == '\'') {

                    state = c == '"' ? 3 : 4;

                    result.setCharAt(i, ' ');
                }

            } else if (state == 1) {

                if (c == '\n') {
                    state = 0;
                } else {
                    result.setCharAt(i, ' ');
                }

            } else if (state == 2) {

                if (c == '*' && next == '/') {

                    result.setCharAt(i, ' ');
                    result.setCharAt(++i, ' ');

                    state = 0;

                } else if (c != '\n' && c != '\r') {

                    result.setCharAt(i, ' ');
                }

            } else if (c == '\\' && i + 1 < source.length()) {

                result.setCharAt(i, ' ');

                char escaped = source.charAt(++i);

                if (escaped != '\n' && escaped != '\r') {
                    result.setCharAt(i, ' ');
                }

            } else if ((state == 3 && c == '"')
                    || (state == 4 && c == '\'')) {

                result.setCharAt(i, ' ');

                state = 0;

            } else if (c != '\n' && c != '\r') {

                result.setCharAt(i, ' ');
            }
        }

        return result.toString();
    }

    // =============================================================
    // 3.1. CÁLCULO DE LA LÍNEA DEL DIAGNÓSTICO
    // =============================================================

    /**
     * Calcula el número de línea correspondiente
     * a una posición dentro del código fuente.
     */
    private static int lineAt(
            String source,
            int offset) {

        int line = 1;

        for (int i = 0;
                i < offset && i < source.length();
                i++) {

            if (source.charAt(i) == '\n') {
                line++;
            }
        }

        return line;
    }

    // =============================================================
    // 3.2. OCULTAMIENTO DE DECLARACIONES
    // =============================================================

    /**
     * Sustituye por espacios las declaraciones
     * de punteros reconocidas.
     *
     * Mantiene los saltos de línea.
     *
     * Evita falsos diagnósticos WRITE.
     */
    private static String maskPointerDeclarations(
            String source) {

        StringBuilder masked =
                new StringBuilder(source);

        Matcher matcher =
                POINTER_DECLARATION_PATTERN.matcher(source);

        while (matcher.find()) {

            for (int i = matcher.start();
                    i < matcher.end();
                    i++) {

                if (masked.charAt(i) != '\n'
                        && masked.charAt(i) != '\r') {

                    masked.setCharAt(i, ' ');
                }
            }
        }

        return masked.toString();
    }

    // =============================================================
    // 4. VALIDACIÓN DE DIRECCIONES EXPLÍCITAS
    // =============================================================

    /**
     * Busca conversiones explícitas a punteros
     * y valida las propiedades del mapeo.
     */
    private static void validateExplicitMappings(
            String source,
            List<SiwaDiagnostic> diagnostics) {

        Matcher matcher =
                MEMORY_ACCESS_PATTERN.matcher(source);

        while (matcher.find()) {

            String addressText =
                    matcher.group("address");

            int line =
                    lineAt(
                            source,
                            matcher.start("address"));

            Long address =
                    parseAddress(
                            addressText,
                            line,
                            diagnostics);

            if (address != null) {

                validateAddressMapping(
                        address,
                        addressText,
                        normalizeType(matcher.group("type")),
                        line,
                        diagnostics);
            }
        }
    }

    // =============================================================
    // 4.1. CLASIFICACIÓN ARQUITECTÓNICA
    // =============================================================

    /**
     * Comprueba las propiedades arquitectónicas
     * de una dirección literal.
     *
     * No genera operaciones READ/WRITE.
     *
     * El límite especial DATA del RTL se comprueba
     * posteriormente, cuando exista un acceso real.
     */
    private static void validateAddressMapping(
            long address,
            String addressText,
            String type,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        SiwaMemoryRegion region =
                SiwaArchitecture
                        .getInstance()
                        .getMemoryRegion(address);

        if (region == null) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: La dirección "
                                    + addressText
                                    + " no está representada "
                                    + "en el mapa de memoria configurado.",
                            line));

            return;
        }

        if (!region.isValid()) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: La dirección "
                                    + addressText
                                    + " pertenece a la región inválida '"
                                    + region.getName()
                                    + "'.",
                            line));

            return;
        }

        AccessWidth width =
                accessWidthForType(type);

        validateSupportedWidth(
                region,
                width,
                addressText,
                type,
                line,
                diagnostics);

        validateAlignment(
                region,
                address,
                addressText,
                type,
                width,
                line,
                diagnostics);
    }

    // =============================================================
    // 5. VINCULACIÓN DE PUNTEROS
    // =============================================================

    /**
     * Registra punteros con direcciones literales.
     *
     * La estructura PointerBinding conserva:
     *
     * - Nombre de la variable.
     * - Tipo C.
     * - Ancho de acceso.
     * - Dirección numérica.
     * - Dirección original en texto.
     * - Posición final de la declaración.
     *
     * Esta última posición permite distinguir
     * la declaración de los accesos posteriores.
     */
    private static Map<String, PointerBinding>
            collectPointerBindings(String code) {

        Map<String, PointerBinding> bindings =
                new HashMap<>();

        Matcher matcher =
                POINTER_DECLARATION_PATTERN.matcher(code);

        while (matcher.find()) {

            String variable =
                    matcher.group("variable");

            String type =
                    normalizeType(matcher.group("declType"));

            String addressText =
                    matcher.group("address");

            try {

                long address =
                        Long.parseUnsignedLong(
                                addressText.substring(2),
                                16);

                bindings.put(
                        variable,
                        new PointerBinding(
                                variable,
                                type,
                                accessWidthForType(type),
                                address,
                                addressText,
                                matcher.end()));

            } catch (NumberFormatException ignored) {

                /*
                 * Las direcciones inválidas se notifican
                 * durante la validación de mapeos.
                 */
            }
        }

        return bindings;
    }

    // =============================================================
    // 6. DETECCIÓN DE LECTURAS Y ESCRITURAS
    // =============================================================

    /**
     * Busca desreferenciaciones de punteros conocidos.
     *
     * Reconoce expresiones como:
     *
     * *p = 1;
     * return *p;
     * p[0] = 2;
     *
     * No considera la declaración como un acceso.
     */
    private static void validatePointerOperations(
            String code,
            Map<String, PointerBinding> bindings,
            List<SiwaDiagnostic> diagnostics) {

        for (PointerBinding binding : bindings.values()) {

            Pattern access =
                    Pattern.compile(
                            "\\*\\s*"
                                    + Pattern.quote(binding.variable())
                                    + "\\b"
                                    + "|\\b"
                                    + Pattern.quote(binding.variable())
                                    + "\\s*\\[[^\\]]+\\]");

            Matcher matcher =
                    access.matcher(code);

            while (matcher.find()) {

                if (matcher.start() < binding.declarationEnd()) {
                    continue;
                }

                boolean star =
                        code.charAt(matcher.start()) == '*';

                if (star && !isUnaryStar(code, matcher.start())) {
                    continue;
                }

                if (!star && isAddressOf(code, matcher.start())) {
                    continue;
                }

                Operation operation =
                        isWriteContext(
                                code,
                                matcher.end(),
                                matcher.start())
                                ? Operation.WRITE
                                : Operation.READ;

                validateOperation(
                        binding,
                        operation,
                        lineAt(code, matcher.start()),
                        diagnostics);
            }
        }
    }

    // =============================================================
    // 6.1. DIFERENCIACIÓN ENTRE DIRECCIÓN Y ACCESO
    // =============================================================

    /**
     * Comprueba si el símbolo detectado está precedido
     * por el operador de obtención de dirección (&).
     */
    private static boolean isAddressOf(
            String code,
            int start) {

        int i = start - 1;

        while (i >= 0
                && Character.isWhitespace(code.charAt(i))) {

            i--;
        }

        return i >= 0 && code.charAt(i) == '&';
    }

    // =============================================================
    // 6.2. DIFERENCIACIÓN ENTRE * Y MULTIPLICACIÓN
    // =============================================================

    /**
     * Determina si '*' puede representar
     * una desreferenciación de puntero.
     *
     * Evita interpretar una multiplicación
     * como un acceso de memoria.
     */
    private static boolean isUnaryStar(
            String code,
            int start) {

        int i = start - 1;

        while (i >= 0
                && Character.isWhitespace(code.charAt(i))) {

            i--;
        }

        if (i < 0) {
            return true;
        }

        char c = code.charAt(i);

        if (Character.isJavaIdentifierPart(c)) {

            int last = i;

            while (i >= 0
                    && Character.isJavaIdentifierPart(code.charAt(i))) {

                i--;
            }

            return code
                    .substring(i + 1, last + 1)
                    .equals("return");
        }

        if (c == ')') {
            return followsControlCondition(code, i);
        }

        if (c == ']' || Character.isDigit(c)) {
            return false;
        }

        return "=({[,:;!?~&|^<>+-*/%"
                .indexOf(c) >= 0;
    }

    // =============================================================
    // 6.3. CONDICIONES DE CONTROL
    // =============================================================

    /**
     * Reconoce desreferenciaciones posteriores a
     * condiciones de control como:
     *
     * if (condicion) *p = 1;
     */
    private static boolean followsControlCondition(
            String code,
            int closingParenthesis) {

        int depth = 1;

        int i = closingParenthesis - 1;

        for (; i >= 0; i--) {

            if (code.charAt(i) == ')') {

                depth++;

            } else if (code.charAt(i) == '(' && --depth == 0) {

                break;
            }
        }

        if (i < 0) {
            return false;
        }

        i--;

        while (i >= 0
                && Character.isWhitespace(code.charAt(i))) {

            i--;
        }

        int end = i + 1;

        while (i >= 0
                && Character.isJavaIdentifierPart(code.charAt(i))) {

            i--;
        }

        String keyword =
                code.substring(i + 1, end);

        return keyword.equals("if")
                || keyword.equals("while")
                || keyword.equals("for");
    }

    // =============================================================
    // 6.4. IDENTIFICACIÓN DE ESCRITURAS
    // =============================================================

    /**
     * Determina si una desreferenciación
     * corresponde a una escritura.
     *
     * Reconoce:
     *
     * *p = valor;
     * *p += valor;
     * (*p)++;
     *
     * IMPORTANTE:
     *
     * *p++ modifica el puntero y lee su contenido.
     *
     * (*p)++ modifica el valor almacenado en memoria.
     */
    private static boolean isWriteContext(
            String code,
            int end,
            int start) {

        int i = end;

        while (i < code.length()
                && Character.isWhitespace(code.charAt(i))) {

            i++;
        }

        boolean parenthesized = false;

        if (i < code.length() && code.charAt(i) == ')') {

            parenthesized = true;

            i++;

            while (i < code.length()
                    && Character.isWhitespace(code.charAt(i))) {

                i++;
            }
        }

        if (i < code.length() && code.charAt(i) == '=') {

            return i + 1 >= code.length()
                    || code.charAt(i + 1) != '=';
        }

        if (i + 1 < code.length()) {

            String pair =
                    code.substring(i, i + 2);

            if (pair.equals("++") || pair.equals("--")) {

                return parenthesized
                        || code.charAt(start) != '*';
            }

            if ("+= -= *= /= %= &= |= ^=".contains(pair)
                    && pair.charAt(1) == '=') {

                return true;
            }
        }

        int j = start - 1;

        while (j >= 0
                && Character.isWhitespace(code.charAt(j))) {

            j--;
        }

        return j > 0
                && ((code.charAt(j - 1) == '+'
                        && code.charAt(j) == '+')
                        || (code.charAt(j - 1) == '-'
                        && code.charAt(j) == '-'));
    }

    // =============================================================
    // 6.5. ACCESOS DIRECTOS A DIRECCIONES
    // =============================================================

    /**
     * Reconoce accesos sin declarar un puntero.
     *
     * Ejemplo:
     *
     * *(volatile uint32_t *)0x00000800 = 1;
     *
     * Estos accesos también deben pasar
     * por la validación arquitectónica.
     */
    private static void validateDirectCastOperations(
            String code,
            List<SiwaDiagnostic> diagnostics) {

        Matcher matcher =
                MEMORY_ACCESS_PATTERN.matcher(code);

        while (matcher.find()) {

            int preceding =
                    matcher.start() - 1;

            while (preceding >= 0
                    && Character.isWhitespace(
                            code.charAt(preceding))) {

                preceding--;
            }

            if (preceding < 0
                    || code.charAt(preceding) != '*'
                    || !isUnaryStar(code, preceding)) {

                continue;
            }

            String addressText =
                    matcher.group("address");

            int line =
                    lineAt(code, preceding);

            Long address =
                    parseAddress(
                            addressText,
                            line,
                            diagnostics);

            if (address == null) {
                continue;
            }

            String type =
                    normalizeType(matcher.group("type"));

            PointerBinding binding =
                    new PointerBinding(
                            "",
                            type,
                            accessWidthForType(type),
                            address,
                            addressText,
                            matcher.end());

            Operation operation =
                    isWriteContext(
                            code,
                            matcher.end(),
                            preceding)
                            ? Operation.WRITE
                            : Operation.READ;

            validateOperation(
                    binding,
                    operation,
                    line,
                    diagnostics);
        }
    }

    // =============================================================
    // 7. VALIDACIÓN DE OPERACIONES REALES
    // =============================================================

    /**
     * Comprueba las operaciones READ y WRITE.
     *
     * Aquí se aplican:
     *
     * - Restricciones de permisos.
     * - Particularidades conocidas del RTL.
     * - Semántica de operaciones especiales.
     */
    private static void validateOperation(
            PointerBinding binding,
            Operation operation,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        SiwaMemoryRegion region =
                SiwaArchitecture
                        .getInstance()
                        .getMemoryRegion(binding.address());

        if (region == null || !region.isValid()) {

            /*
             * La región inválida ya fue identificada
             * durante la validación del mapeo.
             */
            return;
        }

        /*
         * Comprobar particularidades conocidas del RTL
         * únicamente cuando exista un acceso real.
         */
        validateKnownAddressIssues(
                region,
                binding.address(),
                binding.addressText(),
                line,
                diagnostics);

        /*
         * Verificar permisos de lectura.
         */
        if (operation == Operation.READ && !region.isReadable()) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: La operación READ (lectura) en "
                                    + binding.addressText()
                                    + " no está permitida en la región '"
                                    + region.getName()
                                    + "'.",
                            line));

            return;
        }

        /*
         * Verificar permisos de escritura.
         */
        if (operation == Operation.WRITE && !region.isWritable()) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: La operación WRITE (escritura) en "
                                    + binding.addressText()
                                    + " no está permitida en la región '"
                                    + region.getName()
                                    + "'.",
                            line));

            return;
        }

        /*
         * Analizar operaciones especiales asociadas
         * con el dispositivo de destino.
         */
        validateSpecialAccessSemantic(
                region,
                operation,
                binding.accessWidth(),
                binding.addressText(),
                line,
                diagnostics);
    }

    // =============================================================
    // 7.1. VALIDACIÓN DEL ANCHO DE ACCESO
    // =============================================================

    /**
     * Comprueba que el ancho de acceso solicitado
     * esté permitido dentro de la región.
     */
    private static void validateSupportedWidth(
            SiwaMemoryRegion region,
            AccessWidth width,
            String addressText,
            String type,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        if (!region.getAccessWidths().isEmpty()
                && !region.getAccessWidths().contains(width)) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: El acceso de ancho "
                                    + width
                                    + " mediante el tipo '"
                                    + type
                                    + "' no está permitido en "
                                    + addressText
                                    + " dentro de la región '"
                                    + region.getName()
                                    + "'.",
                            line));
        }
    }

    // =============================================================
    // 7.2. VALIDACIÓN DE ALINEAMIENTO
    // =============================================================

    /**
     * Comprueba el alineamiento natural.
     *
     * BYTE     = 1 byte.
     * HALFWORD = 2 bytes.
     * WORD     = 4 bytes.
     */
    private static void validateAlignment(
            SiwaMemoryRegion region,
            long address,
            String addressText,
            String type,
            AccessWidth width,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        if (region.getAlignmentPolicy()
                != AlignmentPolicy.NATURAL_BY_WIDTH) {

            return;
        }

        int alignment =
                switch (width) {

                    case BYTE -> 1;

                    case HALFWORD -> 2;

                    case WORD -> 4;
                };

        if (address % alignment != 0) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: La dirección "
                                    + addressText
                                    + " no cumple el alineamiento requerido "
                                    + "para el tipo '"
                                    + type
                                    + "' ("
                                    + width
                                    + ").",
                            line));
        }
    }

    // =============================================================
    // 7.3. PARTICULARIDAD RTL DEL LÍMITE DATA
    // =============================================================

    /**
     * Comprueba particularidades conocidas del RTL.
     *
     * DATA_UPPER_LIMIT_OFF_BY_ONE:
     *
     * El mapa arquitectónico incluye 0x00001FFF.
     *
     * Sin embargo, la condición RTL revisada puede
     * rechazar un acceso cuya dirección inicial
     * sea exactamente 0x00001FFF.
     *
     * IMPORTANTE:
     *
     * No se modifica el límite arquitectónico.
     *
     * No se genera el diagnóstico cuando solamente
     * se declara un puntero.
     */
    private static void validateKnownAddressIssues(
            SiwaMemoryRegion region,
            long address,
            String addressText,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        boolean upperLimitIssue =
                region.getKnownIssues()
                        .stream()
                        .anyMatch(issue ->
                                "DATA_UPPER_LIMIT_OFF_BY_ONE"
                                        .equalsIgnoreCase(
                                                issue.getId()));

        if (upperLimitIssue
                && address == region.getDeclaredEnd()) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: El acceso que comienza en "
                                    + addressText
                                    + " alcanza el límite superior "
                                    + "declarado de DATA. "
                                    + "El RTL actual rechaza un acceso "
                                    + "cuya dirección inicial sea "
                                    + formatAddress(
                                            region.getDeclaredEnd())
                                    + ". El mapa arquitectónico "
                                    + "se conserva sin cambios.",
                            line));
        }
    }

    // =============================================================
    // 7.4. SEMÁNTICA DE OPERACIONES ESPECIALES
    // =============================================================

    /**
     * Evalúa la semántica de accesos a dispositivos.
     *
     * En SPI, el ancho y el sentido de la operación
     * determinan el comando correspondiente.
     *
     * Una operación destructiva real debe conservar
     * su advertencia.
     *
     * Dos escrituras reales pueden generar
     * dos advertencias diferentes.
     */
    private static void validateSpecialAccessSemantic(
            SiwaMemoryRegion region,
            Operation operation,
            AccessWidth width,
            String addressText,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        for (SpecialAccessSemantic semantic
                : region.getSpecialAccessSemantics()) {

            if (semantic.getOperation() != operation
                    || semantic.getAccessWidth() != width) {

                continue;
            }

            if (semantic.getRisk() == AccessRisk.NORMAL) {
                return;
            }

            SiwaDiagnosticType type =
                    semantic.getRisk() == AccessRisk.DESTRUCTIVE
                            ? SiwaDiagnosticType.WARNING
                            : SiwaDiagnosticType.INFO;

            diagnostics.add(
                    new SiwaDiagnostic(
                            type,
                            "SIWA: La operación "
                                    + operation
                                    + " en la región '"
                                    + region.getName()
                                    + "' con ancho "
                                    + width
                                    + " en "
                                    + addressText
                                    + " corresponde a la operación "
                                    + "del dispositivo '"
                                    + semantic.getSemantic()
                                    + "'"
                                    + (semantic.getRisk() == AccessRisk.DESTRUCTIVE
                                            ? " y es destructiva."
                                            : "."),
                            line));

            return;
        }
    }

    // =============================================================
    // 8. FUNCIONES AUXILIARES
    // =============================================================

    /**
     * Convierte una dirección hexadecimal en long.
     */
    private static Long parseAddress(
            String addressText,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        try {

            return Long.parseUnsignedLong(
                    addressText.substring(2),
                    16);

        } catch (NumberFormatException exception) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: Dirección hexadecimal inválida: "
                                    + addressText
                                    + ".",
                            line));

            return null;
        }
    }

    // =============================================================
    // 8.1. DETERMINACIÓN DEL ANCHO DE ACCESO
    // =============================================================

    /**
     * Identifica el ancho de acceso correspondiente
     * al tipo de dato utilizado.
     */
    private static AccessWidth accessWidthForType(
            String type) {

        String normalized =
                normalizeType(type);

        if (normalized.equals("uint8_t")
                || normalized.equals("int8_t")
                || normalized.equals("char")
                || normalized.equals("signed char")
                || normalized.equals("unsigned char")) {

            return AccessWidth.BYTE;
        }

        if (normalized.equals("uint16_t")
                || normalized.equals("int16_t")
                || normalized.equals("short")
                || normalized.equals("short int")
                || normalized.equals("signed short")
                || normalized.equals("signed short int")
                || normalized.equals("unsigned short")
                || normalized.equals("unsigned short int")) {

            return AccessWidth.HALFWORD;
        }

        /*
         * Para el perfil RV32/ILP32, los tipos
         * enteros restantes reconocidos se tratan
         * como accesos de 32 bits.
         */
        return AccessWidth.WORD;
    }

    // =============================================================
    // 8.2. NORMALIZACIÓN DE TIPOS
    // =============================================================

    /**
     * Elimina espacios adicionales del nombre del tipo.
     */
    private static String normalizeType(
            String type) {

        return type == null
                ? ""
                : type.trim().replaceAll("\\s+", " ");
    }

    // =============================================================
    // 8.3. FORMATO DE DIRECCIONES
    // =============================================================

    /**
     * Representa una dirección como hexadecimal
     * de ocho dígitos.
     */
    private static String formatAddress(
            long address) {

        return String.format(
                "0x%08X",
                address);
    }

    // =============================================================
    // 9. ESTRUCTURA INTERNA DE VINCULACIÓN
    // =============================================================

    /**
     * Información de un puntero reconocido.
     *
     * variable:
     *     Nombre de la variable puntero.
     *
     * type:
     *     Tipo escalar C.
     *
     * accessWidth:
     *     Ancho de acceso correspondiente.
     *
     * address:
     *     Dirección numérica.
     *
     * addressText:
     *     Literal hexadecimal original.
     *
     * declarationEnd:
     *     Posición final de la declaración
     *     dentro del código analizado.
     */
    private record PointerBinding(
            String variable,
            String type,
            AccessWidth accessWidth,
            long address,
            String addressText,
            int declarationEnd) {
    }
}