/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.validation;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IProject;

import cr.ac.tec.siwa.eclipse.assembly.SiwaAssemblyValidator;

/**
 * Main validation coordinator for SIWA source code.
 */
public final class SiwaValidator {

    private SiwaValidator() {

        // Utility class.
    }

    /**
     * Validates source code when no Eclipse project
     * context is available.
     *
     * This method is kept for compatibility with
     * existing callers.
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
     * Validates source code according to SIWA rules
     * for a specific Eclipse project.
     *
     * The project context is required by the
     * compatibility validation introduced in
     * Stage 14.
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
         * SIWA memory validation.
         */
        diagnostics.addAll(
                MemoryValidator.validate(
                        sourceCode));

        /*
         * SIWA CSR validation.
         */
        diagnostics.addAll(
                CSRValidator.validate(
                        sourceCode));

        /*
         * SIWA functions and libraries validation.
         *
         * Stage 14:
         * The project is passed to the compatibility
         * validator so project-specific registrations
         * can be considered.
         */
        diagnostics.addAll(
                UnsupportedElementValidator.validate(
                        sourceCode,
                        fileExtension,
                        project));

        /*
         * Stage 20.10:
         *
         * Detect C arithmetic operations that require
         * software implementation because the current
         * SIWA hardware profile does not implement the
         * RISC-V M extension.
         *
         * Operations detected:
         *
         * - multiplication (*)
         * - division (/)
         * - remainder (%)
         *
         * These operations are valid C and therefore
         * generate WARNING diagnostics instead of ERROR.
         *
         * GCC may later lower them to software helper
         * routines such as:
         *
         * __mulsi3
         * __divsi3
         * __udivsi3
         * __modsi3
         * __umodsi3
         */
        diagnostics.addAll(
                SoftwareArithmeticValidator.validate(
                        sourceCode,
                        fileExtension));

        /*
         * SIWA assembly validation.
         *
         * Explicit hardware instructions such as:
         *
         * mul
         * div
         * rem
         *
         * remain unsupported because SIWA does not
         * implement the RISC-V M extension.
         */
        diagnostics.addAll(
                SiwaAssemblyValidator.validate(
                        sourceCode,
                        fileExtension));

        return diagnostics;
    }
}