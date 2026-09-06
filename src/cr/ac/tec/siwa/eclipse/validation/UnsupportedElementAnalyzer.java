/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.validation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.resources.IProject;

import cr.ac.tec.siwa.eclipse.compatibility.SiwaCompatibilityService;

/**
 * Analyzes C source code and detects external
 * functions and local libraries that are not
 * registered as compatible with SIWA.
 *
 * Compatibility can come from:
 *
 * 1. The base SIWA configuration.
 * 2. Project-specific compatibility registrations.
 *
 * This class does not create Eclipse diagnostics.
 * It only performs source-code analysis.
 *
 * Both the validator and the graphical interface
 * use this analyzer.
 */
public final class UnsupportedElementAnalyzer {

    /**
     * Detects local/project include files.
     *
     * Example:
     *
     * #include "custom_driver.h"
     *
     * System headers using <...> are intentionally
     * ignored at this stage.
     */
    private static final Pattern LOCAL_INCLUDE_PATTERN =
            Pattern.compile(
                    "^\\s*#\\s*include\\s*\"(?<library>[^\"]+)\"",
                    Pattern.MULTILINE);

    /**
     * Detects ordinary C function calls.
     *
     * Examples:
     *
     * uart_init(
     * custom_function(
     */
    private static final Pattern FUNCTION_CALL_PATTERN =
            Pattern.compile(
                    "\\b(?<name>[A-Za-z_][A-Za-z0-9_]*)"
                            + "\\s*\\(");

    /**
     * Detects function definitions and prototypes.
     *
     * Examples:
     *
     * int helper(void) {
     *
     * void process(int value);
     */
    private static final Pattern FUNCTION_DECLARATION_PATTERN =
            Pattern.compile(
                    "(?m)^\\s*"
                    + "(?:(?:static|extern|inline|const|volatile)\\s+)*"
                    + "(?:"
                    + "void|char|short|int|long|float|double|"
                    + "signed|unsigned|"
                    + "[A-Za-z_][A-Za-z0-9_]*_t"
                    + ")"
                    + "(?:\\s+|\\s*\\*+\\s*)"
                    + "(?<name>[A-Za-z_][A-Za-z0-9_]*)"
                    + "\\s*\\([^;{}]*\\)"
                    + "\\s*(?:;|\\{)");

    /**
     * Detects function-like macros.
     *
     * Example:
     *
     * #define MAX(a, b) ...
     */
    private static final Pattern FUNCTION_MACRO_PATTERN =
            Pattern.compile(
                    "(?m)^\\s*#\\s*define\\s+"
                    + "(?<name>[A-Za-z_][A-Za-z0-9_]*)"
                    + "\\s*\\(");

    /**
     * C constructs that syntactically look like
     * function calls but are part of the language
     * or compiler syntax.
     */
    private static final Set<String> IGNORED_NAMES =
            Set.of(
                    "if",
                    "for",
                    "while",
                    "switch",
                    "sizeof",
                    "_Alignof",
                    "_Static_assert",
                    "asm",
                    "__asm",
                    "__asm__",
                    "volatile",
                    "__volatile__",
                    "__attribute__",
                    "__builtin_offsetof");

    private UnsupportedElementAnalyzer() {
        // Utility class.
    }

    /**
     * Detects unsupported elements when no Eclipse
     * project context is available.
     *
     * This method is kept for compatibility with
     * existing callers.
     *
     * @param sourceCode C source code
     * @return detected unsupported elements
     */
    public static List<SiwaUnsupportedElement> analyze(
            String sourceCode) {

        return analyze(
                sourceCode,
                null);
    }

    /**
     * Detects elements that are not registered
     * as compatible with SIWA for the specified project.
     *
     * @param sourceCode C source code
     * @param project Eclipse project being analyzed
     * @return detected unsupported elements
     */
    public static List<SiwaUnsupportedElement> analyze(
            String sourceCode,
            IProject project) {

        List<SiwaUnsupportedElement> result =
                new ArrayList<>();

        if (sourceCode == null
                || sourceCode.isBlank()) {

            return result;
        }

        /*
         * Libraries are detected using the original
         * source code because include paths occur
         * inside quotation marks.
         */
        analyzeLibraries(
                sourceCode,
                project,
                result);

        /*
         * Remove strings and comments before looking
         * for function calls.
         *
         * This avoids false detections such as:
         *
         * printf("fake_function()");
         *
         * or:
         *
         * // fake_function()
         */
        String cleanSource =
                stripCommentsAndStrings(
                        sourceCode);

        analyzeFunctions(
                cleanSource,
                project,
                result);

        return result;
    }

    /**
     * Detects project/local libraries that are not
     * currently registered as compatible with SIWA.
     */
    private static void analyzeLibraries(
            String sourceCode,
            IProject project,
            List<SiwaUnsupportedElement> result) {

        Matcher matcher =
                LOCAL_INCLUDE_PATTERN.matcher(
                        sourceCode);

        while (matcher.find()) {

            String library =
                    matcher.group(
                            "library");

            /*
             * Stage 14:
             *
             * Compatibility is now checked through
             * SiwaCompatibilityService.
             *
             * The service checks:
             *
             * - base SIWA compatibility
             * - project-specific compatibility
             */
            if (SiwaCompatibilityService
                    .isLibraryCompatible(
                            project,
                            library)) {

                continue;
            }

            result.add(
                    new SiwaUnsupportedElement(
                            SiwaUnsupportedElementType.LIBRARY,
                            library,
                            lineNumber(
                                    sourceCode,
                                    matcher.start())));
        }
    }

    /**
     * Detects external function calls that are
     * neither locally declared nor registered
     * as SIWA-compatible.
     */
    private static void analyzeFunctions(
            String cleanSource,
            IProject project,
            List<SiwaUnsupportedElement> result) {

        Set<String> localFunctions =
                findLocalFunctions(
                        cleanSource);

        Set<String> macros =
                findFunctionMacros(
                        cleanSource);

        /*
         * Prevent duplicate warnings for repeated
         * calls to the same function.
         */
        Set<String> reportedFunctions =
                new HashSet<>();

        Matcher matcher =
                FUNCTION_CALL_PATTERN.matcher(
                        cleanSource);

        while (matcher.find()) {

            String functionName =
                    matcher.group(
                            "name");

            /*
             * Language/compiler constructs.
             */
            if (IGNORED_NAMES.contains(
                    functionName)) {

                continue;
            }

            /*
             * Function defined or declared by the
             * user's own source file.
             */
            if (localFunctions.contains(
                    functionName)) {

                continue;
            }

            /*
             * Function-like macro.
             */
            if (macros.contains(
                    functionName)) {

                continue;
            }

            /*
             * Stage 14:
             *
             * Check both base compatibility and
             * project-specific registrations.
             */
            if (SiwaCompatibilityService
                    .isFunctionCompatible(
                            project,
                            functionName)) {

                continue;
            }

            /*
             * Report one entry per external function
             * name for the current source file.
             */
            if (!reportedFunctions.add(
                    functionName)) {

                continue;
            }

            result.add(
                    new SiwaUnsupportedElement(
                            SiwaUnsupportedElementType.FUNCTION,
                            functionName,
                            lineNumber(
                                    cleanSource,
                                    matcher.start())));
        }
    }

    /**
     * Finds functions defined or declared by
     * the user's own source file.
     */
    private static Set<String> findLocalFunctions(
            String sourceCode) {

        Set<String> functions =
                new HashSet<>();

        Matcher matcher =
                FUNCTION_DECLARATION_PATTERN.matcher(
                        sourceCode);

        while (matcher.find()) {

            functions.add(
                    matcher.group(
                            "name"));
        }

        return functions;
    }

    /**
     * Finds function-like macros.
     */
    private static Set<String> findFunctionMacros(
            String sourceCode) {

        Set<String> macros =
                new HashSet<>();

        Matcher matcher =
                FUNCTION_MACRO_PATTERN.matcher(
                        sourceCode);

        while (matcher.find()) {

            macros.add(
                    matcher.group(
                            "name"));
        }

        return macros;
    }

    /**
     * Replaces comments and string contents with
     * whitespace while preserving line breaks.
     *
     * Preserving line breaks keeps diagnostic line
     * numbers consistent with the original file.
     */
    private static String stripCommentsAndStrings(
            String sourceCode) {

        StringBuilder result =
                new StringBuilder(
                        sourceCode.length());

        boolean lineComment = false;
        boolean blockComment = false;
        boolean string = false;
        boolean character = false;
        boolean escaped = false;

        for (int index = 0;
                index < sourceCode.length();
                index++) {

            char current =
                    sourceCode.charAt(index);

            char next =
                    index + 1 < sourceCode.length()
                            ? sourceCode.charAt(index + 1)
                            : '\0';

            /*
             * Line comment.
             */
            if (lineComment) {

                if (current == '\n') {

                    lineComment = false;
                    result.append('\n');

                } else {

                    result.append(' ');
                }

                continue;
            }

            /*
             * Block comment.
             */
            if (blockComment) {

                if (current == '*'
                        && next == '/') {

                    result.append(' ');
                    result.append(' ');

                    index++;
                    blockComment = false;

                    continue;
                }

                if (current == '\n') {

                    result.append('\n');

                } else {

                    result.append(' ');
                }

                continue;
            }

            /*
             * String literal.
             */
            if (string) {

                if (current == '\n') {

                    result.append('\n');

                } else {

                    result.append(' ');
                }

                if (escaped) {

                    escaped = false;
                    continue;
                }

                if (current == '\\') {

                    escaped = true;
                    continue;
                }

                if (current == '"') {

                    string = false;
                }

                continue;
            }

            /*
             * Character literal.
             */
            if (character) {

                if (current == '\n') {

                    result.append('\n');

                } else {

                    result.append(' ');
                }

                if (escaped) {

                    escaped = false;
                    continue;
                }

                if (current == '\\') {

                    escaped = true;
                    continue;
                }

                if (current == '\'') {

                    character = false;
                }

                continue;
            }

            /*
             * Start line comment.
             */
            if (current == '/'
                    && next == '/') {

                result.append(' ');
                result.append(' ');

                index++;
                lineComment = true;

                continue;
            }

            /*
             * Start block comment.
             */
            if (current == '/'
                    && next == '*') {

                result.append(' ');
                result.append(' ');

                index++;
                blockComment = true;

                continue;
            }

            /*
             * Start string literal.
             */
            if (current == '"') {

                result.append(' ');
                string = true;

                continue;
            }

            /*
             * Start character literal.
             */
            if (current == '\'') {

                result.append(' ');
                character = true;

                continue;
            }

            result.append(
                    current);
        }

        return result.toString();
    }

    /**
     * Calculates a one-based source line.
     */
    private static int lineNumber(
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
