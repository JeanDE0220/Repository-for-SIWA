/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.assembly;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;
import cr.ac.tec.siwa.eclipse.validation.SiwaDiagnostic;
import cr.ac.tec.siwa.eclipse.validation.SiwaDiagnosticType;

/**
 * Validates assembly instructions according to the
 * instruction set supported by SIWA.
 */
public final class SiwaAssemblyValidator {

    /*
     * Detects inline assembly blocks in C code.
     *
     * Examples:
     *
     * asm("addi x5, x0, 1");
     *
     * __asm__ volatile(
     *     "addi x5, x0, 1"
     * );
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

    /*
     * Extracts C string literals from an inline
     * assembly block.
     */
    private static final Pattern STRING_PATTERN =
            Pattern.compile(
                    "\"(?<text>(?:\\\\.|[^\"\\\\])*)\"");

    /*
     * GNU assembler pseudo-instructions.
     *
     * These are intentionally kept separate from
     * the physical SIWA instruction set because the
     * assembler may translate them into one or more
     * real instructions.
     */
    private static final Set<String> PSEUDO_INSTRUCTIONS =
            Set.of(
                    "nop",
                    "li",
                    "mv",
                    "j",
                    "jr",
                    "ret",
                    "call",
                    "la",

                    "csrr",
                    "csrw",
                    "csrs",
                    "csrc",
                    "csrwi",
                    "csrsi",
                    "csrci");

    /**
     * Utility class.
     */
    private SiwaAssemblyValidator() {
        // No instances are required.
    }

    /**
     * Validates assembly according to the source file type.
     *
     * @param sourceCode source code
     * @param fileExtension file extension
     * @return assembly diagnostics
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode,
            String fileExtension) {

        List<SiwaDiagnostic> diagnostics =
                new ArrayList<>();

        /*
         * Standalone assembly file.
         */
        if (fileExtension != null
                && fileExtension.equalsIgnoreCase("s")) {

            validateAssemblyFile(
                    sourceCode,
                    diagnostics);

            return diagnostics;
        }

        /*
         * C or header file:
         * only analyze assembly contained inside
         * asm / __asm__ blocks.
         */
        validateInlineAssembly(
                sourceCode,
                diagnostics);

        return diagnostics;
    }

    /**
     * Validates an entire .S/.s assembly file.
     *
     * @param sourceCode assembly source code
     * @param diagnostics destination diagnostic list
     */
    private static void validateAssemblyFile(
            String sourceCode,
            List<SiwaDiagnostic> diagnostics) {

        String[] lines =
                sourceCode.split("\\R", -1);

        for (int index = 0;
                index < lines.length;
                index++) {

            validateAssemblyLine(
                    lines[index],
                    index + 1,
                    diagnostics);
        }
    }

    /**
     * Finds and validates inline assembly contained
     * inside C source code.
     *
     * Only the assembly template is analyzed.
     *
     * GCC output operands, input operands, constraints
     * and clobbers are intentionally ignored.
     *
     * @param sourceCode C source code
     * @param diagnostics destination diagnostic list
     */
    private static void validateInlineAssembly(
            String sourceCode,
            List<SiwaDiagnostic> diagnostics) {

        Matcher asmMatcher =
                INLINE_ASM_PATTERN.matcher(
                        sourceCode);

        while (asmMatcher.find()) {

            String body =
                    asmMatcher.group("body");

            /*
             * GCC extended assembly normally has
             * this structure:
             *
             * asm(
             *     "assembly template"
             *     : output operands
             *     : input operands
             *     : clobbers
             * );
             *
             * Only the first part is Assembly code.
             */
            String assemblyTemplate =
                    extractAssemblyTemplate(body);

            Matcher stringMatcher =
                    STRING_PATTERN.matcher(
                            assemblyTemplate);

            while (stringMatcher.find()) {

                String assembly =
                        decodeCString(
                                stringMatcher.group("text"));

                int sourceOffset =
                        asmMatcher.start("body")
                        + stringMatcher.start("text");

                int sourceLine =
                        getLineNumber(
                                sourceCode,
                                sourceOffset);

                String[] assemblyLines =
                        assembly.split("\\R", -1);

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
     * Extracts only the assembly template from a GCC
     * extended asm block.
     *
     * The first colon found outside a C string literal
     * marks the beginning of the operand constraints.
     *
     * Example:
     *
     * "csrr %0, mstatus"
     * : "=r"(value)
     *
     * Only:
     *
     * "csrr %0, mstatus"
     *
     * is returned.
     *
     * @param body contents inside asm(...)
     * @return assembly template portion
     */
    private static String extractAssemblyTemplate(
            String body) {

        boolean insideString = false;
        boolean escaped = false;

        for (int index = 0;
                index < body.length();
                index++) {

            char character =
                    body.charAt(index);

            /*
             * Previous character was an escape
             * character inside a string.
             */
            if (escaped) {

                escaped = false;
                continue;
            }

            /*
             * Detect escaped characters inside
             * C strings.
             */
            if (character == '\\'
                    && insideString) {

                escaped = true;
                continue;
            }

            /*
             * Enter or leave a C string literal.
             */
            if (character == '"') {

                insideString =
                        !insideString;

                continue;
            }

            /*
             * In GCC extended asm, a colon outside
             * a string starts the operand section.
             */
            if (character == ':'
                    && !insideString) {

                return body.substring(
                        0,
                        index);
            }
        }

        /*
         * Basic asm without operands.
         */
        return body;
    }

    /**
     * Validates one assembly source line.
     *
     * @param sourceLine assembly line
     * @param lineNumber original source line
     * @param diagnostics destination diagnostic list
     */
    private static void validateAssemblyLine(
            String sourceLine,
            int lineNumber,
            List<SiwaDiagnostic> diagnostics) {

        String line =
                removeComment(sourceLine).trim();

        if (line.isEmpty()) {
            return;
        }

        /*
         * Remove labels such as:
         *
         * start:
         *
         * or:
         *
         * loop: addi x1, x1, 1
         */
        line =
                removeLeadingLabels(line);

        if (line.isEmpty()) {
            return;
        }

        /*
         * Ignore assembler directives:
         *
         * .text
         * .section
         * .globl
         * .align
         * .word
         */
        if (line.startsWith(".")) {
            return;
        }

        String[] parts =
                line.split("\\s+", 2);

        String mnemonic =
                parts[0]
                        .trim()
                        .toLowerCase();

        if (mnemonic.isEmpty()) {
            return;
        }

        /*
         * GNU assembler pseudo-instruction.
         */
        if (PSEUDO_INSTRUCTIONS.contains(
                mnemonic)) {

            return;
        }

        /*
         * Real SIWA instruction.
         */
        if (SiwaArchitecture
                .getInstance()
                .getInstructionByName(
                        mnemonic) != null) {

            return;
        }

        /*
         * Instruction was not found in either the
         * SIWA instruction set or the accepted
         * pseudo-instruction set.
         */
        diagnostics.add(
                new SiwaDiagnostic(
                        SiwaDiagnosticType.ERROR,
                        "SIWA: Assembly instruction '"
                                + mnemonic
                                + "' is not supported "
                                + "by the current SIWA configuration.",
                        lineNumber));
    }

    /**
     * Removes assembly comments from a line.
     *
     * Supported comment forms:
     *
     * # comment
     * // comment
     *
     * @param line assembly line
     * @return line without comment
     */
    private static String removeComment(
            String line) {

        int hashIndex =
                line.indexOf('#');

        if (hashIndex >= 0) {

            line =
                    line.substring(
                            0,
                            hashIndex);
        }

        int slashIndex =
                line.indexOf("//");

        if (slashIndex >= 0) {

            line =
                    line.substring(
                            0,
                            slashIndex);
        }

        return line;
    }

    /**
     * Removes one or more labels from the beginning
     * of an assembly line.
     *
     * @param line assembly line
     * @return assembly line without leading labels
     */
    private static String removeLeadingLabels(
            String line) {

        String result = line;

        while (result.matches(
                "^[A-Za-z_.$][A-Za-z0-9_.$]*:.*")) {

            result =
                    result.replaceFirst(
                            "^[A-Za-z_.$][A-Za-z0-9_.$]*:\\s*",
                            "");
        }

        return result.trim();
    }

    /**
     * Decodes common escape sequences contained
     * in C inline assembly strings.
     *
     * @param text C string contents
     * @return decoded assembly text
     */
    private static String decodeCString(
            String text) {

        return text
                .replace("\\n", "\n")
                .replace("\\t", "\t")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\");
    }

    /**
     * Calculates the source line corresponding
     * to a character offset.
     *
     * @param sourceCode complete source code
     * @param offset character offset
     * @return one-based line number
     */
    private static int getLineNumber(
            String sourceCode,
            int offset) {

        int line = 1;

        for (int index = 0;
                index < offset;
                index++) {

            if (sourceCode.charAt(index)
                    == '\n') {

                line++;
            }
        }

        return line;
    }
}