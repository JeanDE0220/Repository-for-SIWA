/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.nio.file.Files;
import java.nio.file.Path;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Validates the filesystem-level integrity of a
 * SIWA executable artifact bundle.
 *
 * Stage 20.14-C.
 *
 * This class deliberately has no Eclipse dependency.
 *
 * It validates artifact availability and structural
 * consistency.
 *
 * SHA-256 values stored inside manifest.json are
 * generated during Stage 20.14-B. Manifest parsing
 * is intentionally not duplicated here.
 */
public final class SiwaExecutableArtifactsValidator {

    private SiwaExecutableArtifactsValidator() {
        // Utility class.
    }

    /**
     * Validates the current common build bundle:
     *
     * ELF
     * BIN
     * MAP
     * LISTING
     * MANIFEST
     *
     * HEX is deliberately not required because its
     * VCS representation has not yet been confirmed.
     */
    public static ValidationResult validateCommonBundle(
            SiwaExecutableArtifacts artifacts) {

        return validate(
                artifacts,
                Set.of(
                        SiwaArtifactKind.ELF,
                        SiwaArtifactKind.BIN,
                        SiwaArtifactKind.MAP,
                        SiwaArtifactKind.LISTING,
                        SiwaArtifactKind.MANIFEST));
    }

    /**
     * Validates an artifact bundle against a selected
     * set of requirements.
     *
     * ELF is always required regardless of the
     * supplied requirement set.
     */
    public static ValidationResult validate(
            SiwaExecutableArtifacts artifacts,
            Set<SiwaArtifactKind> requirements) {

        LinkedHashSet<SiwaArtifactKind> required =
                new LinkedHashSet<>();

        required.add(
                SiwaArtifactKind.ELF);

        if (requirements != null) {

            required.addAll(
                    requirements);
        }

        LinkedHashSet<SiwaArtifactKind> missing =
                new LinkedHashSet<>();

        LinkedHashSet<SiwaArtifactKind> unreadable =
                new LinkedHashSet<>();

        LinkedHashSet<String> issues =
                new LinkedHashSet<>();

        if (artifacts == null) {

            missing.addAll(
                    required);

            issues.add(
                    "SIWA executable artifacts are unavailable.");

            return createResult(
                    false,
                    required,
                    missing,
                    unreadable,
                    issues,
                    "SIWA executable artifact validation failed.");
        }

        for (SiwaArtifactKind kind
                : required) {

            Path path =
                    artifacts.getPath(
                            kind);

            if (path == null
                    || !Files.isRegularFile(
                            path)) {

                missing.add(
                        kind);

                continue;
            }

            if (!Files.isReadable(
                    path)) {

                unreadable.add(
                        kind);
            }
        }

        // =====================================================
        // AUTHORITATIVE ELF
        // =====================================================

        Path authoritative =
                artifacts
                        .getAuthoritativeArtifact();

        if (authoritative == null) {

            issues.add(
                    "The SIWA bundle does not define "
                            + "an authoritative ELF.");
        }

        // =====================================================
        // HEX CONSISTENCY
        // =====================================================

        if (!artifacts.hasHexFile()
                && artifacts.getHexFormat()
                        != SiwaHexFormat.NONE) {

            issues.add(
                    "HEX format is "
                            + artifacts.getHexFormat()
                            + " but no HEX file is present.");
        }

        if (artifacts.hasHexFile()
                && artifacts.getHexFormat()
                        == SiwaHexFormat.NONE) {

            issues.add(
                    "A HEX file is present but its "
                            + "format is NONE.");
        }

        /*
         * UNKNOWN is valid structurally.
         *
         * A backend that requires a particular HEX
         * representation must explicitly reject
         * UNKNOWN itself.
         */

        boolean success =
                missing.isEmpty()
                        && unreadable.isEmpty()
                        && issues.isEmpty();

        String message;

        if (success) {

            message =
                    "SIWA executable artifact bundle "
                            + "is structurally valid.";

        } else {

            StringBuilder builder =
                    new StringBuilder(
                            "SIWA executable artifact "
                                    + "validation failed.");

            if (!missing.isEmpty()) {

                builder.append(
                        " Missing: ");

                builder.append(
                        missing);

                builder.append(
                        ".");
            }

            if (!unreadable.isEmpty()) {

                builder.append(
                        " Unreadable: ");

                builder.append(
                        unreadable);

                builder.append(
                        ".");
            }

            if (!issues.isEmpty()) {

                builder.append(
                        " Issues: ");

                builder.append(
                        issues);
            }

            message =
                    builder.toString();
        }

        return createResult(
                success,
                required,
                missing,
                unreadable,
                issues,
                message);
    }

    private static ValidationResult createResult(
            boolean success,
            Set<SiwaArtifactKind> required,
            Set<SiwaArtifactKind> missing,
            Set<SiwaArtifactKind> unreadable,
            Set<String> issues,
            String message) {

        return new ValidationResult(
                success,
                Collections.unmodifiableSet(
                        new LinkedHashSet<>(
                                required)),
                Collections.unmodifiableSet(
                        new LinkedHashSet<>(
                                missing)),
                Collections.unmodifiableSet(
                        new LinkedHashSet<>(
                                unreadable)),
                List.copyOf(
                        issues),
                message);
    }

    /**
     * Result of one artifact bundle validation.
     */
    public record ValidationResult(
            boolean success,
            Set<SiwaArtifactKind> requiredArtifacts,
            Set<SiwaArtifactKind> missingArtifacts,
            Set<SiwaArtifactKind> unreadableArtifacts,
            List<String> issues,
            String message) {

        public ValidationResult {

            requiredArtifacts =
                    requiredArtifacts == null
                            ? Set.of()
                            : requiredArtifacts;

            missingArtifacts =
                    missingArtifacts == null
                            ? Set.of()
                            : missingArtifacts;

            unreadableArtifacts =
                    unreadableArtifacts == null
                            ? Set.of()
                            : unreadableArtifacts;

            issues =
                    issues == null
                            ? List.of()
                            : List.copyOf(
                                    issues);

            message =
                    message == null
                            ? ""
                            : message;
        }
    }
}