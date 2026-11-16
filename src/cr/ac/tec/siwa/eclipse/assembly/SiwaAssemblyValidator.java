/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.assembly;

import java.util.ArrayList;
import java.util.List;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;

import cr.ac.tec.siwa.eclipse.validation.SiwaDiagnostic;
import cr.ac.tec.siwa.eclipse.validation.SiwaDiagnosticType;

/**
 * Valida código Assembly de acuerdo con el perfil actual de hardware SIWA
 * y con la sintaxis GNU assembler aceptada por el complemento.
 *
 * <p>El validador distingue explícitamente tres categorías:
 * <ul>
 *   <li>Instrucciones reales implementadas por el hardware SIWA.</li>
 *   <li>Pseudoinstrucciones proporcionadas por GNU assembler.</li>
 *   <li>Directivas del ensamblador GNU.</li>
 * </ul>
 *
 * <p>Las instrucciones reales se obtienen desde
 * {@link SiwaArchitecture}, mientras que las pseudoinstrucciones y
 * directivas se consultan mediante {@link SiwaAssemblySyntax}.
 *
 * <p>Los archivos Assembly preprocesados {@code .S} pueden contener
 * comentarios de bloque con sintaxis de C. Estos comentarios se eliminan
 * antes de validar cada línea, conservando los saltos de línea originales
 * para mantener la correspondencia correcta de los diagnósticos con el
 * archivo fuente.
 *
 * <p>También se inspeccionan bloques Assembly inline presentes dentro de
 * archivos C.
 */
public final class SiwaAssemblyValidator {

    /**
     * Patrón utilizado para detectar bloques Assembly inline compatibles
     * con la sintaxis GCC dentro de código C.
     */
    private static final Pattern INLINE_ASM_PATTERN =
            Pattern.compile(
                    "\\b(?:asm|__asm|__asm__)\\b"
                            + "\\s*"
                            + "(?:(?:volatile|__volatile__)\\s*)?"
                            + "\\("
                            + "(?<body>.*?)"
                            + "\\)"
                            + "\\s*;",
                    Pattern.DOTALL);

    /**
     * Patrón utilizado para extraer literales de cadena de C contenidos
     * dentro de un bloque Assembly inline.
     */
    private static final Pattern STRING_PATTERN =
            Pattern.compile(
                    "\"(?<text>(?:\\\\.|[^\"\\\\])*)\"");

    /**
     * Patrón utilizado para reconocer etiquetas Assembly al inicio
     * de una línea.
     *
     * <p>Admite etiquetas convencionales como:
     * <pre>
     * loop:
     * _start:
     * .L1:
     * </pre>
     *
     * <p>También admite etiquetas locales numéricas:
     * <pre>
     * 1:
     * 2:
     * </pre>
     */
    private static final Pattern LEADING_LABEL_PATTERN =
            Pattern.compile(
                    "^(?:"
                            + "[A-Za-z_.$][A-Za-z0-9_.$]*"
                            + "|"
                            + "[0-9]+"
                            + ")"
                            + ":\\s*");

    /**
     * Impide crear instancias del validador.
     */
    private SiwaAssemblyValidator() {
        // Clase de utilidad.
    }

    /**
     * Valida código Assembly según el tipo de archivo fuente recibido.
     *
     * <p>Los archivos con extensión {@code .s} o {@code .S} se procesan
     * como Assembly independiente. Para otros tipos de archivo se buscan
     * únicamente bloques Assembly inline.
     *
     * @param sourceCode contenido completo del archivo fuente
     * @param fileExtension extensión del archivo sin punto
     * @return diagnósticos generados durante la validación
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode,
            String fileExtension) {

        List<SiwaDiagnostic> diagnostics =
                new ArrayList<>();

        if (sourceCode == null
                || sourceCode.isBlank()) {

            return diagnostics;
        }

        /*
         * Fuente Assembly independiente.
         *
         * Tanto .s como .S llegan a este punto porque
         * la comparación de extensión ignora mayúsculas.
         */
        if (fileExtension != null
                && fileExtension.equalsIgnoreCase(
                        "s")) {

            validateAssemblyFile(
                    sourceCode,
                    diagnostics);

            return diagnostics;
        }

        /*
         * Para fuentes C o headers se inspeccionan
         * únicamente los bloques Assembly inline.
         */
        validateInlineAssembly(
                sourceCode,
                diagnostics);

        return diagnostics;
    }

    // =========================================================
    // ASSEMBLY INDEPENDIENTE
    // =========================================================

    /**
     * Valida un archivo Assembly independiente línea por línea.
     *
     * <p>Los comentarios de bloque compatibles con C se eliminan
     * previamente conservando sus saltos de línea.
     *
     * @param sourceCode contenido completo del archivo
     * @param diagnostics colección donde se almacenan los diagnósticos
     */
    private static void validateAssemblyFile(
            String sourceCode,
            List<SiwaDiagnostic> diagnostics) {

        /*
         * Elimina comentarios de bloque sin alterar la cantidad
         * ni posición de los saltos de línea.
         */
        String normalizedSource =
                removeBlockCommentsPreserveLines(
                        sourceCode);

        String[] lines =
                normalizedSource.split(
                        "\\R",
                        -1);

        for (int index = 0;
                index < lines.length;
                index++) {

            validateAssemblyLine(
                    lines[index],
                    index + 1,
                    diagnostics);
        }
    }

    // =========================================================
    // ASSEMBLY INLINE
    // =========================================================

    /**
     * Localiza y valida bloques Assembly inline con sintaxis GCC
     * contenidos dentro de código C.
     *
     * @param sourceCode contenido completo del archivo fuente
     * @param diagnostics colección donde se almacenan los diagnósticos
     */
    private static void validateInlineAssembly(
            String sourceCode,
            List<SiwaDiagnostic> diagnostics) {

        Matcher asmMatcher =
                INLINE_ASM_PATTERN.matcher(
                        sourceCode);

        while (asmMatcher.find()) {

            /*
             * Cuerpo completo ubicado entre los paréntesis
             * de asm(...).
             */
            String body =
                    asmMatcher.group(
                            "body");

            /*
             * Para extended asm solamente interesa la plantilla
             * Assembly anterior al primer ':' fuera de una cadena.
             */
            String assemblyTemplate =
                    extractAssemblyTemplate(
                            body);

            Matcher stringMatcher =
                    STRING_PATTERN.matcher(
                            assemblyTemplate);

            while (stringMatcher.find()) {

                /*
                 * Convierte los escapes de la cadena C nuevamente
                 * a su representación Assembly.
                 */
                String assembly =
                        decodeCString(
                                stringMatcher.group(
                                        "text"));

                /*
                 * Posición absoluta del fragmento dentro del archivo
                 * fuente utilizada para calcular el número de línea.
                 */
                int sourceOffset =
                        asmMatcher.start(
                                "body")
                                + stringMatcher.start(
                                        "text");

                int sourceLine =
                        getLineNumber(
                                sourceCode,
                                sourceOffset);

                String[] assemblyLines =
                        assembly.split(
                                "\\R",
                                -1);

                for (int index = 0;
                        index < assemblyLines.length;
                        index++) {

                    validateAssemblyLine(
                            assemblyLines[index],
                            sourceLine + index,
                            diagnostics);
                }
            }
        }
    }

    /**
     * Extrae únicamente la plantilla Assembly de una expresión
     * GCC extended asm.
     *
     * <p>Por ejemplo:
     * <pre>
     * asm("add x1, x2, x3" : ...);
     * </pre>
     *
     * <p>Solo la sección anterior al primer carácter {@code :}
     * ubicado fuera de una cadena literal se considera código Assembly.
     *
     * @param body contenido interno del bloque {@code asm(...)}
     * @return porción correspondiente a la plantilla Assembly
     */
    private static String extractAssemblyTemplate(
            String body) {

        boolean insideString =
                false;

        boolean escaped =
                false;

        for (int index = 0;
                index < body.length();
                index++) {

            char character =
                    body.charAt(
                            index);

            if (escaped) {

                escaped =
                        false;

                continue;
            }

            if (character == '\\'
                    && insideString) {

                escaped =
                        true;

                continue;
            }

            if (character == '"') {

                insideString =
                        !insideString;

                continue;
            }

            /*
             * El primer ':' ubicado fuera de una cadena C
             * marca el comienzo de operandos de extended asm.
             */
            if (character == ':'
                    && !insideString) {

                return body.substring(
                        0,
                        index);
            }
        }

        return body;
    }

    // =========================================================
    // CLASIFICACIÓN DE LÍNEAS
    // =========================================================

    /**
     * Clasifica y valida una línea individual de Assembly.
     *
     * <p>Antes de clasificar la instrucción se eliminan comentarios
     * de línea y etiquetas iniciales.
     *
     * @param sourceLine línea original de Assembly
     * @param lineNumber número de línea asociado al archivo fuente
     * @param diagnostics colección donde se agregan diagnósticos
     */
    private static void validateAssemblyLine(
            String sourceLine,
            int lineNumber,
            List<SiwaDiagnostic> diagnostics) {

        String line =
                removeComment(
                        sourceLine)
                        .trim();

        if (line.isEmpty()) {

            return;
        }

        /*
         * Una línea puede contener una o varias etiquetas
         * antes de la instrucción o directiva.
         */
        line =
                removeLeadingLabels(
                        line);

        if (line.isEmpty()) {

            return;
        }

        String[] parts =
                line.split(
                        "\\s+",
                        2);

        /*
         * Primer token de la línea: directiva, pseudoinstrucción
         * o instrucción real.
         */
        String token =
                parts[0]
                        .trim()
                        .toLowerCase();

        if (token.isEmpty()) {

            return;
        }

        SiwaAssemblySyntax syntax =
                SiwaAssemblySyntax
                        .getInstance();

        /*
         * Directiva GNU assembler.
         */
        if (token.startsWith(".")) {

            if (syntax.isDirective(
                    token)) {

                return;
            }

            /*
             * Una directiva desconocida genera WARNING y no ERROR
             * porque GNU assembler puede aceptar directivas que aún
             * no forman parte del perfil verificado por SIWA.
             */
            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.WARNING,
                            "SIWA: Assembler directive '"
                                    + token
                                    + "' is not part of the "
                                    + "currently verified SIWA "
                                    + "Assembly directive profile.",
                            lineNumber));

            return;
        }

        /*
         * Pseudoinstrucción reconocida por GNU assembler.
         */
        if (syntax.isPseudoInstruction(
                token)) {

            return;
        }

        /*
         * Instrucción real soportada por la arquitectura SIWA.
         */
        if (SiwaArchitecture
                .getInstance()
                .getInstructionByName(
                        token) != null) {

            return;
        }

        /*
         * El mnemónico no pertenece a ninguna categoría
         * soportada por el perfil actual.
         */
        diagnostics.add(
                new SiwaDiagnostic(
                        SiwaDiagnosticType.ERROR,
                        "SIWA: Assembly instruction '"
                                + token
                                + "' is not supported "
                                + "by the current SIWA configuration.",
                        lineNumber));
    }

    // =========================================================
    // COMENTARIOS
    // =========================================================

    /**
     * Elimina comentarios de bloque con sintaxis C conservando
     * todos los separadores de línea originales.
     *
     * <p>Los caracteres del comentario se sustituyen por espacios,
     * mientras que {@code \n} y {@code \r} se mantienen intactos.
     * Esto evita que comentarios generados en archivos {@code .S}
     * sean interpretados como instrucciones y conserva los números
     * de línea utilizados por los marcadores de Eclipse.
     *
     * @param sourceCode código fuente original
     * @return código sin comentarios de bloque, conservando líneas
     */
    private static String removeBlockCommentsPreserveLines(
            String sourceCode) {

        if (sourceCode == null
                || sourceCode.isEmpty()) {

            return "";
        }

        StringBuilder result =
                new StringBuilder(
                        sourceCode.length());

        boolean insideBlockComment =
                false;

        int index =
                0;

        while (index < sourceCode.length()) {

            char current =
                    sourceCode.charAt(
                            index);

            char next =
                    index + 1 < sourceCode.length()
                            ? sourceCode.charAt(
                                    index + 1)
                            : '\0';

            /*
             * Inicio de comentario de bloque.
             */
            if (!insideBlockComment
                    && current == '/'
                    && next == '*') {

                insideBlockComment =
                        true;

                /*
                 * Sustituye el delimitador por espacios para
                 * conservar aproximadamente el ancho del fuente.
                 */
                result.append(' ');
                result.append(' ');

                index += 2;

                continue;
            }

            /*
             * Final de comentario de bloque.
             */
            if (insideBlockComment
                    && current == '*'
                    && next == '/') {

                insideBlockComment =
                        false;

                result.append(' ');
                result.append(' ');

                index += 2;

                continue;
            }

            if (insideBlockComment) {

                /*
                 * Los saltos de línea deben conservarse exactamente
                 * para mantener los números de línea originales.
                 */
                if (current == '\n'
                        || current == '\r') {

                    result.append(
                            current);

                } else {

                    result.append(' ');
                }

                index++;

                continue;
            }

            result.append(
                    current);

            index++;
        }

        return result.toString();
    }

    /**
     * Elimina comentarios Assembly de una sola línea.
     *
     * <p>Se reconocen las formas:
     * <pre>
     * # comentario
     * // comentario
     * </pre>
     *
     * @param line línea Assembly original
     * @return línea sin comentarios
     */
    private static String removeComment(
            String line) {

        int hashIndex =
                line.indexOf(
                        '#');

        if (hashIndex >= 0) {

            line =
                    line.substring(
                            0,
                            hashIndex);
        }

        int slashIndex =
                line.indexOf(
                        "//");

        if (slashIndex >= 0) {

            line =
                    line.substring(
                            0,
                            slashIndex);
        }

        return line;
    }

    // =========================================================
    // ETIQUETAS
    // =========================================================

    /**
     * Elimina una o más etiquetas Assembly ubicadas al inicio
     * de una línea.
     *
     * <p>Ejemplos admitidos:
     * <pre>
     * loop:
     * _start:
     * .L1:
     * 1:
     * </pre>
     *
     * @param line línea Assembly original
     * @return contenido restante después de eliminar etiquetas
     */
    private static String removeLeadingLabels(
            String line) {

        String result =
                line;

        while (true) {

            Matcher matcher =
                    LEADING_LABEL_PATTERN.matcher(
                            result);

            if (!matcher.find()) {

                break;
            }

            result =
                    result.substring(
                            matcher.end())
                            .trim();

            if (result.isEmpty()) {

                break;
            }
        }

        return result;
    }

    // =========================================================
    // UTILIDADES PARA CADENAS C
    // =========================================================

    /**
     * Decodifica las secuencias de escape más comunes utilizadas
     * dentro de cadenas C que contienen Assembly inline.
     *
     * @param text contenido escapado de la cadena
     * @return contenido Assembly decodificado
     */
    private static String decodeCString(
            String text) {

        return text
                .replace(
                        "\\n",
                        "\n")
                .replace(
                        "\\t",
                        "\t")
                .replace(
                        "\\\"",
                        "\"")
                .replace(
                        "\\\\",
                        "\\");
    }

    /**
     * Calcula el número de línea correspondiente a una posición
     * de caracteres dentro del archivo fuente.
     *
     * <p>El resultado utiliza numeración de líneas iniciada en uno.
     *
     * @param sourceCode contenido completo del archivo
     * @param offset posición de carácter que se desea localizar
     * @return número de línea basado en uno
     */
    private static int getLineNumber(
            String sourceCode,
            int offset) {

        int line =
                1;

        for (int index = 0;
                index < offset;
                index++) {

            if (sourceCode.charAt(
                    index)
                    == '\n') {

                line++;
            }
        }

        return line;
    }
}