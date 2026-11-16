/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.validation;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;
import cr.ac.tec.siwa.eclipse.model.SiwaCSR;

/**
 * Verifica el acceso a los registros de control y estado (CSR) de SIWA.
 *
 * Utiliza los metadatos de la arquitectura y una lista estricta de CSR:
 * CURRENT se acepta; LEGACY genera advertencia; NOT_IMPLEMENTED y
 * los identificadores desconocidos generan errores.
 *
 * La validación emplea direcciones arquitectónicas, no índices internos
 * del banco de registros CSR.
 */
public final class CSRValidator {

    /*
     * Patrón de reconocimiento de accesos a registros CSR.
     *
     * Instrucciones hardware:
     *
     * csrrw
     * csrrs
     * csrrc
     * csrrwi
     * csrrsi
     * csrrci
     *
     * Pseudoinstrucciones GNU assembler admitidas:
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
        // Constructor privado de clase utilitaria.
    }

    /**
     * Examina las instrucciones CSR del código fuente y registra diagnósticos.
     *
     * @param sourceCode texto de código fuente que se analizará.
     * @return lista de diagnósticos detectados.
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode) {

        // Diagnósticos de los accesos CSR encontrados en el código.
        List<SiwaDiagnostic> diagnostics =
                new ArrayList<>();

        if (sourceCode == null
                || sourceCode.isBlank()) {

            return diagnostics;
        }

        // Líneas del código fuente para conservar posiciones de diagnóstico.
        String[] lines =
                sourceCode.split(
                        "\\R",
                        -1);

        for (int index = 0;
                index < lines.length;
                index++) {

            // Coincidencias de instrucciones CSR para la línea actual.
            Matcher matcher =
                    CSR_INSTRUCTION_PATTERN.matcher(
                            lines[index]);

            while (matcher.find()) {

                String instruction =
                        matcher
                                .group("instruction")
                                .toLowerCase();

                // Texto de operandos reconocido por la expresión regular.
                String operandsText =
                        matcher.group(
                                "operands");

                // Operandos separados de la instrucción CSR.
                String[] operands =
                        operandsText.split(
                                ",");

                // Operando que identifica el registro CSR que se validará.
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
    // IDENTIFICACIÓN DEL OPERANDO CSR
    // =========================================================

    /**
     * Identifica la posición del operando CSR según la instrucción.
     *
     * @param instruction nombre de la instrucción reconocida.
     * @param operands lista de operandos extraídos del texto.
     * @return operando CSR o {@code null} si faltan operandos.
     */
    private static String extractCSROperand(
            String instruction,
            String[] operands) {

        /*
         * Instrucciones como:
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
         * utilizan el segundo operando como CSR.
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
         * Pseudoinstrucciones como:
         *
         * csrw csr, rs1
         * csrs csr, rs1
         * csrc csr, rs1
         *
         * csrwi csr, imm
         * csrsi csr, imm
         * csrci csr, imm
         *
         * utilizan el primer operando como CSR.
         */
        if (operands.length >= 1) {

            return cleanOperand(
                    operands[0]);
        }

        return null;
    }

    /**
     * Retira caracteres sintácticos residuales de un operando assembly.
     *
     * @param operand texto del operando.
     * @return operando normalizado.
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
    // VALIDACIÓN DE REGISTROS CSR
    // =========================================================

    /**
     * Selecciona la validación por dirección hexadecimal o nombre simbólico.
     *
     * @param csrOperand identificador CSR encontrado.
     * @param line número de línea del acceso.
     * @param diagnostics lista acumulada de diagnósticos.
     */
    private static void validateCSR(
            String csrOperand,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        /*
         * Dirección arquitectónica hexadecimal.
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
         * Nombre simbólico de CSR.
         */
        validateSymbolicCSR(
                csrOperand,
                line,
                diagnostics);
    }

    /**
     * Comprueba una dirección arquitectónica CSR expresada en hexadecimal.
     *
     * @param csrOperand dirección encontrada en el texto.
     * @param line línea de la instrucción.
     * @param diagnostics lista donde se registran errores o advertencias.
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

        // Catálogo de metadatos arquitectónicos del complemento SIWA.
        SiwaArchitecture architecture =
                SiwaArchitecture.getInstance();

        /*
         * Consulta todos los metadatos CSR. El método getCSRByAddress()
         * oculta los registros NOT_IMPLEMENTED y no sirve en este caso.
         */
        // Metadatos del CSR identificado por la dirección.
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
         * Comprueba si se introdujo un índice interno del banco de CSR
         * en lugar de una dirección arquitectónica.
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
         * Rechaza direcciones desconocidas sin reproducir posibles
         * efectos de truncamiento ni alias internos de RTL.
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
     * Verifica un CSR identificado por su nombre simbólico.
     *
     * @param csrName nombre indicado por el código fuente.
     * @param line línea del acceso.
     * @param diagnostics diagnósticos acumulados.
     */
    private static void validateSymbolicCSR(
            String csrName,
            int line,
            List<SiwaDiagnostic> diagnostics) {

        SiwaArchitecture architecture =
                SiwaArchitecture.getInstance();

        /*
         * Consulta los metadatos completos para distinguir un CSR
         * no implementado de un identificador desconocido.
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
    // POLÍTICA DE ESTADOS CSR
    // =========================================================

    /**
     * Aplica la política de estados CSR.
     * CURRENT no genera diagnóstico; LEGACY genera advertencia;
     * NOT_IMPLEMENTED y estados inválidos generan error.
     *
     * @param csr metadatos arquitectónicos del registro.
     * @param displayedOperand texto empleado en el diagnóstico.
     * @param line línea del acceso.
     * @param diagnostics lista acumulada de diagnósticos.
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
                 * CSR actual admitido, sin diagnóstico.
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
    // COMPROBACIÓN DE ÍNDICES INTERNOS
    // =========================================================

    /**
     * Busca un CSR cuyo índice interno coincida con el valor recibido.
     * Se utiliza únicamente para generar un diagnóstico más preciso.
     *
     * @param architecture catálogo arquitectónico SIWA.
     * @param value índice o dirección recibida.
     * @return CSR coincidente o {@code null} si no existe.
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
    // FORMATO DE DIRECCIONES
    // =========================================================

    /**
     * Convierte una dirección CSR a su representación hexadecimal.
     *
     * @param address dirección numérica.
     * @return texto hexadecimal con el formato correspondiente.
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