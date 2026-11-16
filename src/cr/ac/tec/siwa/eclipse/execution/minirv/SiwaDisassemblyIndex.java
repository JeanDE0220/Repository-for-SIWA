/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.minirv;

import java.io.IOException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Índice de solo lectura del desensamblado contenido en
 * {@code program.lst}.
 *
 * <p>El archivo {@code program.elf} permanece como ejecutable autoritativo.
 * {@code program.lst} se utiliza únicamente como representación legible
 * para la interfaz de depuración de Eclipse.
 *
 * <p>El índice relaciona direcciones de instrucción con el código máquina,
 * el mnemónico, los operandos y el contexto de fuente intercalado por
 * {@code objdump -S}.
 */
public final class SiwaDisassemblyIndex {

    /*
     * Formato típico de una instrucción producida por GNU objdump:
     *
     *   40: 000017b7     lui     a5,0x1
     *
     * o:
     *
     *   44: 8007a703     lw      a4,-2048(a5) # 800 <a>
     */
    private static final Pattern INSTRUCTION_PATTERN =
            Pattern.compile(
                    "^\\s*"
                            + "([0-9A-Fa-f]+)"
                            + ":\\s+"
                            + "([0-9A-Fa-f]{8})"
                            + "\\s+"
                            + "([^\\s]+)"
                            + "(?:\\s+(.*?))?"
                            + "\\s*$");

    /*
     * Encabezado típico de un símbolo en el listado:
     *
     * 00000030 <main>:
     */
    private static final Pattern SYMBOL_PATTERN =
            Pattern.compile(
                    "^\\s*[0-9A-Fa-f]+\\s+<[^>]+>:\\s*$");

    private final NavigableMap<Long, Instruction> instructions;

    private final Path listingFile;

    private final String statusMessage;

    /**
     * Construye un índice inmutable a partir de instrucciones ya analizadas.
     */
    private SiwaDisassemblyIndex(
            NavigableMap<Long, Instruction> instructions,
            Path listingFile,
            String statusMessage) {

        this.instructions =
                Collections.unmodifiableNavigableMap(
                        new TreeMap<>(
                                instructions));

        this.listingFile =
                listingFile;

        this.statusMessage =
                statusMessage == null
                        ? ""
                        : statusMessage;
    }

    /**
     * Crea un índice vacío con un mensaje descriptivo.
     *
     * @param message motivo por el que no existe contexto disponible
     * @return índice vacío
     */
    public static SiwaDisassemblyIndex empty(
            String message) {

        return new SiwaDisassemblyIndex(
                new TreeMap<>(),
                null,
                message);
    }

    /**
     * Carga e indexa un archivo {@code program.lst}.
     *
     * @param listingFile ruta del listado generado por objdump
     * @return índice de desensamblado; nunca {@code null}
     */
    public static SiwaDisassemblyIndex load(
            Path listingFile) {

        if (listingFile == null) {

            return empty(
                    "program.lst no está asociado "
                            + "con los artefactos actuales.");
        }

        Path normalized =
                listingFile
                        .toAbsolutePath()
                        .normalize();

        if (!Files.isRegularFile(
                normalized)) {

            return new SiwaDisassemblyIndex(
                    new TreeMap<>(),
                    normalized,
                    "program.lst no existe: "
                            + normalized);
        }

        List<String> lines;

        try {

            lines =
                    Files.readAllLines(
                            normalized,
                            StandardCharsets.UTF_8);

        } catch (IOException exception) {

            return new SiwaDisassemblyIndex(
                    new TreeMap<>(),
                    normalized,
                    "No fue posible leer program.lst: "
                            + exception.getMessage());
        }

        TreeMap<Long, Instruction> parsed =
                new TreeMap<>();

        String sourceContext =
                "";

        for (String line
                : lines) {

            Matcher instructionMatcher =
                    INSTRUCTION_PATTERN.matcher(
                            line);

            if (instructionMatcher.matches()) {

                try {

                    long address =
                            Long.parseUnsignedLong(
                                    instructionMatcher.group(1),
                                    16);

                    String machineCode =
                            instructionMatcher.group(2)
                                    .toUpperCase();

                    String mnemonic =
                            instructionMatcher.group(3);

                    String operands =
                            instructionMatcher.group(4);

                    if (operands == null) {

                        operands =
                                "";
                    }

                    parsed.put(
                            address,
                            new Instruction(
                                    address,
                                    machineCode,
                                    mnemonic,
                                    operands.trim(),
                                    sourceContext));

                } catch (NumberFormatException ignored) {

                    /*
                     * Las filas mal formadas se ignoran porque
                     * program.lst es un artefacto derivado destinado
                     * exclusivamente a la visualización.
                     */
                }

                continue;
            }

            String trimmed =
                    line == null
                            ? ""
                            : line.trim();

            if (trimmed.isEmpty()) {

                continue;
            }

            if (SYMBOL_PATTERN
                    .matcher(
                            trimmed)
                    .matches()) {

                continue;
            }

            if (trimmed.startsWith(
                    "Disassembly of section")) {

                continue;
            }

            if (trimmed.contains(
                    "file format")) {

                continue;
            }

            /*
             * objdump -S intercala contexto de código fuente con las
             * instrucciones decodificadas.
             *
             * Se conserva el último texto de fuente encontrado y se asocia
             * con las instrucciones posteriores hasta que objdump informa
             * una nueva línea de fuente.
             */
            sourceContext =
                    trimmed;
        }

        String message;

        if (parsed.isEmpty()) {

            message =
                    "program.lst fue leído, pero no se "
                            + "encontraron instrucciones decodificadas.";

        } else {

            message =
                    parsed.size()
                            + " instrucción(es) indexada(s) "
                            + "desde program.lst.";
        }

        return new SiwaDisassemblyIndex(
                parsed,
                normalized,
                message);
    }

    /**
     * Indica si se indexó al menos una instrucción.
     *
     * @return {@code true} cuando existe desensamblado disponible
     */
    public boolean isAvailable() {

        return !instructions.isEmpty();
    }

    /** @return cantidad de instrucciones indexadas */
    public int size() {

        return instructions.size();
    }

    /** @return archivo de listado normalizado o {@code null} */
    public Path getListingFile() {

        return listingFile;
    }

    /** @return mensaje descriptivo del estado del índice */
    public String getStatusMessage() {

        return statusMessage;
    }

    /**
     * Busca la instrucción situada exactamente en una dirección.
     *
     * @param pc dirección consultada
     * @return instrucción indexada o {@code null}
     */
    public Instruction instructionAt(
            long pc) {

        return instructions.get(
                pc);
    }

    /**
     * Devuelve una descripción compacta de la instrucción cuya dirección
     * coincide con el PC indicado.
     *
     * @param pc contador de programa que se desea consultar
     * @return descripción de la instrucción o un mensaje de ausencia
     */
    public String formatInstructionAt(
            long pc) {

        Instruction instruction =
                instructionAt(
                        pc);

        if (instruction == null) {

            return String.format(
                    "0x%08X  <sin instrucción en program.lst>",
                    pc & 0xFFFFFFFFL);
        }

        return instruction.format();
    }

    /**
     * Obtiene el contexto de fuente que {@code objdump -S} asoció con la
     * instrucción situada en el PC indicado.
     *
     * @param pc contador de programa
     * @return contexto de fuente o {@code "-"} cuando no está disponible
     */
    public String sourceContextAt(
            long pc) {

        Instruction instruction =
                instructionAt(
                        pc);

        if (instruction == null
                || instruction.sourceContext()
                        .isBlank()) {

            return "-";
        }

        return instruction.sourceContext();
    }

    /**
     * Crea una ventana compacta de desensamblado alrededor del PC actual.
     *
     * <p>La instrucción correspondiente al PC se identifica mediante el
     * prefijo {@code =>}.
     *
     * @param pc contador de programa actual
     * @param instructionsBefore cantidad máxima de instrucciones anteriores
     * @param instructionsAfter cantidad máxima de instrucciones posteriores
     * @return texto de contexto listo para mostrar en la interfaz
     */
    public String formatContext(
            long pc,
            int instructionsBefore,
            int instructionsAfter) {

        if (instructions.isEmpty()) {

            return statusMessage;
        }

        Instruction current =
                instructions.get(
                        pc);

        if (current == null) {

            return String.format(
                    "No existe una instrucción decodificada "
                            + "para PC 0x%08X en program.lst.",
                    pc & 0xFFFFFFFFL);
        }

        int before =
                Math.max(
                        0,
                        instructionsBefore);

        int after =
                Math.max(
                        0,
                        instructionsAfter);

        List<Instruction> previous =
                new ArrayList<>();

        var lower =
                instructions.lowerEntry(
                        pc);

        while (lower != null
                && previous.size() < before) {

            previous.add(
                    lower.getValue());

            lower =
                    instructions.lowerEntry(
                            lower.getKey());
        }

        Collections.reverse(
                previous);

        List<Instruction> next =
                new ArrayList<>();

        var higher =
                instructions.higherEntry(
                        pc);

        while (higher != null
                && next.size() < after) {

            next.add(
                    higher.getValue());

            higher =
                    instructions.higherEntry(
                            higher.getKey());
        }

        StringBuilder builder =
                new StringBuilder();

        if (!current.sourceContext()
                .isBlank()) {

            builder.append(
                    "Fuente: ");

            builder.append(
                    current.sourceContext());

            builder.append(
                    System.lineSeparator());

            builder.append(
                    System.lineSeparator());
        }

        for (Instruction instruction
                : previous) {

            builder.append(
                    "   ");

            builder.append(
                    instruction.format());

            builder.append(
                    System.lineSeparator());
        }

        builder.append(
                "=> ");

        builder.append(
                current.format());

        builder.append(
                System.lineSeparator());

        for (Instruction instruction
                : next) {

            builder.append(
                    "   ");

            builder.append(
                    instruction.format());

            builder.append(
                    System.lineSeparator());
        }

        return builder.toString();
    }

    /**
     * Representa una instrucción decodificada del listado de objdump.
     */
    public record Instruction(
            long address,
            String machineCode,
            String mnemonic,
            String operands,
            String sourceContext) {

        public Instruction {

            machineCode =
                    machineCode == null
                            ? ""
                            : machineCode;

            mnemonic =
                    mnemonic == null
                            ? ""
                            : mnemonic;

            operands =
                    operands == null
                            ? ""
                            : operands;

            sourceContext =
                    sourceContext == null
                            ? ""
                            : sourceContext;
        }

        public String format() {

            String instructionText =
                    operands.isBlank()
                            ? mnemonic
                            : mnemonic
                                    + " "
                                    + operands;

            return String.format(
                    "0x%08X  %-8s  %s",
                    address & 0xFFFFFFFFL,
                    machineCode,
                    instructionText);
        }
    }
}