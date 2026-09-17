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

    private static void validateAssemblyFile(
            String sourceCode,
            List<SiwaDiagnostic> diagnostics) {

        String[] lines =
                sourceCode.split(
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
             * We do not classify an unknown directive
             * as a SIWA hardware instruction.
             *
             * The assembler may support additional GNU
             * directives beyond the verified SIWA corpus,
             * therefore this is a WARNING instead of an
             * architectural ERROR.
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
    // COMMENTS / LABELS
    // =========================================================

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