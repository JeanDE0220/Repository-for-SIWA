/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Performs architectural comparison between
 * SIWA MiniRV and VCS normalized snapshots.
 */
public final class SiwaDifferentialComparator {

    public enum ComparisonStatus {

        MATCH,
        MISMATCH,
        NOT_COMPARABLE
    }

    public record ComparisonEntry(
            String field,
            ComparisonStatus status,
            String miniRvValue,
            String vcsValue,
            String note) {
    }

    public record DifferentialReport(
            String project,
            String miniRvExecutionId,
            String vcsExecutionId,
            ComparisonStatus overallStatus,
            long matchCount,
            long mismatchCount,
            long notComparableCount,
            List<ComparisonEntry> entries) {
    }

    private SiwaDifferentialComparator() {
    }

    public static DifferentialReport compare(
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs) {

        Objects.requireNonNull(
                miniRv,
                "miniRv");

        Objects.requireNonNull(
                vcs,
                "vcs");

        validateProject(
                miniRv,
                vcs);

        List<ComparisonEntry> entries =
                new ArrayList<>();

        compareText(
                entries,
                "artifact.authoritativeArtifact",
                miniRv.authoritativeArtifact(),
                vcs.authoritativeArtifact(),
                false,
                "Artifact identity is unavailable in at least one backend.");

        compareText(
                entries,
                "artifact.elfSha256",
                miniRv.elfSha256(),
                vcs.elfSha256(),
                true,
                "ELF identity is unavailable in at least one backend.");

        compareText(
                entries,
                "artifact.binarySha256",
                miniRv.binarySha256(),
                vcs.binarySha256(),
                true,
                "Binary identity is unavailable in at least one backend.");

        compareUnsigned32(
                entries,
                "pc",
                miniRv.pc(),
                vcs.pc());

        compareUnsigned32(
                entries,
                "lastInstruction",
                miniRv.lastInstruction(),
                vcs.lastInstruction());

        compareBoolean(
                entries,
                "trapPending",
                miniRv.trapPending(),
                vcs.trapPending());

        compareRetiredInstructions(
                entries,
                miniRv,
                vcs);

        entries.add(
                new ComparisonEntry(
                        "mtime",
                        ComparisonStatus.NOT_COMPARABLE,
                        formatDecimal(
                                miniRv.mtime()),
                        formatDecimal(
                                vcs.mtime()),
                        "Functional MiniRV timing is not assumed "
                                + "to be equivalent to RTL timing."));

        compareRegisters(
                entries,
                miniRv,
                vcs);

        compareCsrs(
                entries,
                miniRv,
                vcs);

        long matchCount =
                entries
                        .stream()
                        .filter(
                                entry ->
                                        entry.status()
                                                == ComparisonStatus.MATCH)
                        .count();

        long mismatchCount =
                entries
                        .stream()
                        .filter(
                                entry ->
                                        entry.status()
                                                == ComparisonStatus.MISMATCH)
                        .count();

        long notComparableCount =
                entries
                        .stream()
                        .filter(
                                entry ->
                                        entry.status()
                                                == ComparisonStatus.NOT_COMPARABLE)
                        .count();

        ComparisonStatus overallStatus;

        if (mismatchCount > 0) {

            overallStatus =
                    ComparisonStatus.MISMATCH;

        } else if (matchCount > 0) {

            overallStatus =
                    ComparisonStatus.MATCH;

        } else {

            overallStatus =
                    ComparisonStatus.NOT_COMPARABLE;
        }

        return new DifferentialReport(
                miniRv.project(),
                miniRv.executionId(),
                vcs.executionId(),
                overallStatus,
                matchCount,
                mismatchCount,
                notComparableCount,
                List.copyOf(
                        entries));
    }

    private static void validateProject(
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs) {

        if (!Objects.equals(
                miniRv.project(),
                vcs.project())) {

            throw new IllegalArgumentException(
                    "Los resultados pertenecen a proyectos diferentes. "
                            + "MiniRV=`"
                            + miniRv.project()
                            + "`, VCS=`"
                            + vcs.project()
                            + "`.");
        }
    }

    private static void compareText(
            List<ComparisonEntry> entries,
            String field,
            String miniRvValue,
            String vcsValue,
            boolean ignoreCase,
            String unavailableNote) {

        if (miniRvValue == null
                || vcsValue == null) {

            entries.add(
                    new ComparisonEntry(
                            field,
                            ComparisonStatus.NOT_COMPARABLE,
                            text(
                                    miniRvValue),
                            text(
                                    vcsValue),
                            unavailableNote));

            return;
        }

        boolean equal =
                ignoreCase
                        ? miniRvValue.equalsIgnoreCase(
                                vcsValue)
                        : miniRvValue.equals(
                                vcsValue);

        entries.add(
                new ComparisonEntry(
                        field,
                        equal
                                ? ComparisonStatus.MATCH
                                : ComparisonStatus.MISMATCH,
                        miniRvValue,
                        vcsValue,
                        equal
                                ? null
                                : "The backends reference different artifacts."));
    }

    private static void compareUnsigned32(
            List<ComparisonEntry> entries,
            String field,
            Long miniRvValue,
            Long vcsValue) {

        if (miniRvValue == null
                || vcsValue == null) {

            entries.add(
                    new ComparisonEntry(
                            field,
                            ComparisonStatus.NOT_COMPARABLE,
                            formatUnsigned32(
                                    miniRvValue),
                            formatUnsigned32(
                                    vcsValue),
                            "Value unavailable in at least one backend."));

            return;
        }

        long left =
                miniRvValue
                        & 0xFFFFFFFFL;

        long right =
                vcsValue
                        & 0xFFFFFFFFL;

        entries.add(
                new ComparisonEntry(
                        field,
                        left == right
                                ? ComparisonStatus.MATCH
                                : ComparisonStatus.MISMATCH,
                        formatUnsigned32(
                                left),
                        formatUnsigned32(
                                right),
                        null));
    }

    private static void compareBoolean(
            List<ComparisonEntry> entries,
            String field,
            Boolean miniRvValue,
            Boolean vcsValue) {

        if (miniRvValue == null
                || vcsValue == null) {

            entries.add(
                    new ComparisonEntry(
                            field,
                            ComparisonStatus.NOT_COMPARABLE,
                            formatBoolean(
                                    miniRvValue),
                            formatBoolean(
                                    vcsValue),
                            "Value unavailable in at least one backend."));

            return;
        }

        entries.add(
                new ComparisonEntry(
                        field,
                        miniRvValue.equals(
                                vcsValue)
                                        ? ComparisonStatus.MATCH
                                        : ComparisonStatus.MISMATCH,
                        miniRvValue.toString(),
                        vcsValue.toString(),
                        null));
    }

    private static void compareRetiredInstructions(
            List<ComparisonEntry> entries,
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs) {

        if (miniRv.retiredInstructions() == null
                || vcs.retiredInstructions() == null) {

            entries.add(
                    new ComparisonEntry(
                            "retiredInstructions",
                            ComparisonStatus.NOT_COMPARABLE,
                            formatDecimal(
                                    miniRv.retiredInstructions()),
                            formatDecimal(
                                    vcs.retiredInstructions()),
                            "Value unavailable in at least one backend."));

            return;
        }

        if (miniRv.stopReason() == null
                || vcs.stopReason() == null
                || !miniRv
                        .stopReason()
                        .equalsIgnoreCase(
                                vcs.stopReason())) {

            entries.add(
                    new ComparisonEntry(
                            "retiredInstructions",
                            ComparisonStatus.NOT_COMPARABLE,
                            formatDecimal(
                                    miniRv.retiredInstructions()),
                            formatDecimal(
                                    vcs.retiredInstructions()),
                            "Retired instructions are compared only "
                                    + "when both backends report the same stop reason."));

            return;
        }

        long left =
                miniRv.retiredInstructions();

        long right =
                vcs.retiredInstructions();

        entries.add(
                new ComparisonEntry(
                        "retiredInstructions",
                        left == right
                                ? ComparisonStatus.MATCH
                                : ComparisonStatus.MISMATCH,
                        Long.toString(
                                left),
                        Long.toString(
                                right),
                        null));
    }

    private static void compareRegisters(
            List<ComparisonEntry> entries,
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs) {

        for (int index = 0;
             index < 32;
             index++) {

            String name =
                    "x"
                            + index;

            compareUnsigned32(
                    entries,
                    "register."
                            + name,
                    miniRv
                            .registers()
                            .get(
                                    name),
                    vcs
                            .registers()
                            .get(
                                    name));
        }
    }

    private static void compareCsrs(
            List<ComparisonEntry> entries,
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs) {

        Set<String> names =
                new TreeSet<>();

        names.addAll(
                miniRv
                        .csrs()
                        .keySet());

        names.addAll(
                vcs
                        .csrs()
                        .keySet());

        for (String name
                : names) {

            compareUnsigned32(
                    entries,
                    "csr."
                            + name,
                    miniRv
                            .csrs()
                            .get(
                                    name),
                    vcs
                            .csrs()
                            .get(
                                    name));
        }
    }

    private static String formatUnsigned32(
            Long value) {

        if (value == null) {

            return "UNKNOWN";
        }

        return String.format(
                "0x%08X",
                value
                        & 0xFFFFFFFFL);
    }

    private static String formatDecimal(
            Long value) {

        return value == null
                ? "UNKNOWN"
                : Long.toString(
                        value);
    }

    private static String formatBoolean(
            Boolean value) {

        return value == null
                ? "UNKNOWN"
                : value.toString();
    }

    private static String text(
            String value) {

        return value == null
                || value.isBlank()
                        ? "UNKNOWN"
                        : value;
    }
}