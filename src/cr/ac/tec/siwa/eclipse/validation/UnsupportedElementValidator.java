/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.validation;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IProject;

/**
 * Creates SIWA diagnostics for functions and
 * libraries that are not registered as compatible
 * with the current SIWA configuration.
 *
 * Compatibility can come from:
 *
 * 1. The base SIWA configuration.
 * 2. Project-specific compatibility registrations.
 */
public final class UnsupportedElementValidator {

    private UnsupportedElementValidator() {
        // Utility class.
    }

    /**
     * Compatibility method used by callers that do not
     * provide an Eclipse project.
     *
     * Existing code can continue calling:
     *
     * UnsupportedElementValidator.validate(
     *     sourceCode,
     *     fileExtension);
     *
     * @param sourceCode source code
     * @param fileExtension source file extension
     * @return generated diagnostics
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode,
            String fileExtension) {

        return validate(
                sourceCode,
                fileExtension,
                null);
    }

    /**
     * Validates external functions and libraries used
     * by C source code for a specific Eclipse project.
     *
     * This version is used by Stage 14 because the
     * validator must also consider compatibility
     * registrations stored inside the project.
     *
     * @param sourceCode source code
     * @param fileExtension source file extension
     * @param project Eclipse project being analyzed
     * @return generated diagnostics
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode,
            String fileExtension,
            IProject project) {

        List<SiwaDiagnostic> diagnostics =
                new ArrayList<>();

        /*
         * Unsupported-element analysis only applies
         * to C source and header files.
         */
        if (!isCFile(
                fileExtension)) {

            return diagnostics;
        }

        /*
         * Stage 14:
         *
         * The analyzer now receives the current project.
         *
         * This allows it to check:
         *
         * resources/siwa/functions.json
         * resources/siwa/libraries.json
         *
         * together with:
         *
         * Project/.siwa/functions.json
         * Project/.siwa/libraries.json
         */
        List<SiwaUnsupportedElement> elements =
                UnsupportedElementAnalyzer
                        .analyze(
                                sourceCode,
                                project);

        /*
         * Convert unsupported elements into
         * Eclipse SIWA diagnostics.
         */
        for (SiwaUnsupportedElement element
                : elements) {

            String message;

            switch (element.type()) {

                case LIBRARY:

                    message =
                            "SIWA: Library '"
                            + element.name()
                            + "' is not registered as compatible "
                            + "with the current SIWA configuration.";

                    break;

                case FUNCTION:

                    message =
                            "SIWA: Function '"
                            + element.name()
                            + "' is not registered as compatible "
                            + "with the current SIWA configuration.";

                    break;

                default:

                    continue;
            }

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.WARNING,
                            message,
                            element.line()));
        }

        return diagnostics;
    }

    /**
     * Checks whether unsupported-element analysis
     * should be applied to this file.
     *
     * @param extension source file extension
     * @return true for C and header files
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
}