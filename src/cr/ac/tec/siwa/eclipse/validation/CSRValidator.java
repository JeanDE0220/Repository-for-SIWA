/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.validation;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;
import cr.ac.tec.siwa.eclipse.model.SiwaCSR;

/**
 * Validates CSR accesses according to the current
 * SIWA architecture metadata.
 *
 * Stage 19.5-B:
 *
 * CSR validation uses a strict architectural whitelist.
 *
 * CURRENT
 *     Valid.
 *
 * LEGACY
 *     Accepted with warning.
 *
 * NOT_IMPLEMENTED
 *     Error.
 *
 * UNKNOWN
 *     Error.
 *
 * The validator always uses the architectural/programming
 * CSR address. Internal SIWA CSR-bank indices are not valid
 * software CSR addresses.
 */
public final class CSRValidator {

    /*
     * Supported CSR access instructions.
     *
     * Hardware instructions:
     *
     * csrrw
     * csrrs
     * csrrc
     * csrrwi
     * csrrsi
     * csrrci
     *
     * GNU assembler pseudo-instructions already
     * recognized by the existing plugin:
     *
     * csrr
     * csrw
     * csrs
     * csrc
     * csrwi
     * csrsi
     * csrci
     */
    private static final Pattern CSR_INSTRUCTION_PATTERN =
            Pattern.compile(
                    "\\b(?<instruction>"
                    + "csrrw|csrrs|csrrc|"
                    + "csrrwi|csrrsi|csrrci|"
                    + "csrr|csrw|csrs|csrc|"
                    + "csrwi|csrsi|csrci"
                    + ")\\b"
                    + "\\s+"
                    + "(?<operands>[^\";\\n]+)",
                    Pattern.CASE_INSENSITIVE);

    private CSRValidator() {
        // Utility class.
    }

    /**
     * Validates CSR accesses found in source code.
     *
     * @param sourceCode source code
     * @return CSR diagnostics
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode) {

        List<SiwaDiagnostic> diagnostics =
                new ArrayList<>();

        if (sourceCode == null
                || sourceCode.isBlank()) {

            return diagnostics;
        }

        String[] lines =
                sourceCode.split(
                        "\\R",
                        -1);

        for (int index = 0;
                index < lines.length;
                index++) {

            Matcher matcher =
                    CSR_INSTRUCTION_PATTERN.matcher(
                            lines[index]);

            while (matcher.find()) {

                String instruction =
                        matcher
                                .group("instruction")
                                .toLowerCase();

                String operandsText =
                        matcher.group(
                                "operands");

                String[] operands =
                        operandsText.split(
                                ",");

                String csrOperand =
                        extractCSROperand(
                                instruction,
                                operands);

                if (csrOperand == null
                        || csrOperand.isBlank()) {

                    continue;
                }

                validateCSR(
                        csrOperand.trim(),
                        index + 1,
                        diagnostics);
            }
        }

        return diagnostics;
    }

    // =========================================================
    // CSR OPERAND LOCATION
    // =========================================================

    /**
     * Determines which operand contains the CSR.
     */
    private static String extractCSROperand(
            String instruction,
            String[] operands) {

        /*
         * Instructions such as:
         *
         * csrrw rd, csr, rs1
         * csrrs rd, csr, rs1
         * csrrc rd, csr, rs1
         *
         * csrrwi rd, csr, imm
         * csrrsi rd, csr, imm
         * csrrci rd, csr, imm
         *
         * csrr rd, csr
         *
         * have the CSR as the second operand.
         */
        if (instruction.equals("csrrw")
                || instruction.equals("csrrs")
                || instruction.equals("csrrc")
                || instruction.equals("csrrwi")
                || instruction.equals("csrrsi")
                || instruction.equals("csrrci")
                || instruction.equals("csrr")) {

            if (operands.length >= 2) {

                return cleanOperand(
                        operands[1]);
            }

            return null;
        }

        /*
         * Pseudo-instructions such as:
         *
         * csrw csr, rs1
         * csrs csr, rs1
         * csrc csr, rs1
         *
         * csrwi csr, imm
         * csrsi csr, imm
         * csrci csr, imm
         *
         * have the CSR as the first operand.
         */
        if (operands.length >= 1) {

            return cleanOperand(
                    operands[0]);
        }

        return null;
    }

    /**
     * Removes syntax characters that may remain
     * around an inline-assembly operand.
     */
    private static String cleanOperand(
            String operand) {

        if (operand == null) {
            return "";
        }

        return operand
                .replace("\"", "")
                .replace(")", "")
                .trim();
    }

    // =========================================================
    // CSR VALIDATION
    // =========================================================

    /**
     * Validates either a hexadecimal architectural
     * CSR address or a symbolic CSR name.
     */
    private static void validateCSR(
            String csrOperand,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        /*
         * Numeric hexadecimal CSR address.
         */
        if (csrOperand.matches(
                "0[xX][0-9a-fA-F]+")) {

            validateNumericCSR(
                    csrOperand,
                    line,
                    diagnostics);

            return;
        }

        /*
         * Symbolic CSR name.
         */
        validateSymbolicCSR(
                csrOperand,
                line,
                diagnostics);
    }

    /**
     * Validates a hexadecimal architectural
     * CSR address.
     */
    private static void validateNumericCSR(
            String csrOperand,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        int address;

        try {

            address =
                    Integer.parseUnsignedInt(
                            csrOperand.substring(2),
                            16);

        } catch (NumberFormatException exception) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: Invalid CSR address "
                                    + csrOperand
                                    + ".",
                            line));

            return;
        }

        SiwaArchitecture architecture =
                SiwaArchitecture.getInstance();

        /*
         * Use complete CSR metadata.
         *
         * This is intentionally NOT getCSRByAddress(),
         * because that compatibility method hides
         * NOT_IMPLEMENTED CSR entries.
         */
        SiwaCSR csr =
                architecture
                        .getCSRMetadataByAddress(
                                address);

        if (csr != null) {

            validateResolvedCSR(
                    csr,
                    formatAddress(
                            address),
                    line,
                    diagnostics);

            return;
        }

        /*
         * The supplied value is not an architectural
         * CSR address.
         *
         * Check whether the user accidentally supplied
         * an internal SIWA CSR-bank index.
         */
        SiwaCSR internalIndexMatch =
                findCSRByInternalIndex(
                        architecture,
                        address);

        if (internalIndexMatch != null) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: CSR address "
                                    + formatAddress(
                                            address)
                                    + " is not a valid "
                                    + "architectural CSR address. "
                                    + "It matches the internal SIWA "
                                    + "index of '"
                                    + internalIndexMatch.getName()
                                    + "'. Use architectural address "
                                    + formatAddress(
                                            internalIndexMatch
                                                    .getArchitecturalAddress())
                                    + " instead.",
                            line));

            return;
        }

        /*
         * Strict whitelist:
         *
         * Unknown CSR addresses are rejected.
         *
         * The plugin intentionally does not reproduce
         * possible RTL truncation/aliasing behavior.
         */
        diagnostics.add(
                new SiwaDiagnostic(
                        SiwaDiagnosticType.ERROR,
                        "SIWA: CSR address "
                                + formatAddress(
                                        address)
                                + " is not recognized by "
                                + "the current SIWA architecture.",
                        line));
    }

    /**
     * Validates a symbolic CSR name.
     */
    private static void validateSymbolicCSR(
            String csrName,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        SiwaArchitecture architecture =
                SiwaArchitecture.getInstance();

        /*
         * Use the complete metadata list so
         * NOT_IMPLEMENTED names can be distinguished
         * from completely unknown names.
         */
        SiwaCSR csr =
                architecture
                        .getCSRMetadataByName(
                                csrName);

        if (csr == null) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: CSR '"
                                    + csrName
                                    + "' is not recognized by "
                                    + "the current SIWA architecture.",
                            line));

            return;
        }

        validateResolvedCSR(
                csr,
                "'"
                        + csr.getName()
                        + "'",
                line,
                diagnostics);
    }

    // =========================================================
    // STATUS POLICY
    // =========================================================

    /**
     * Applies the SIWA CSR status policy.
     *
     * CURRENT
     *     No diagnostic.
     *
     * LEGACY
     *     Warning.
     *
     * NOT_IMPLEMENTED
     *     Error.
     */
    private static void validateResolvedCSR(
            SiwaCSR csr,
            String displayedOperand,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        if (csr == null
                || csr.getStatus() == null) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: CSR "
                                    + displayedOperand
                                    + " has incomplete architecture "
                                    + "metadata.",
                            line));

            return;
        }

        switch (csr.getStatus()) {

            case CURRENT:

                /*
                 * Valid current CSR.
                 */
                return;

            case LEGACY:

                diagnostics.add(
                        new SiwaDiagnostic(
                                SiwaDiagnosticType.WARNING,
                                "SIWA: CSR "
                                        + displayedOperand
                                        + " ('"
                                        + csr.getName()
                                        + "', "
                                        + formatAddress(
                                                csr.getArchitecturalAddress())
                                        + ") is legacy/deprecated "
                                        + "in the current SIWA architecture.",
                                line));

                return;

            case NOT_IMPLEMENTED:

                diagnostics.add(
                        new SiwaDiagnostic(
                                SiwaDiagnosticType.ERROR,
                                "SIWA: CSR "
                                        + displayedOperand
                                        + " ('"
                                        + csr.getName()
                                        + "', "
                                        + formatAddress(
                                                csr.getArchitecturalAddress())
                                        + ") is not implemented "
                                        + "by the current SIWA architecture.",
                                line));

                return;

            default:

                diagnostics.add(
                        new SiwaDiagnostic(
                                SiwaDiagnosticType.ERROR,
                                "SIWA: CSR "
                                        + displayedOperand
                                        + " has an unsupported "
                                        + "architecture status.",
                                line));
        }
    }

    // =========================================================
    // INTERNAL INDEX CHECK
    // =========================================================

    /**
     * Finds a CSR whose SIWA internal bank index
     * matches the supplied value.
     *
     * This method is used only to provide a better
     * diagnostic when a programmer accidentally uses
     * the internal index as the software-visible
     * CSR address.
     */
    private static SiwaCSR findCSRByInternalIndex(
            SiwaArchitecture architecture,
            int value) {

        for (SiwaCSR csr
                : architecture.getAllCSRs()) {

            Integer internalIndex =
                    csr.getInternalIndex();

            if (internalIndex != null
                    && internalIndex == value) {

                return csr;
            }
        }

        return null;
    }

    // =========================================================
    // FORMATTING
    // =========================================================

    /**
     * Formats CSR addresses as the 12-bit style
     * normally used by RISC-V CSR notation.
     */
    private static String formatAddress(
            int address) {

        if (address >= 0
                && address <= 0xFFF) {

            return String.format(
                    "0x%03X",
                    address);
        }

        return String.format(
                "0x%X",
                address);
    }
}