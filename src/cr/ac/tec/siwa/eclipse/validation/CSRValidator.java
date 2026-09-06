/* Created by: Jean Paul Dobrosky Espinoza */
package cr.ac.tec.siwa.eclipse.validation;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;
import cr.ac.tec.siwa.eclipse.model.SiwaCSR;

/**
 * Validates CSR accesses according to the SIWA
 * CSR configuration.
 */
public final class CSRValidator {

    /*
     * Supported CSR access instructions.
     *
     * Examples:
     *
     * csrrw x5, 0x01, x6
     * csrr  x5, 0x01
     * csrw  0x04, x5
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

        String[] lines =
                sourceCode.split("\\R", -1);

        for (int index = 0;
                index < lines.length;
                index++) {

            Matcher matcher =
                    CSR_INSTRUCTION_PATTERN.matcher(
                            lines[index]);

            while (matcher.find()) {

                String instruction =
                        matcher.group("instruction")
                               .toLowerCase();

                String operandsText =
                        matcher.group("operands");

                String[] operands =
                        operandsText.split(",");

                String csrOperand =
                        extractCSROperand(
                                instruction,
                                operands);

                if (csrOperand == null) {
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
         * csrr  rd, csr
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
         * Pseudo instructions such as:
         *
         * csrw csr, rs1
         * csrs csr, rs1
         * csrwi csr, value
         *
         * have the CSR as the first operand.
         */
        if (operands.length >= 1) {
            return cleanOperand(
                    operands[0]);
        }

        return null;
    }

    private static String cleanOperand(
            String operand) {

        return operand
                .replace("\"", "")
                .replace(")", "")
                .trim();
    }

    /**
     * Validates either a hexadecimal CSR address
     * or a CSR name.
     */
    private static void validateCSR(
            String csrOperand,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        SiwaArchitecture architecture =
                SiwaArchitecture.getInstance();

        /*
         * Numerical CSR address.
         */
        if (csrOperand.matches(
                "0[xX][0-9a-fA-F]+")) {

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

            SiwaCSR csr =
                    architecture.getCSRByAddress(
                            address);

            if (csr == null) {

                diagnostics.add(
                        new SiwaDiagnostic(
                                SiwaDiagnosticType.ERROR,
                                "SIWA: CSR address "
                                        + csrOperand
                                        + " is not supported "
                                        + "by the current SIWA configuration.",
                                line));
            }

            return;
        }

        /*
         * Symbolic CSR name.
         */
        SiwaCSR csr =
                architecture.getCSRByName(
                        csrOperand);

        if (csr == null) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.WARNING,
                            "SIWA: CSR '"
                                    + csrOperand
                                    + "' is not recognized "
                                    + "by the current SIWA configuration.",
                            line));
        }
    }
}