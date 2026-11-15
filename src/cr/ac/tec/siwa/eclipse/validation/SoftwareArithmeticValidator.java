/* Created by: Jean Paul Dobrosky Espinoza */

/*
 * Proyecto: SIWA - complemento Eclipse.
 *
 * Corrección OE1-H03.
 *
 * Responsabilidad:
 * Detectar operaciones C de multiplicación,
 * división y residuo que pueden necesitar
 * soporte de software por ausencia de RV32M.
 *
 * Corrección:
 * Reconocer FILE como un tipo utilizado
 * en declaraciones de punteros.
 *
 * Se conserva el algoritmo original
 * de validación y su API pública.
 */

package cr.ac.tec.siwa.eclipse.validation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Detects C arithmetic operations that are valid at
 * language level but are not implemented directly by
 * the current SIWA hardware profile.
 *
 * Current SIWA hardware does not implement the
 * RISC-V M extension.
 *
 * Therefore integer:
 *
 * - multiplication
 * - division
 * - remainder
 *
 * may require compiler-generated software helpers.
 *
 * These operations are NOT errors in C.
 *
 * The validator emits WARNING diagnostics so the
 * developer knows that software support is required.
 *
 * IMPORTANT:
 *
 * The '*' token is also used by C for:
 *
 * - pointer declarations
 * - pointer dereference
 *
 * These cases must not be interpreted as
 * multiplication.
 */
public final class SoftwareArithmeticValidator {

    private SoftwareArithmeticValidator() {
        // Utility class.
    }

    // =========================================================
    // PUBLIC API
    // =========================================================

    /**
     * Validates software-assisted arithmetic in C.
     *
     * @param sourceCode source contents
     * @param fileExtension file extension
     * @return generated warnings
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode,
            String fileExtension) {

        List<SiwaDiagnostic> diagnostics =
                new ArrayList<>();

        if (!isCFile(
                fileExtension)) {

            return diagnostics;
        }

        if (sourceCode == null
                || sourceCode.isBlank()) {

            return diagnostics;
        }

        /*
         * Remove strings, character literals and
         * comments while preserving source positions
         * and line numbers.
         */
        String cleanSource =
                stripCommentsAndStrings(
                        sourceCode);

        Set<String> reported =
                new HashSet<>();

        /*
         * Division and remainder.
         */
        analyzeDivisionAndRemainder(
                cleanSource,
                diagnostics,
                reported);

        /*
         * Multiplication.
         *
         * This requires additional context analysis
         * because '*' is also pointer syntax.
         */
        analyzeMultiplication(
                cleanSource,
                diagnostics,
                reported);

        return diagnostics;
    }

    // =========================================================
    // DIVISION / REMAINDER
    // =========================================================

    private static void analyzeDivisionAndRemainder(
            String source,
            List<SiwaDiagnostic> diagnostics,
            Set<String> reported) {

        for (int index = 0;
                index < source.length();
                index++) {

            char current =
                    source.charAt(
                            index);

            if (current != '/'
                    && current != '%') {

                continue;
            }

            int line =
                    lineNumber(
                            source,
                            index);

            if (current == '/') {

                addWarning(
                        diagnostics,
                        reported,
                        "DIVISION",
                        line,
                        "SIWA: Integer division is not supported "
                                + "directly by the current hardware "
                                + "profile. GCC must implement this "
                                + "operation using software support.");

            } else {

                addWarning(
                        diagnostics,
                        reported,
                        "REMAINDER",
                        line,
                        "SIWA: Integer remainder is not supported "
                                + "directly by the current hardware "
                                + "profile. GCC must implement this "
                                + "operation using software support.");
            }
        }
    }

    // =========================================================
    // MULTIPLICATION
    // =========================================================

    /**
     * Detects binary multiplication while avoiding
     * common pointer declaration and dereference
     * contexts.
     *
     * Must detect:
     *
     * a * b
     * a *= b
     *
     * Must NOT detect:
     *
     * int *p;
     * *p = 10;
     * return *p;
     * value = *p;
     * foo(*p);
     * **pp;
     */
    private static void analyzeMultiplication(
            String source,
            List<SiwaDiagnostic> diagnostics,
            Set<String> reported) {

        for (int index = 0;
                index < source.length();
                index++) {

            if (source.charAt(
                    index) != '*') {

                continue;
            }

            /*
             * -------------------------------------------------
             * Multiplication assignment:
             *
             * a *= b
             *
             * The '=' must immediately follow '*'.
             * -------------------------------------------------
             */
            if (index + 1 < source.length()
                    && source.charAt(
                            index + 1) == '=') {

                int previous =
                        previousNonWhitespace(
                                source,
                                index - 1);

                /*
                 * '*=' requires a left-hand expression.
                 */
                if (previous >= 0
                        && canEndExpression(
                                source.charAt(
                                        previous))) {

                    addMultiplicationWarning(
                            diagnostics,
                            reported,
                            lineNumber(
                                    source,
                                    index));
                }

                continue;
            }

            int previous =
                    previousNonWhitespace(
                            source,
                            index - 1);

            int next =
                    nextNonWhitespace(
                            source,
                            index + 1);

            /*
             * No left or right context means this
             * cannot safely be classified as binary
             * multiplication.
             */
            if (previous < 0
                    || next >= source.length()) {

                continue;
            }

            char previousChar =
                    source.charAt(
                            previous);

            char nextChar =
                    source.charAt(
                            next);

            /*
             * -------------------------------------------------
             * Unary dereference context.
             *
             * Examples:
             *
             * *p
             * = *p
             * (*p)
             * foo(*p)
             * **pp
             *
             * A '*' following an operator or expression
             * delimiter is unary, not multiplication.
             * -------------------------------------------------
             */
            if (isUnaryPrefixContext(
                    previousChar)) {

                continue;
            }

            /*
             * -------------------------------------------------
             * Keyword context.
             *
             * Example:
             *
             * return *p;
             *
             * Without this check the last character of
             * "return" would look like a left operand.
             * -------------------------------------------------
             */
            String previousWord =
                    previousIdentifier(
                            source,
                            previous);

            if (isUnaryDereferenceKeyword(
                    previousWord)) {

                continue;
            }

            /*
             * -------------------------------------------------
             * Pointer declaration.
             *
             * Examples:
             *
             * int *p;
             * unsigned int *p;
             * uint32_t *p;
             * volatile int *p;
             * -------------------------------------------------
             */
            if (isTypeOrQualifier(
                    previousWord)) {

                continue;
            }

            /*
             * Binary multiplication requires a valid
             * expression-ending token on the left and
             * an expression-starting token on the right.
             */
            if (!canEndExpression(
                    previousChar)
                    || !canStartExpression(
                            nextChar)) {

                continue;
            }

            addMultiplicationWarning(
                    diagnostics,
                    reported,
                    lineNumber(
                            source,
                            index));
        }
    }

    /**
     * Returns true when the character before '*'
     * indicates that '*' should be treated as a unary
     * operator.
     *
     * Examples:
     *
     * = *p
     * ( *p )
     * , *p
     * + *p
     * - *p
     * ! *p
     * & *p
     * **pp
     */
    private static boolean isUnaryPrefixContext(
            char previous) {

        return switch (previous) {

            case '=',
                    '(',
                    '[',
                    '{',
                    ',',
                    ';',
                    ':',
                    '?',
                    '+',
                    '-',
                    '!',
                    '~',
                    '&',
                    '|',
                    '^',
                    '<',
                    '>',
                    '/',
                    '%',
                    '*'
                    -> true;

            default
                    -> false;
        };
    }

    /**
     * Keywords after which '*' normally begins a
     * unary expression rather than binary
     * multiplication.
     *
     * Most importantly:
     *
     * return *p;
     */
    private static boolean isUnaryDereferenceKeyword(
            String word) {

        if (word == null
                || word.isBlank()) {

            return false;
        }

        return switch (word) {

            case "return",
                    "sizeof",
                    "_Alignof",
                    "case"
                    -> true;

            default
                    -> false;
        };
    }

    private static void addMultiplicationWarning(
            List<SiwaDiagnostic> diagnostics,
            Set<String> reported,
            int line) {

        addWarning(
                diagnostics,
                reported,
                "MULTIPLICATION",
                line,
                "SIWA: Integer multiplication is not supported "
                        + "directly by the current hardware "
                        + "profile. GCC must implement this "
                        + "operation using software support.");
    }

    // =========================================================
    // EXPRESSION HELPERS
    // =========================================================

    /**
     * Returns true when a character can reasonably
     * terminate a C expression.
     */
    private static boolean canEndExpression(
            char character) {

        return Character.isLetterOrDigit(
                character)
                || character == '_'
                || character == ')'
                || character == ']';
    }

    /**
     * Returns true when a character can reasonably
     * begin the right operand of multiplication.
     */
    private static boolean canStartExpression(
            char character) {

        return Character.isLetterOrDigit(
                character)
                || character == '_'
                || character == '('
                || character == '+'
                || character == '-'
                || character == '!'
                || character == '~';
    }

    /**
     * Finds the previous non-whitespace character.
     */
    private static int previousNonWhitespace(
            String source,
            int index) {

        while (index >= 0) {

            if (!Character.isWhitespace(
                    source.charAt(
                            index))) {

                return index;
            }

            index--;
        }

        return -1;
    }

    /**
     * Finds the next non-whitespace character.
     */
    private static int nextNonWhitespace(
            String source,
            int index) {

        while (index < source.length()) {

            if (!Character.isWhitespace(
                    source.charAt(
                            index))) {

                return index;
            }

            index++;
        }

        return source.length();
    }

    /**
     * Extracts the identifier ending at the supplied
     * position.
     *
     * Example:
     *
     * return *p
     *
     * previousIdentifier(...) -> "return"
     */
    private static String previousIdentifier(
            String source,
            int endIndex) {

        if (endIndex < 0
                || endIndex >= source.length()) {

            return "";
        }

        char end =
                source.charAt(
                        endIndex);

        if (!Character.isLetterOrDigit(
                end)
                && end != '_') {

            return "";
        }

        int start =
                endIndex;

        while (start > 0) {

            char previous =
                    source.charAt(
                            start - 1);

            if (!Character.isLetterOrDigit(
                    previous)
                    && previous != '_') {

                break;
            }

            start--;
        }

        return source.substring(
                start,
                endIndex + 1);
    }

    /**
     * Common C scalar types and qualifiers used to
     * recognize pointer declarations.
     *
     * Corrección OE1-H03:
     * FILE se reconoce como un tipo habitual
     * de la biblioteca stdio.
     */
    private static boolean isTypeOrQualifier(
            String word) {

        if (word == null
                || word.isBlank()) {

            return false;
        }

        return switch (word) {

            case "void",
                    "char",
                    "short",
                    "int",
                    "long",
                    "float",
                    "double",
                    "signed",
                    "unsigned",
                    "const",
                    "volatile",
                    "static",
                    "extern",
                    "register",
                    "auto",
                    "restrict",
                    "_Bool",
                    "uint8_t",
                    "int8_t",
                    "uint16_t",
                    "int16_t",
                    "uint32_t",
                    "int32_t",
                    "uint64_t",
                    "int64_t",

                    /*
                     * OE1-H03:
                     *
                     * FILE *archivo es una declaración
                     * de puntero, no una multiplicación.
                     */
                    "FILE"
                    -> true;

            default
                    -> false;
        };
    }

    // =========================================================
    // WARNING CREATION
    // =========================================================

    /**
     * Adds at most one warning for the same operation
     * and source line.
     */
    private static void addWarning(
            List<SiwaDiagnostic> diagnostics,
            Set<String> reported,
            String operation,
            int line,
            String message) {

        String key =
                operation
                        + ":"
                        + line;

        if (!reported.add(
                key)) {

            return;
        }

        diagnostics.add(
                new SiwaDiagnostic(
                        SiwaDiagnosticType.WARNING,
                        message,
                        line));
    }

    // =========================================================
    // SOURCE CLEANING
    // =========================================================

    /**
     * Removes comments, strings and character literals
     * while preserving source length and line breaks.
     *
     * This prevents examples such as:
     *
     * // a / b
     *
     * "a * b"
     *
     * from generating diagnostics.
     */
    private static String stripCommentsAndStrings(
            String sourceCode) {

        StringBuilder result =
                new StringBuilder(
                        sourceCode.length());

        boolean lineComment =
                false;

        boolean blockComment =
                false;

        boolean string =
                false;

        boolean character =
                false;

        boolean escaped =
                false;

        for (int index = 0;
                index < sourceCode.length();
                index++) {

            char current =
                    sourceCode.charAt(
                            index);

            char next =
                    index + 1 < sourceCode.length()
                            ? sourceCode.charAt(
                                    index + 1)
                            : '\0';

            /*
             * Single-line comment.
             */
            if (lineComment) {

                if (current == '\n'
                        || current == '\r') {

                    lineComment =
                            false;

                    result.append(
                            current);

                } else {

                    result.append(
                            ' ');
                }

                continue;
            }

            /*
             * Block comment.
             */
            if (blockComment) {

                if (current == '*'
                        && next == '/') {

                    result.append(
                            ' ');

                    result.append(
                            ' ');

                    index++;

                    blockComment =
                            false;

                    continue;
                }

                if (current == '\n'
                        || current == '\r') {

                    result.append(
                            current);

                } else {

                    result.append(
                            ' ');
                }

                continue;
            }

            /*
             * String literal.
             */
            if (string) {

                if (current == '\n'
                        || current == '\r') {

                    result.append(
                            current);

                } else {

                    result.append(
                            ' ');
                }

                if (escaped) {

                    escaped =
                            false;

                    continue;
                }

                if (current == '\\') {

                    escaped =
                            true;

                    continue;
                }

                if (current == '"') {

                    string =
                            false;
                }

                continue;
            }

            /*
             * Character literal.
             */
            if (character) {

                if (current == '\n'
                        || current == '\r') {

                    result.append(
                            current);

                } else {

                    result.append(
                            ' ');
                }

                if (escaped) {

                    escaped =
                            false;

                    continue;
                }

                if (current == '\\') {

                    escaped =
                            true;

                    continue;
                }

                if (current == '\'') {

                    character =
                            false;
                }

                continue;
            }

            /*
             * Start // comment.
             */
            if (current == '/'
                    && next == '/') {

                result.append(
                        ' ');

                result.append(
                        ' ');

                index++;

                lineComment =
                        true;

                continue;
            }

            /*
             * Start block comment.
             */
            if (current == '/'
                    && next == '*') {

                result.append(
                        ' ');

                result.append(
                        ' ');

                index++;

                blockComment =
                        true;

                continue;
            }

            /*
             * Start string.
             */
            if (current == '"') {

                result.append(
                        ' ');

                string =
                        true;

                continue;
            }

            /*
             * Start character literal.
             */
            if (current == '\'') {

                result.append(
                        ' ');

                character =
                        true;

                continue;
            }

            result.append(
                    current);
        }

        return result.toString();
    }

    // =========================================================
    // FILE / LINE
    // =========================================================

    /**
     * Software arithmetic validation applies only
     * to C-family source code.
     */
    private static boolean isCFile(
            String extension) {

        if (extension == null) {

            return false;
        }

        return extension.equalsIgnoreCase(
                "c")
                || extension.equalsIgnoreCase(
                        "h");
    }

    /**
     * Calculates a one-based source line number.
     */
    private static int lineNumber(
            String sourceCode,
            int offset) {

        int line =
                1;

        for (int index = 0;
                index < offset;
                index++) {

            if (sourceCode.charAt(
                    index) == '\n') {

                line++;
            }
        }

        return line;
    }
}