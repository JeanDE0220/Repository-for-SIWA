/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Normalized architectural state produced by an
 * SIWA execution backend.
 */
public record SiwaArchitecturalSnapshot(
        String schema,
        int version,
        String backend,
        String project,
        String executionId,
        String status,
        String stopReason,
        String authoritativeArtifact,
        String elfSha256,
        String binarySha256,
        Long pc,
        Long lastInstruction,
        Long retiredInstructions,
        Long mtime,
        Boolean trapPending,
        Map<String, Long> csrs,
        Map<String, Long> registers) {

    public SiwaArchitecturalSnapshot {

        authoritativeArtifact =
                normalizeText(
                        authoritativeArtifact);

        elfSha256 =
                normalizeHash(
                        elfSha256);

        binarySha256 =
                normalizeHash(
                        binarySha256);

        csrs =
                immutableLongMap(
                        csrs);

        registers =
                immutableLongMap(
                        registers);
    }

    private static String normalizeText(
            String value) {

        if (value == null) {

            return null;
        }

        String normalized =
                value.trim();

        return normalized.isEmpty()
                ? null
                : normalized;
    }

    private static String normalizeHash(
            String value) {

        String normalized =
                normalizeText(
                        value);

        return normalized == null
                ? null
                : normalized.toLowerCase();
    }

    private static Map<String, Long> immutableLongMap(
            Map<String, Long> source) {

        if (source == null
                || source.isEmpty()) {

            return Map.of();
        }

        Map<String, Long> copy =
                new LinkedHashMap<>();

        for (Map.Entry<String, Long> entry
                : source.entrySet()) {

            if (entry.getKey() == null
                    || entry.getValue() == null) {

                continue;
            }

            copy.put(
                    entry.getKey(),
                    entry.getValue());
        }

        return Collections.unmodifiableMap(
                copy);
    }
}