/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.validation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;

import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion.AccessRisk;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion.AccessWidth;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion.AlignmentPolicy;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion.Operation;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion.SpecialAccessSemantic;

/**
 * Validates explicit SIWA memory accesses according
 * to the architecture metadata loaded from memory.json.
 *
 * Stage 19.5-C:
 *
 * The validator no longer contains SIWA address ranges.
 *
 * All architectural information comes from:
 *
 * memory.json
 *     ->
 * SiwaArchitecture
 *     ->
 * SiwaMemoryRegion
 *
 * The validator checks:
 *
 * - mapped / unmapped addresses
 * - valid / invalid regions
 * - access width
 * - natural alignment
 * - read/write permissions
 * - DATA upper-limit RTL peculiarity
 * - SPI special access semantics
 * - single-core invalid address space
 */
public final class MemoryValidator {

    // =========================================================
    // C TYPE REGEX
    // =========================================================

    /**
     * Scalar C types currently understood by the
     * memory validator.
     */
    private static final String C_TYPE_PATTERN =

            "(?:"

            // 8-bit
            + "unsigned\\s+char|"
            + "signed\\s+char|"
            + "uint8_t|"
            + "int8_t|"
            + "char|"

            // 16-bit
            + "unsigned\\s+short\\s+int|"
            + "signed\\s+short\\s+int|"
            + "unsigned\\s+short|"
            + "signed\\s+short|"
            + "short\\s+int|"
            + "uint16_t|"
            + "int16_t|"
            + "short|"

            // 32-bit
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

            + ")";

    // =========================================================
    // EXPLICIT POINTER CAST
    // =========================================================

    /**
     * Detects hexadecimal addresses used in explicit
     * pointer casts.
     *
     * Examples:
     *
     * (volatile uint32_t *)0x00000800
     *
     * (uint16_t *)0x00001FFE
     *
     * (volatile uint8_t *)0x00800000
     */
    private static final Pattern MEMORY_ACCESS_PATTERN =
            Pattern.compile(

                    "\\(\\s*"

                    /*
                     * Qualifiers before the type.
                     */
                    + "(?:(?:volatile|const|restrict)\\s+)*"

                    + "(?<type>"
                    + C_TYPE_PATTERN
                    + ")"

                    /*
                     * Qualifiers may also appear
                     * after the base type.
                     */
                    + "(?:\\s+(?:volatile|const|restrict))*"

                    /*
                     * Pointer and end of cast.
                     */
                    + "\\s*\\*\\s*\\)"

                    /*
                     * Address.
                     */
                    + "\\s*"

                    + "(?<address>"
                    + "0[xX][0-9a-fA-F]+"
                    + ")");

    // =========================================================
    // POINTER DECLARATION
    // =========================================================

    /**
     * Detects a named pointer initialized from an
     * explicit SIWA address.
     *
     * Example:
     *
     * volatile uint8_t *spi =
     *     (volatile uint8_t *)0x00800000;
     *
     * The declaration is used so later expressions such
     * as:
     *
     * *spi = 1;
     *
     * can be associated with the original address,
     * access width and memory region.
     */
    private static final Pattern POINTER_DECLARATION_PATTERN =
            Pattern.compile(

                    "(?:(?:volatile|const|restrict|static)\\s+)*"

                    + "(?<declType>"
                    + C_TYPE_PATTERN
                    + ")"

                    + "(?:\\s+(?:volatile|const|restrict))*"

                    + "\\s*\\*\\s*"

                    + "(?<variable>"
                    + "[A-Za-z_][A-Za-z0-9_]*"
                    + ")"

                    + "\\s*=\\s*"

                    + "\\(\\s*"

                    + "(?:(?:volatile|const|restrict)\\s+)*"

                    + "(?<castType>"
                    + C_TYPE_PATTERN
                    + ")"

                    + "(?:\\s+(?:volatile|const|restrict))*"

                    + "\\s*\\*\\s*\\)"

                    + "\\s*"

                    + "(?<address>"
                    + "0[xX][0-9a-fA-F]+"
                    + ")"

                    + "\\s*;?");

    private MemoryValidator() {
        // Utility class.
    }

    // =========================================================
    // VALIDATION ENTRY POINT
    // =========================================================

    /**
     * Validates all explicit SIWA memory mappings and
     * known pointer dereferences contained in the source.
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode) {

        List<SiwaDiagnostic> diagnostics =
                new ArrayList<>();

        if (sourceCode == null
                || sourceCode.isBlank()) {

            return diagnostics;
        }

        /*
         * Map pointer variables to the architectural
         * address they reference.
         *
         * Example:
         *
         * spi -> 0x00800000 / BYTE
         */
        Map<String, PointerBinding> pointerBindings =
                collectPointerBindings(
                        sourceCode);

        String[] lines =
                sourceCode.split(
                        "\\R",
                        -1);

        for (int index = 0;
                index < lines.length;
                index++) {

            String line =
                    lines[index];

            /*
             * First validate every explicit hexadecimal
             * pointer cast.
             */
            validateExplicitMappings(
                    line,
                    index + 1,
                    diagnostics);

            /*
             * Then validate actual reads/writes made
             * through known pointers.
             */
            validatePointerOperations(
                    line,
                    index + 1,
                    pointerBindings,
                    diagnostics);
        }

        return diagnostics;
    }

    // =========================================================
    // EXPLICIT ADDRESS VALIDATION
    // =========================================================

    private static void validateExplicitMappings(
            String sourceLine,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        Matcher matcher =
                MEMORY_ACCESS_PATTERN.matcher(
                        sourceLine);

        while (matcher.find()) {

            String type =
                    normalizeType(
                            matcher.group(
                                    "type"));

            String addressText =
                    matcher.group(
                            "address");

            Long address =
                    parseAddress(
                            addressText,
                            line,
                            diagnostics);

            if (address == null) {

                continue;
            }

            validateAddressMapping(
                    address,
                    addressText,
                    type,
                    line,
                    diagnostics);
        }
    }

    /**
     * Validates an explicit pointer mapping.
     *
     * At this point a cast does not necessarily imply
     * a READ or WRITE, so permissions are checked later
     * when an actual dereference is detected.
     */
    private static void validateAddressMapping(
            long address,
            String addressText,
            String type,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        SiwaMemoryRegion region =
                SiwaArchitecture
                        .getInstance()
                        .getMemoryRegion(
                                address);

        /*
         * The architecture model should normally cover
         * the complete 32-bit range.
         */
        if (region == null) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: Address "
                                    + addressText
                                    + " is not represented "
                                    + "by the current SIWA "
                                    + "memory architecture.",
                            line));

            return;
        }

        /*
         * Explicitly invalid architecture regions.
         */
        if (!region.isValid()) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: Address "
                                    + addressText
                                    + " belongs to invalid region '"
                                    + region.getName()
                                    + "'.",
                            line));

            return;
        }

        AccessWidth accessWidth =
                accessWidthForType(
                        type);

        /*
         * Check whether the region supports the
         * requested access width.
         */
        validateSupportedWidth(
                region,
                accessWidth,
                addressText,
                type,
                line,
                diagnostics);

        /*
         * Natural alignment applies only when defined
         * by the architecture metadata.
         */
        validateAlignment(
                region,
                address,
                addressText,
                type,
                accessWidth,
                line,
                diagnostics);

        /*
         * Preserve the architectural DATA end at
         * 0x1FFF while documenting the behavior of
         * the current RTL.
         */
        validateKnownAddressIssues(
                region,
                address,
                addressText,
                accessWidth,
                line,
                diagnostics);
    }

    // =========================================================
    // POINTER BINDINGS
    // =========================================================

    /**
     * Collects pointer declarations that can later be
     * associated with READ/WRITE operations.
     */
    private static Map<String, PointerBinding>
            collectPointerBindings(
                    String sourceCode) {

        Map<String, PointerBinding> bindings =
                new HashMap<>();

        String[] lines =
                sourceCode.split(
                        "\\R",
                        -1);

        for (int index = 0;
                index < lines.length;
                index++) {

            Matcher matcher =
                    POINTER_DECLARATION_PATTERN.matcher(
                            lines[index]);

            while (matcher.find()) {

                String variable =
                        matcher.group(
                                "variable");

                String type =
                        normalizeType(
                                matcher.group(
                                        "castType"));

                String addressText =
                        matcher.group(
                                "address");

                try {

                    long address =
                            Long.parseUnsignedLong(
                                    addressText.substring(2),
                                    16);

                    bindings.put(
                            variable,
                            new PointerBinding(
                                    variable,
                                    type,
                                    accessWidthForType(
                                            type),
                                    address,
                                    addressText));

                } catch (NumberFormatException exception) {

                    /*
                     * Invalid addresses are already
                     * reported by explicit mapping
                     * validation.
                     */
                }
            }
        }

        return bindings;
    }

    // =========================================================
    // POINTER READ / WRITE
    // =========================================================

    /**
     * Looks for actual dereferences of known explicit
     * SIWA pointers.
     */
    private static void validatePointerOperations(
            String sourceLine,
            int line,
            Map<String, PointerBinding> bindings,
            List<SiwaDiagnostic> diagnostics) {

        for (PointerBinding binding
                : bindings.values()) {

            String variable =
                    Pattern.quote(
                            binding.variable());

            /*
             * WRITE:
             *
             * *spi = value;
             */
            Pattern writePattern =
                    Pattern.compile(
                            "\\*\\s*"
                                    + variable
                                    + "\\s*=");

            if (writePattern
                    .matcher(sourceLine)
                    .find()) {

                validateOperation(
                        binding,
                        Operation.WRITE,
                        line,
                        diagnostics);
            }

            /*
             * READ:
             *
             * value = *spi;
             * return *spi;
             *
             * This is intentionally conservative.
             * More advanced C parsing belongs to a
             * later AST-based enhancement.
             */
            Pattern readPattern =
                    Pattern.compile(
                            "(?:=|return\\s+|\\(|,)\\s*"
                                    + "\\*\\s*"
                                    + variable
                                    + "\\b");

            if (readPattern
                    .matcher(sourceLine)
                    .find()) {

                /*
                 * Avoid treating:
                 *
                 * *spi = value
                 *
                 * as both a WRITE and a READ.
                 */
                if (!writePattern
                        .matcher(sourceLine)
                        .find()) {

                    validateOperation(
                            binding,
                            Operation.READ,
                            line,
                            diagnostics);
                }
            }
        }
    }

    /**
     * Validates an actual READ or WRITE operation.
     */
    private static void validateOperation(
            PointerBinding binding,
            Operation operation,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        SiwaMemoryRegion region =
                SiwaArchitecture
                        .getInstance()
                        .getMemoryRegion(
                                binding.address());

        if (region == null) {

            return;
        }

        if (!region.isValid()) {

            /*
             * The explicit mapping already reports the
             * invalid region.
             */
            return;
        }

        /*
         * Permission check.
         */
        if (operation == Operation.READ
                && !region.isReadable()) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: READ access to "
                                    + binding.addressText()
                                    + " is not permitted in region '"
                                    + region.getName()
                                    + "'.",
                            line));

            return;
        }

        if (operation == Operation.WRITE
                && !region.isWritable()) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: WRITE access to "
                                    + binding.addressText()
                                    + " is not permitted in region '"
                                    + region.getName()
                                    + "'.",
                            line));

            return;
        }

        /*
         * Endpoint-specific behavior.
         *
         * The most important current example is SPI,
         * where access width selects the device-side
         * command.
         */
        validateSpecialAccessSemantic(
                region,
                operation,
                binding.accessWidth(),
                binding.addressText(),
                line,
                diagnostics);
    }

    // =========================================================
    // ACCESS WIDTH
    // =========================================================

    private static void validateSupportedWidth(
            SiwaMemoryRegion region,
            AccessWidth accessWidth,
            String addressText,
            String type,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        if (region.getAccessWidths().isEmpty()) {

            return;
        }

        if (!region
                .getAccessWidths()
                .contains(
                        accessWidth)) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: "
                                    + accessWidth
                                    + " access through type '"
                                    + type
                                    + "' is not supported at "
                                    + addressText
                                    + " in region '"
                                    + region.getName()
                                    + "'.",
                            line));
        }
    }

    // =========================================================
    // ALIGNMENT
    // =========================================================

    private static void validateAlignment(
            SiwaMemoryRegion region,
            long address,
            String addressText,
            String type,
            AccessWidth accessWidth,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        if (region.getAlignmentPolicy()
                != AlignmentPolicy.NATURAL_BY_WIDTH) {

            return;
        }

        int alignment =
                switch (accessWidth) {

                    case BYTE ->
                        1;

                    case HALFWORD ->
                        2;

                    case WORD ->
                        4;
                };

        if (address % alignment != 0) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: Address "
                                    + addressText
                                    + " is misaligned for "
                                    + type
                                    + " ("
                                    + accessWidth
                                    + ") access.",
                            line));
        }
    }

    // =========================================================
    // KNOWN RTL ADDRESS ISSUES
    // =========================================================

    /**
     * Applies address-specific architecture metadata
     * without rewriting the declared memory map.
     */
    private static void validateKnownAddressIssues(
            SiwaMemoryRegion region,
            long address,
            String addressText,
            AccessWidth accessWidth,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        /*
         * DATA_UPPER_LIMIT_OFF_BY_ONE
         *
         * The declared architectural DATA region still
         * ends at 0x1FFF.
         *
         * However, the current RTL uses:
         *
         * address >= DATA_UPPER_LIMIT
         *
         * and therefore rejects an access whose starting
         * address is exactly 0x1FFF.
         */
        boolean hasUpperLimitIssue =
                region.getKnownIssues()
                        .stream()
                        .anyMatch(issue ->
                                "DATA_UPPER_LIMIT_OFF_BY_ONE"
                                        .equalsIgnoreCase(
                                                issue.getId()));

        if (hasUpperLimitIssue
                && address
                        == region.getDeclaredEnd()) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: Access starting at "
                                    + addressText
                                    + " reaches the declared DATA "
                                    + "upper limit, but the current "
                                    + "RTL rejects an access whose "
                                    + "starting address is exactly "
                                    + formatAddress(
                                            region.getDeclaredEnd())
                                    + ". The architectural map "
                                    + "remains unchanged.",
                            line));
        }
    }

    // =========================================================
    // SPECIAL ENDPOINT SEMANTICS
    // =========================================================

    private static void validateSpecialAccessSemantic(
            SiwaMemoryRegion region,
            Operation operation,
            AccessWidth accessWidth,
            String addressText,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        for (SpecialAccessSemantic semantic
                : region.getSpecialAccessSemantics()) {

            if (semantic.getOperation()
                    != operation) {

                continue;
            }

            if (semantic.getAccessWidth()
                    != accessWidth) {

                continue;
            }

            /*
             * NORMAL operations need no warning.
             */
            if (semantic.getRisk()
                    == AccessRisk.NORMAL) {

                return;
            }

            SiwaDiagnosticType diagnosticType =
                    semantic.getRisk()
                            == AccessRisk.DESTRUCTIVE
                                    ? SiwaDiagnosticType.WARNING
                                    : SiwaDiagnosticType.INFO;

            diagnostics.add(
                    new SiwaDiagnostic(
                            diagnosticType,
                            "SIWA: "
                                    + region.getName()
                                    + " "
                                    + operation
                                    + " using "
                                    + accessWidth
                                    + " access at "
                                    + addressText
                                    + " maps to endpoint operation "
                                    + "'"
                                    + semantic.getSemantic()
                                    + "'"
                                    + (semantic.getRisk()
                                            == AccessRisk.DESTRUCTIVE
                                                    ? " and is destructive."
                                                    : "."),
                            line));

            return;
        }
    }

    // =========================================================
    // ADDRESS PARSING
    // =========================================================

    private static Long parseAddress(
            String addressText,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        try {

            return Long.parseUnsignedLong(
                    addressText.substring(2),
                    16);

        } catch (NumberFormatException exception) {

            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.ERROR,
                            "SIWA: Invalid hexadecimal address "
                                    + addressText
                                    + ".",
                            line));

            return null;
        }
    }

    // =========================================================
    // C TYPE -> ACCESS WIDTH
    // =========================================================

    private static AccessWidth accessWidthForType(
            String type) {

        String normalized =
                normalizeType(
                        type);

        /*
         * 8-bit.
         */
        if (normalized.equals("uint8_t")
                || normalized.equals("int8_t")
                || normalized.equals("char")
                || normalized.equals("signed char")
                || normalized.equals("unsigned char")) {

            return AccessWidth.BYTE;
        }

        /*
         * 16-bit.
         */
        if (normalized.equals("uint16_t")
                || normalized.equals("int16_t")
                || normalized.equals("short")
                || normalized.equals("short int")
                || normalized.equals("signed short")
                || normalized.equals("signed short int")
                || normalized.equals("unsigned short")
                || normalized.equals("unsigned short int")) {

            return AccessWidth.HALFWORD;
        }

        /*
         * Remaining accepted scalar types are treated
         * as 32-bit accesses for the current RV32/ILP32
         * SIWA profile.
         */
        return AccessWidth.WORD;
    }

    private static String normalizeType(
            String type) {

        if (type == null) {

            return "";
        }

        return type
                .trim()
                .replaceAll(
                        "\\s+",
                        " ");
    }

    // =========================================================
    // FORMATTING
    // =========================================================

    private static String formatAddress(
            long address) {

        return String.format(
                "0x%08X",
                address);
    }

    // =========================================================
    // POINTER BINDING
    // =========================================================

    /**
     * Internal representation of a C pointer whose
     * value maps directly to one SIWA address.
     */
    private record PointerBinding(
            String variable,
            String type,
            AccessWidth accessWidth,
            long address,
            String addressText) {
    }
}