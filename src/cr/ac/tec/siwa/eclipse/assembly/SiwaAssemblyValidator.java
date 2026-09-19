/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.assembly;

import java.util.ArrayList;
import java.util.List;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;

import cr.ac.tec.siwa.eclipse.validation.SiwaDiagnostic;
import cr.ac.tec.siwa.eclipse.validation.SiwaDiagnosticType;

/**
 * Validates Assembly source according to the current
 * SIWA hardware profile and the accepted GNU assembler
 * syntax profile.
 *
 * Stage 19.5-D:
 *
 * The validator explicitly distinguishes:
 *
 * 1. SIWA hardware instruction
 * 2. GNU pseudo-instruction
 * 3. GNU assembler directive
 *
 * Hardware instructions come from SiwaArchitecture.
 *
 * Pseudo-instructions and directives come from
 * SiwaAssemblySyntax.
 *
 * Stage 20.9:
 *
 * Preprocessed Assembly files (.S) may contain
 * C-style block comments.
 *
 * Block comments are removed before line validation
 * while preserving their line breaks so diagnostic
 * line numbers remain aligned with the original file.
 */
public final class SiwaAssemblyValidator {

    /**
     * Detects GCC-style inline assembly blocks in C.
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
     * Extracts C string literals from an inline
     * assembly block.
     */
    private static final Pattern STRING_PATTERN =
            Pattern.compile(
                    "\"(?<text>(?:\\\\.|[^\"\\\\])*)\"");

    /**
     * Label syntax.
     *
     * Supports ordinary labels:
     *
     * loop:
     * _start:
     * .L1:
     *
     * and numeric local labels:
     *
     * 1:
     * 2:
     */
    private static final Pattern LEADING_LABEL_PATTERN =
            Pattern.compile(
                    "^(?:"
                            + "[A-Za-z_.$][A-Za-z0-9_.$]*"
                            + "|"
                            + "[0-9]+"
                            + ")"
                            + ":\\s*");

    private SiwaAssemblyValidator() {
        // Utility class.
    }

    /**
     * Validates Assembly according to source-file type.
     *
     * @param sourceCode source contents
     * @param fileExtension source-file extension
     * @return SIWA diagnostics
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
         * Standalone Assembly source.
         *
         * Both .s and .S arrive here because
         * equalsIgnoreCase() is used.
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
         * C / header source:
         * inspect only inline Assembly.
         */
        validateInlineAssembly(
                sourceCode,
                diagnostics);

        return diagnostics;
    }

    // =========================================================
    // STANDALONE ASSEMBLY
    // =========================================================

    /**
     * Validates one standalone Assembly source file.
     *
     * GNU preprocessed Assembly (.S) may contain
     * C-style block comments.
     *
     * Those comments are removed before processing
     * individual lines.
     */
    private static void validateAssemblyFile(
            String sourceCode,
            List<SiwaDiagnostic> diagnostics) {

        /*
         * Preserve newlines while removing block
         * comments.
         *
         * This is important because marker line
         * numbers must continue matching the
         * original source file.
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
    // INLINE ASSEMBLY
    // =========================================================

    /**
     * Detects and validates GCC-style inline
     * Assembly contained inside C source.
     */
    private static void validateInlineAssembly(
            String sourceCode,
            List<SiwaDiagnostic> diagnostics) {

        Matcher asmMatcher =
                INLINE_ASM_PATTERN.matcher(
                        sourceCode);

        while (asmMatcher.find()) {

            String body =
                    asmMatcher.group(
                            "body");

            String assemblyTemplate =
                    extractAssemblyTemplate(
                            body);

            Matcher stringMatcher =
                    STRING_PATTERN.matcher(
                            assemblyTemplate);

            while (stringMatcher.find()) {

                String assembly =
                        decodeCString(
                                stringMatcher.group(
                                        "text"));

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
     * Extracts only the Assembly template portion
     * from GCC extended asm.
     *
     * Example:
     *
     * asm("add x1, x2, x3" : ...);
     *
     * Only the first string-template part is analyzed
     * as Assembly.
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
             * The first colon outside a C string begins
             * GCC extended-asm operands.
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
    // LINE CLASSIFICATION
    // =========================================================

    /**
     * Classifies and validates one Assembly line.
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
         * A source line may begin with one or more
         * labels before the instruction/directive.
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
         * GNU assembler directive.
         */
        if (token.startsWith(".")) {

            if (syntax.isDirective(
                    token)) {

                return;
            }

            /*
             * Unknown GNU directive.
             *
             * This is not classified as a hardware
             * instruction error because GNU assembler
             * supports directives outside the currently
             * verified SIWA profile.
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
         * GNU pseudo-instruction.
         */
        if (syntax.isPseudoInstruction(
                token)) {

            return;
        }

        /*
         * Real SIWA hardware instruction.
         */
        if (SiwaArchitecture
                .getInstance()
                .getInstructionByName(
                        token) != null) {

            return;
        }

        /*
         * Unsupported Assembly mnemonic.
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
    // COMMENTS
    // =========================================================

    /**
     * Removes C-style block comments from standalone
     * Assembly while preserving every original line
     * separator.
     *
     * Example conceptually:
     *
     * slash-star
     * comment
     * star-slash
     *
     * becomes blank content while its line breaks
     * remain present.
     *
     * This prevents generated startup comments from
     * being interpreted as Assembly instructions and
     * preserves correct marker line numbers.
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
             * Start of a C-style block comment.
             */
            if (!insideBlockComment
                    && current == '/'
                    && next == '*') {

                insideBlockComment =
                        true;

                /*
                 * Keep approximately the same source
                 * width by replacing delimiters with
                 * spaces.
                 */
                result.append(' ');
                result.append(' ');

                index += 2;

                continue;
            }

            /*
             * End of a C-style block comment.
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
                 * Preserve line endings exactly.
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
     * Removes single-line Assembly comments.
     *
     * Supported forms:
     *
     * # comment
     * // comment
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
    // LABELS
    // =========================================================

    /**
     * Removes one or more leading Assembly labels.
     *
     * Examples:
     *
     * loop:
     * _start:
     * .L1:
     * 1:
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
    // C STRING UTILITIES
    // =========================================================

    /**
     * Decodes common escape sequences from a C
     * inline-Assembly string.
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
     * Calculates a one-based source line number
     * for a character offset.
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