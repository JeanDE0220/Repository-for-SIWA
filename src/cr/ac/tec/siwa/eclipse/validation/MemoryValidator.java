/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.validation;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion;

/**
 * Validates direct memory accesses according to the
 * SIWA memory map.
 */
public final class MemoryValidator {

    /*
     * Detects hexadecimal addresses used in
     * explicit C pointer casts.
     *
     * Examples:
     *
     * (uint32_t *)0x00001000
     *
     * (volatile uint32_t *)0x00800000
     *
     * (volatile unsigned int *)0x00002020
     *
     * (const unsigned short *)0x00002000
     *
     * (unsigned char *)0x00400000
     */
    private static final Pattern MEMORY_ACCESS_PATTERN =
            Pattern.compile(
                    "\\(\\s*"

                    /*
                     * Qualifiers before the type.
                     */
                    + "(?:(?:volatile|const|restrict)\\s+)*"

                    /*
                     * Supported scalar C types.
                     *
                     * Longer alternatives are placed before
                     * shorter alternatives to avoid partial
                     * matches such as:
                     *
                     * unsigned int
                     *
                     * being interpreted only as:
                     *
                     * unsigned
                     */
                    + "(?<type>"

                    // 8-bit types.
                    + "unsigned\\s+char|"
                    + "signed\\s+char|"
                    + "uint8_t|"
                    + "int8_t|"
                    + "char|"

                    // 16-bit types.
                    + "unsigned\\s+short\\s+int|"
                    + "signed\\s+short\\s+int|"
                    + "unsigned\\s+short|"
                    + "signed\\s+short|"
                    + "short\\s+int|"
                    + "uint16_t|"
                    + "int16_t|"
                    + "short|"

                    // 32-bit types.
                    + "unsigned\\s+long\\s+int|"
                    + "signed\\s+long\\s+int|"
                    + "unsigned\\s+long|"
                    + "signed\\s+long|"
                    + "long\\s+int|"
                    + "unsigned\\s+int|"
                    + "signed\\s+int|"
                    + "uint32_t|"
                    + "int32_t|"
                    + "unsigned|"
                    + "signed|"
                    + "long|"
                    + "int"

                    + ")"

                    /*
                     * Qualifiers are also valid after
                     * the base type.
                     *
                     * Example:
                     *
                     * (unsigned int volatile *)
                     */
                    + "(?:\\s+(?:volatile|const|restrict))*"

                    /*
                     * Pointer and closing cast.
                     */
                    + "\\s*\\*\\s*\\)"

                    /*
                     * Hexadecimal address.
                     */
                    + "\\s*"
                    + "(?<address>"
                    + "0[xX][0-9a-fA-F]+"
                    + ")");

    private MemoryValidator() {
        // Utility class.
    }

    /**
     * Validates all explicit hexadecimal pointer
     * accesses found in the source code.
     *
     * @param sourceCode source code
     * @return generated SIWA diagnostics
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode) {

        List<SiwaDiagnostic> diagnostics =
                new ArrayList<>();

        /*
         * Preserve individual source lines so
         * diagnostics can report the correct line.
         */
        String[] lines =
                sourceCode.split(
                        "\\R",
                        -1);

        for (int index = 0;
                index < lines.length;
                index++) {

            Matcher matcher =
                    MEMORY_ACCESS_PATTERN.matcher(
                            lines[index]);

            while (matcher.find()) {

                /*
                 * Normalize whitespace because
                 * compound C types may contain
                 * multiple spaces.
                 *
                 * Example:
                 *
                 * unsigned    int
                 *
                 * becomes:
                 *
                 * unsigned int
                 */
                String type =
                        normalizeType(
                                matcher.group(
                                        "type"));

                String addressText =
                        matcher.group(
                                "address");

                long address;

                try {

                    address =
                            Long.parseUnsignedLong(
                                    addressText.substring(
                                            2),
                                    16);

                } catch (NumberFormatException exception) {

                    diagnostics.add(
                            new SiwaDiagnostic(
                                    SiwaDiagnosticType.ERROR,
                                    "SIWA: Invalid hexadecimal address "
                                            + addressText
                                            + ".",
                                    index + 1));

                    continue;
                }

                validateAddress(
                        address,
                        addressText,
                        type,
                        index + 1,
                        diagnostics);
            }
        }

        return diagnostics;
    }

    /**
     * Validates an address against the complete
     * SIWA memory architecture.
     */
    private static void validateAddress(
            long address,
            String addressText,
            String type,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        /*
         * The implemented SIWA address space reaches:
         *
         * 0x01FFFFFF
         */
        if (address > 0x01FFFFFFL) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: Address "
                                    + addressText
                                    + " is outside the addressable "
                                    + "memory space.",
                            line));

            return;
        }

        /*
         * Locate the address inside the configured
         * SIWA memory map.
         */
        SiwaMemoryRegion region =
                SiwaArchitecture
                        .getInstance()
                        .getMemoryRegion(
                                address);

        /*
         * Address is inside the SIWA bus range,
         * but no region currently defines it.
         */
        if (region == null) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.WARNING,
                            "SIWA: Address "
                                    + addressText
                                    + " is not defined in the current "
                                    + "SIWA memory map.",
                            line));

            return;
        }

        /*
         * The region exists but is explicitly
         * classified as invalid.
         */
        if (!region.isValid()) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: Address "
                                    + addressText
                                    + " belongs to "
                                    + region.getName()
                                    + ".",
                            line));

            return;
        }

        /*
         * Valid region:
         * verify address alignment according to
         * the type used in the pointer cast.
         */
        validateAlignment(
                address,
                addressText,
                type,
                line,
                diagnostics);
    }

    /**
     * Validates natural alignment for the
     * detected C access type.
     */
    private static void validateAlignment(
            long address,
            String addressText,
            String type,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        int alignment =
                requiredAlignment(
                        type);

        if (address % alignment != 0) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: Address "
                                    + addressText
                                    + " is misaligned for "
                                    + type
                                    + " access.",
                            line));
        }
    }

    /**
     * Returns the required alignment for the
     * detected scalar type.
     *
     * SIWA is currently modeled as a 32-bit
     * architecture, therefore supported accesses
     * are classified as 1, 2 or 4 bytes.
     */
    private static int requiredAlignment(
            String type) {

        String normalized =
                normalizeType(
                        type);

        /*
         * 8-bit types.
         */
        if (normalized.equals(
                "uint8_t")
                || normalized.equals(
                        "int8_t")
                || normalized.equals(
                        "char")
                || normalized.equals(
                        "signed char")
                || normalized.equals(
                        "unsigned char")) {

            return 1;
        }

        /*
         * 16-bit types.
         */
        if (normalized.equals(
                "uint16_t")
                || normalized.equals(
                        "int16_t")
                || normalized.equals(
                        "short")
                || normalized.equals(
                        "short int")
                || normalized.equals(
                        "signed short")
                || normalized.equals(
                        "signed short int")
                || normalized.equals(
                        "unsigned short")
                || normalized.equals(
                        "unsigned short int")) {

            return 2;
        }

        /*
         * Remaining accepted types are treated
         * as 32-bit accesses for the current
         * SIWA RV32 configuration.
         */
        return 4;
    }

    /**
     * Normalizes whitespace in compound C types.
     *
     * Example:
     *
     * "unsigned    int"
     *
     * becomes:
     *
     * "unsigned int"
     */
    private static String normalizeType(
            String type) {

        if (type == null) {
            return "";
        }

        return type.trim()
                .replaceAll(
                        "\\s+",
                        " ");
    }
}