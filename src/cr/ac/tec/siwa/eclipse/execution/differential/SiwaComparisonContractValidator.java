/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import java.io.IOException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Valida que un resultado arquitectónico de VCS corresponda al mismo
 * ejecutable y al mismo punto de ejecución solicitado a partir del snapshot
 * seleccionado de SIWA MiniRV.
 *
 * <p>El contrato comprueba la identidad de los artefactos, el identificador
 * de la ejecución MiniRV de origen, la condición de parada, el PC objetivo y
 * la política declarada por VCS. Los resultados heredados que no contienen
 * {@code comparisonTarget} siguen siendo utilizables, pero el contrato se
 * reporta como {@code NOT_COMPARABLE}.
 */
public final class SiwaComparisonContractValidator {

    /** Analizador JSON utilizado para leer los documentos del contrato. */
    private static final Gson GSON =
            new Gson();

    private SiwaComparisonContractValidator() {
    }

    /**
     * Valida la correspondencia contractual entre un resultado MiniRV y un
     * resultado VCS.
     *
     * @param miniRvFile archivo JSON de SIWA MiniRV
     * @param vcsFile archivo JSON de VCS
     * @return resultado detallado de la validación
     * @throws IOException si alguno de los documentos no puede leerse
     */
    public static ValidationResult validate(
            Path miniRvFile,
            Path vcsFile)
            throws IOException {

        JsonObject miniRv =
                readObject(
                        miniRvFile);

        JsonObject vcs =
                readObject(
                        vcsFile);

        JsonObject comparisonTarget =
                object(
                        vcs,
                        "comparisonTarget");

        if (comparisonTarget == null) {

            List<ValidationEntry> legacyEntries =
                    new ArrayList<>();

            legacyEntries.add(
                    new ValidationEntry(
                            "contract.comparisonTarget",
                            ValidationStatus.NOT_COMPARABLE,
                            "present",
                            "UNKNOWN",
                            "Legacy VCS result without comparisonTarget."));

            return new ValidationResult(
                    ValidationStatus.NOT_COMPARABLE,
                    true,
                    true,
                    List.copyOf(
                            legacyEntries));
        }

        List<ValidationEntry> entries =
                new ArrayList<>();

        boolean[] invalid =
                new boolean[] {
                        false
                };

        validateArtifactIdentity(
                miniRv,
                vcs,
                entries,
                invalid);

        compareRequiredText(
                entries,
                invalid,
                "contract.target.sourceBackend",
                "siwa-minirv",
                string(
                        comparisonTarget,
                        "sourceBackend"),
                "comparisonTarget.sourceBackend must identify SIWA MiniRV.");

        compareRequiredText(
                entries,
                invalid,
                "contract.target.sourceExecutionId",
                string(
                        miniRv,
                        "executionId"),
                string(
                        comparisonTarget,
                        "sourceExecutionId"),
                "The VCS result references a different MiniRV execution.");

        compareRequiredStopReason(
                entries,
                invalid,
                "contract.target.stopReason",
                string(
                        miniRv,
                        "stopReason"),
                string(
                        comparisonTarget,
                        "stopReason"),
                "The requested stop reason does not match the MiniRV snapshot.");

        compareRequiredHex(
                entries,
                invalid,
                "contract.target.pc",
                string(
                        miniRv,
                        "pc"),
                string(
                        comparisonTarget,
                        "pc"),
                "The requested PC does not match the MiniRV snapshot.");

        compareOptionalHex(
                entries,
                invalid,
                "contract.target.lastInstruction",
                string(
                        miniRv,
                        "lastInstruction"),
                string(
                        comparisonTarget,
                        "lastInstruction"),
                "The auxiliary lastInstruction stored in the target "
                        + "does not match the MiniRV snapshot.");

        compareRequiredStopReason(
                entries,
                invalid,
                "contract.actual.stopReason",
                string(
                        comparisonTarget,
                        "stopReason"),
                string(
                        vcs,
                        "stopReason"),
                "VCS did not stop for the requested reason.");

        compareRequiredHex(
                entries,
                invalid,
                "contract.actual.pc",
                string(
                        comparisonTarget,
                        "pc"),
                string(
                        vcs,
                        "pc"),
                "VCS did not capture the requested architectural PC.");

        validatePolicy(
                vcs,
                entries,
                invalid);

        ValidationStatus status =
                invalid[0]
                        ? ValidationStatus.MISMATCH
                        : ValidationStatus.MATCH;

        return new ValidationResult(
                status,
                false,
                !invalid[0],
                List.copyOf(
                        entries));
    }

    /**
     * Comprueba que ambos resultados identifiquen los mismos artefactos
     * ejecutables.
     */
    private static void validateArtifactIdentity(
            JsonObject miniRv,
            JsonObject vcs,
            List<ValidationEntry> entries,
            boolean[] invalid) {

        JsonObject miniIdentity =
                object(
                        miniRv,
                        "artifactIdentity");

        JsonObject vcsIdentity =
                object(
                        vcs,
                        "artifactIdentity");

        compareRequiredText(
                entries,
                invalid,
                "contract.artifact.authoritativeArtifact",
                string(
                        miniIdentity,
                        "authoritativeArtifact"),
                string(
                        vcsIdentity,
                        "authoritativeArtifact"),
                "The authoritative artifact differs between backends.");

        compareRequiredHash(
                entries,
                invalid,
                "contract.artifact.elfSha256",
                string(
                        miniIdentity,
                        "elfSha256"),
                string(
                        vcsIdentity,
                        "elfSha256"),
                "The VCS result does not belong to the same ELF.");

        compareRequiredHash(
                entries,
                invalid,
                "contract.artifact.binarySha256",
                string(
                        miniIdentity,
                        "binarySha256"),
                string(
                        vcsIdentity,
                        "binarySha256"),
                "The VCS result does not belong to the same binary image.");
    }

    /**
     * Verifica la política de comparación declarada por el resultado VCS.
     */
    private static void validatePolicy(
            JsonObject vcs,
            List<ValidationEntry> entries,
            boolean[] invalid) {

        JsonObject policy =
                object(
                        vcs,
                        "comparisonPolicy");

        if (policy == null) {

            addRequiredMissing(
                    entries,
                    invalid,
                    "contract.policy",
                    "comparisonPolicy",
                    "Comparison policy is missing from a modern VCS result.");

            return;
        }

        compareRequiredText(
                entries,
                invalid,
                "contract.policy.stopReasonEquivalence",
                "EXACT",
                string(
                        policy,
                        "stopReasonEquivalence"),
                "Only exact stop-reason equivalence is accepted.");

        compareRequiredBoolean(
                entries,
                invalid,
                "contract.policy.requireTargetPcMatch",
                true,
                bool(
                        policy,
                        "requireTargetPcMatch"),
                "The comparison contract must require the target PC.");

        compareRequiredBoolean(
                entries,
                invalid,
                "contract.policy.mtimeComparable",
                false,
                bool(
                        policy,
                        "mtimeComparable"),
                "mtime must remain non-comparable between MiniRV and RTL.");

        compareRequiredText(
                entries,
                invalid,
                "contract.policy.lastInstructionRole",
                "AUXILIARY",
                string(
                        policy,
                        "lastInstructionRole"),
                "lastInstruction must remain auxiliary in the capture contract.");
    }

    /**
     * Compara un valor textual obligatorio y registra el resultado.
     */
    private static void compareRequiredText(
            List<ValidationEntry> entries,
            boolean[] invalid,
            String field,
            String expected,
            String actual,
            String mismatchNote) {

        String left =
                normalizeText(
                        expected);

        String right =
                normalizeText(
                        actual);

        if (left == null
                || right == null) {

            addRequiredMissing(
                    entries,
                    invalid,
                    field,
                    value(
                            left),
                    mismatchNote);

            return;
        }

        if (left.equals(
                right)) {

            entries.add(
                    new ValidationEntry(
                            field,
                            ValidationStatus.MATCH,
                            left,
                            right,
                            null));

            return;
        }

        invalid[0] =
                true;

        entries.add(
                new ValidationEntry(
                        field,
                        ValidationStatus.MISMATCH,
                        left,
                        right,
                        mismatchNote));
    }

    /**
     * Compara un hash obligatorio después de normalizar su representación.
     */
    private static void compareRequiredHash(
            List<ValidationEntry> entries,
            boolean[] invalid,
            String field,
            String expected,
            String actual,
            String mismatchNote) {

        String left =
                normalizeHash(
                        expected);

        String right =
                normalizeHash(
                        actual);

        if (left == null
                || right == null) {

            addRequiredMissing(
                    entries,
                    invalid,
                    field,
                    value(
                            left),
                    mismatchNote);

            return;
        }

        if (left.equals(
                right)) {

            entries.add(
                    new ValidationEntry(
                            field,
                            ValidationStatus.MATCH,
                            left,
                            right,
                            null));

            return;
        }

        invalid[0] =
                true;

        entries.add(
                new ValidationEntry(
                        field,
                        ValidationStatus.MISMATCH,
                        left,
                        right,
                        mismatchNote));
    }

    /**
     * Compara una condición de parada obligatoria ignorando diferencias de
     * mayúsculas y minúsculas.
     */
    private static void compareRequiredStopReason(
            List<ValidationEntry> entries,
            boolean[] invalid,
            String field,
            String expected,
            String actual,
            String mismatchNote) {

        String left =
                normalizeStopReason(
                        expected);

        String right =
                normalizeStopReason(
                        actual);

        if (left == null
                || right == null) {

            addRequiredMissing(
                    entries,
                    invalid,
                    field,
                    value(
                            left),
                    mismatchNote);

            return;
        }

        if (left.equals(
                right)) {

            entries.add(
                    new ValidationEntry(
                            field,
                            ValidationStatus.MATCH,
                            left,
                            right,
                            null));

            return;
        }

        invalid[0] =
                true;

        entries.add(
                new ValidationEntry(
                        field,
                        ValidationStatus.MISMATCH,
                        left,
                        right,
                        mismatchNote));
    }

    /**
     * Compara un valor hexadecimal obligatorio normalizado a 32 bits.
     */
    private static void compareRequiredHex(
            List<ValidationEntry> entries,
            boolean[] invalid,
            String field,
            String expected,
            String actual,
            String mismatchNote) {

        String left =
                normalizeHex32(
                        expected);

        String right =
                normalizeHex32(
                        actual);

        if (left == null
                || right == null) {

            addRequiredMissing(
                    entries,
                    invalid,
                    field,
                    value(
                            left),
                    mismatchNote);

            return;
        }

        if (left.equals(
                right)) {

            entries.add(
                    new ValidationEntry(
                            field,
                            ValidationStatus.MATCH,
                            left,
                            right,
                            null));

            return;
        }

        invalid[0] =
                true;

        entries.add(
                new ValidationEntry(
                        field,
                        ValidationStatus.MISMATCH,
                        left,
                        right,
                        mismatchNote));
    }

    /**
     * Compara un valor hexadecimal opcional; la ausencia en cualquiera de
     * los lados se reporta como {@code NOT_COMPARABLE}.
     */
    private static void compareOptionalHex(
            List<ValidationEntry> entries,
            boolean[] invalid,
            String field,
            String expected,
            String actual,
            String mismatchNote) {

        String left =
                normalizeHex32(
                        expected);

        String right =
                normalizeHex32(
                        actual);

        if (left == null
                || right == null) {

            entries.add(
                    new ValidationEntry(
                            field,
                            ValidationStatus.NOT_COMPARABLE,
                            value(
                                    left),
                            value(
                                    right),
                            "Optional comparison-target information is unavailable."));

            return;
        }

        if (left.equals(
                right)) {

            entries.add(
                    new ValidationEntry(
                            field,
                            ValidationStatus.MATCH,
                            left,
                            right,
                            null));

            return;
        }

        invalid[0] =
                true;

        entries.add(
                new ValidationEntry(
                        field,
                        ValidationStatus.MISMATCH,
                        left,
                        right,
                        mismatchNote));
    }

    /**
     * Compara un valor booleano obligatorio del contrato.
     */
    private static void compareRequiredBoolean(
            List<ValidationEntry> entries,
            boolean[] invalid,
            String field,
            boolean expected,
            Boolean actual,
            String mismatchNote) {

        if (actual == null) {

            addRequiredMissing(
                    entries,
                    invalid,
                    field,
                    Boolean.toString(
                            expected),
                    mismatchNote);

            return;
        }

        if (expected
                == actual.booleanValue()) {

            entries.add(
                    new ValidationEntry(
                            field,
                            ValidationStatus.MATCH,
                            Boolean.toString(
                                    expected),
                            Boolean.toString(
                                    actual),
                            null));

            return;
        }

        invalid[0] =
                true;

        entries.add(
                new ValidationEntry(
                        field,
                        ValidationStatus.MISMATCH,
                        Boolean.toString(
                                expected),
                        Boolean.toString(
                                actual),
                        mismatchNote));
    }

    /**
     * Registra como discrepancia un campo obligatorio ausente.
     */
    private static void addRequiredMissing(
            List<ValidationEntry> entries,
            boolean[] invalid,
            String field,
            String expected,
            String note) {

        invalid[0] =
                true;

        entries.add(
                new ValidationEntry(
                        field,
                        ValidationStatus.MISMATCH,
                        value(
                                expected),
                        "UNKNOWN",
                        note));
    }

    /**
     * Lee un archivo JSON obligatorio y devuelve su objeto raíz.
     *
     * @throws IOException si el archivo no existe, está vacío o es inválido
     */
    private static JsonObject readObject(
            Path file)
            throws IOException {

        if (file == null
                || !Files.isRegularFile(
                        file)) {

            throw new IOException(
                    "No existe el archivo JSON requerido: "
                            + file);
        }

        try {

            JsonObject root =
                    GSON.fromJson(
                            Files.readString(
                                    file,
                                    StandardCharsets.UTF_8),
                            JsonObject.class);

            if (root == null) {

                throw new IOException(
                        "El archivo JSON está vacío: "
                                + file);
            }

            return root;

        } catch (IOException exception) {

            throw exception;

        } catch (RuntimeException exception) {

            throw new IOException(
                    "JSON inválido: "
                            + file,
                    exception);
        }
    }

    /**
     * Obtiene una propiedad de tipo objeto JSON cuando está disponible.
     */
    private static JsonObject object(
            JsonObject root,
            String property) {

        if (root == null
                || property == null
                || !root.has(
                        property)) {

            return null;
        }

        JsonElement element =
                root.get(
                        property);

        if (element == null
                || element.isJsonNull()
                || !element.isJsonObject()) {

            return null;
        }

        return element.getAsJsonObject();
    }

    /**
     * Obtiene y normaliza una propiedad textual opcional.
     */
    private static String string(
            JsonObject root,
            String property) {

        if (root == null
                || property == null
                || !root.has(
                        property)) {

            return null;
        }

        JsonElement element =
                root.get(
                        property);

        if (element == null
                || element.isJsonNull()) {

            return null;
        }

        try {

            String value =
                    element
                            .getAsString()
                            .trim();

            return value.isBlank()
                    ? null
                    : value;

        } catch (RuntimeException exception) {

            return null;
        }
    }

    /**
     * Obtiene una propiedad booleana opcional.
     */
    private static Boolean bool(
            JsonObject root,
            String property) {

        if (root == null
                || property == null
                || !root.has(
                        property)) {

            return null;
        }

        JsonElement element =
                root.get(
                        property);

        if (element == null
                || element.isJsonNull()) {

            return null;
        }

        try {

            return element.getAsBoolean();

        } catch (RuntimeException exception) {

            return null;
        }
    }

    /**
     * Normaliza texto obligatorio u opcional para las comparaciones.
     */
    private static String normalizeText(
            String value) {

        if (value == null
                || value.isBlank()) {

            return null;
        }

        return value.trim();
    }

    /**
     * Normaliza hashes a minúsculas para compararlos de forma consistente.
     */
    private static String normalizeHash(
            String value) {

        if (value == null
                || value.isBlank()) {

            return null;
        }

        return value
                .trim()
                .toLowerCase(
                        Locale.ROOT);
    }

    /**
     * Normaliza la condición de parada a mayúsculas.
     */
    private static String normalizeStopReason(
            String value) {

        if (value == null
                || value.isBlank()) {

            return null;
        }

        return value
                .trim()
                .toUpperCase(
                        Locale.ROOT);
    }

    /**
     * Convierte una representación hexadecimal a la forma canónica de
     * 32 bits {@code 0xXXXXXXXX}.
     */
    private static String normalizeHex32(
            String value) {

        if (value == null
                || value.isBlank()) {

            return null;
        }

        String normalized =
                value
                        .trim()
                        .toLowerCase(
                                Locale.ROOT);

        if (normalized.startsWith(
                "0x")) {

            normalized =
                    normalized.substring(
                            2);
        }

        try {

            long parsed =
                    Long.parseUnsignedLong(
                            normalized,
                            16);

            if ((parsed
                    & 0xFFFFFFFF00000000L) != 0) {

                return null;
            }

            return String.format(
                    Locale.ROOT,
                    "0x%08X",
                    parsed);

        } catch (NumberFormatException exception) {

            return null;
        }
    }

    /**
     * Representa valores ausentes mediante el texto {@code UNKNOWN}.
     */
    private static String value(
            String value) {

        return value == null
                || value.isBlank()
                        ? "UNKNOWN"
                        : value;
    }

    /** Estados posibles para cada validación del contrato. */
    public enum ValidationStatus {

        MATCH,

        MISMATCH,

        NOT_COMPARABLE
    }

    /**
     * Resultado de comparar un campo individual del contrato.
     */
    public record ValidationEntry(
            String field,
            ValidationStatus status,
            String expectedValue,
            String actualValue,
            String note) {
    }

    /**
     * Resultado global de validar el contrato MiniRV-VCS.
     */
    public record ValidationResult(
            ValidationStatus status,
            boolean legacyMode,
            boolean safeToProceed,
            List<ValidationEntry> entries) {
    }
}