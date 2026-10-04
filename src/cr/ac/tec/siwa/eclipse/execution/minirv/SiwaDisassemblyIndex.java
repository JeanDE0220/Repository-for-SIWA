/* Created by: Jean Paul Dobrosky Espinoza */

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
 * Read-only index of the disassembly contained in
 * program.lst.
 *
 * Stage 20.15-I.
 *
 * program.elf remains the authoritative executable.
 * program.lst is used only as a human-readable
 * representation for the Eclipse debug UI.
 */
public final class SiwaDisassemblyIndex {

    /*
     * Typical GNU objdump instruction:
     *
     *   40: 000017b7     lui     a5,0x1
     *
     * or:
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
     * Symbol header:
     *
     * 00000030 <main>:
     */
    private static final Pattern SYMBOL_PATTERN =
            Pattern.compile(
                    "^\\s*[0-9A-Fa-f]+\\s+<[^>]+>:\\s*$");

    private final NavigableMap<Long, Instruction> instructions;

    private final Path listingFile;

    private final String statusMessage;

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

    public static SiwaDisassemblyIndex empty(
            String message) {

        return new SiwaDisassemblyIndex(
                new TreeMap<>(),
                null,
                message);
    }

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
                     * Ignore malformed listing rows.
                     *
                     * program.lst remains a derived
                     * visualization artifact.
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
             * objdump -S interleaves source-level
             * context with decoded instructions.
             *
             * Keep the latest source text and
             * associate it with subsequent
             * instructions until objdump reports
             * another source line.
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

    public boolean isAvailable() {

        return !instructions.isEmpty();
    }

    public int size() {

        return instructions.size();
    }

    public Path getListingFile() {

        return listingFile;
    }

    public String getStatusMessage() {

        return statusMessage;
    }

    public Instruction instructionAt(
            long pc) {

        return instructions.get(
                pc);
    }

    /**
     * Returns a compact description of the
     * instruction whose address equals pc.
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
     * Returns the source context associated with
     * the current instruction by objdump -S.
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
     * Creates a small disassembly window around
     * the current PC.
     *
     * The current instruction is prefixed with:
     *
     * =>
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