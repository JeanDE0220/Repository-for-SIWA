/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Performs architectural comparison between a
 * SIWA MiniRV snapshot and a VCS/RTL result.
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
            int matchCount,
            int mismatchCount,
            int notComparableCount,
            List<ComparisonEntry> entries) {

        public DifferentialReport {

            entries =
                    List.copyOf(
                            entries);
        }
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

        validateProjects(
                miniRv,
                vcs);

        List<ComparisonEntry> entries =
                new ArrayList<>();

        compareUnsigned32(
                entries,
                "pc",
                miniRv.pc(),
                vcs.pc(),
                null);

        compareUnsigned32(
                entries,
                "lastInstruction",
                miniRv.lastInstruction(),
                vcs.lastInstruction(),
                null);

        compareBoolean(
                entries,
                "trapPending",
                miniRv.trapPending(),
                vcs.trapPending(),
                null);

        compareRetiredInstructions(
                entries,
                miniRv,
                vcs);

        /*
         * MiniRV increments mtime according to functional backend
         * execution events. VCS/RTL timing must not be assumed to
         * have equivalent semantics.
         */
        entries.add(
                new ComparisonEntry(
                        "mtime",
                        ComparisonStatus.NOT_COMPARABLE,
                        formatLong(
                                miniRv.mtime()),
                        formatLong(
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

        int matches =
                count(
                        entries,
                        ComparisonStatus.MATCH);

        int mismatches =
                count(
                        entries,
                        ComparisonStatus.MISMATCH);

        int notComparable =
                count(
                        entries,
                        ComparisonStatus.NOT_COMPARABLE);

        ComparisonStatus overall;

        if (mismatches > 0) {

            overall =
                    ComparisonStatus.MISMATCH;

        } else if (matches > 0) {

            overall =
                    ComparisonStatus.MATCH;

        } else {

            overall =
                    ComparisonStatus.NOT_COMPARABLE;
        }

        return new DifferentialReport(
                miniRv.project(),
                miniRv.executionId(),
                vcs.executionId(),
                overall,
                matches,
                mismatches,
                notComparable,
                entries);
    }

    private static void validateProjects(
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs) {

        if (!Objects.equals(
                miniRv.project(),
                vcs.project())) {

            throw new IllegalArgumentException(
                    "Los resultados pertenecen a proyectos "
                            + "diferentes. MiniRV=`"
                            + miniRv.project()
                            + "`, VCS=`"
                            + vcs.project()
                            + "`.");
        }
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
                            formatLong(
                                    miniRv.retiredInstructions()),
                            formatLong(
                                    vcs.retiredInstructions()),
                            "At least one backend did not provide "
                                    + "a retired-instruction count."));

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
                            formatLong(
                                    miniRv.retiredInstructions()),
                            formatLong(
                                    vcs.retiredInstructions()),
                            "Retired instructions are compared only "
                                    + "when both backends report the same "
                                    + "stop reason."));

            return;
        }

        compareLong(
                entries,
                "retiredInstructions",
                miniRv.retiredInstructions(),
                vcs.retiredInstructions(),
                null);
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
                                    name),
                    null);
        }
    }

    private static void compareCsrs(
            List<ComparisonEntry> entries,
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs) {

        Set<String> names =
                new TreeSet<>(
                        Comparator.naturalOrder());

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
                                    name),
                    null);
        }
    }

    private static void compareUnsigned32(
            List<ComparisonEntry> entries,
            String field,
            Long miniRv,
            Long vcs,
            String note) {

        if (miniRv == null
                || vcs == null) {

            entries.add(
                    new ComparisonEntry(
                            field,
                            ComparisonStatus.NOT_COMPARABLE,
                            formatUnsigned32(
                                    miniRv),
                            formatUnsigned32(
                                    vcs),
                            note == null
                                    ? "Value unavailable in at least one backend."
                                    : note));

            return;
        }

        ComparisonStatus status =
                Long.compareUnsigned(
                        miniRv,
                        vcs) == 0
                                ? ComparisonStatus.MATCH
                                : ComparisonStatus.MISMATCH;

        entries.add(
                new ComparisonEntry(
                        field,
                        status,
                        formatUnsigned32(
                                miniRv),
                        formatUnsigned32(
                                vcs),
                        note));
    }

    private static void compareLong(
            List<ComparisonEntry> entries,
            String field,
            Long miniRv,
            Long vcs,
            String note) {

        if (miniRv == null
                || vcs == null) {

            entries.add(
                    new ComparisonEntry(
                            field,
                            ComparisonStatus.NOT_COMPARABLE,
                            formatLong(
                                    miniRv),
                            formatLong(
                                    vcs),
                            note));

            return;
        }

        entries.add(
                new ComparisonEntry(
                        field,
                        miniRv.equals(
                                vcs)
                                        ? ComparisonStatus.MATCH
                                        : ComparisonStatus.MISMATCH,
                        miniRv.toString(),
                        vcs.toString(),
                        note));
    }

    private static void compareBoolean(
            List<ComparisonEntry> entries,
            String field,
            Boolean miniRv,
            Boolean vcs,
            String note) {

        if (miniRv == null
                || vcs == null) {

            entries.add(
                    new ComparisonEntry(
                            field,
                            ComparisonStatus.NOT_COMPARABLE,
                            formatBoolean(
                                    miniRv),
                            formatBoolean(
                                    vcs),
                            note == null
                                    ? "Value unavailable in at least one backend."
                                    : note));

            return;
        }

        entries.add(
                new ComparisonEntry(
                        field,
                        miniRv.equals(
                                vcs)
                                        ? ComparisonStatus.MATCH
                                        : ComparisonStatus.MISMATCH,
                        miniRv.toString(),
                        vcs.toString(),
                        note));
    }

    private static int count(
            List<ComparisonEntry> entries,
            ComparisonStatus status) {

        int count =
                0;

        for (ComparisonEntry entry
                : entries) {

            if (entry.status()
                    == status) {

                count++;
            }
        }

        return count;
    }

    public static String formatUnsigned32(
            Long value) {

        if (value == null) {

            return "UNKNOWN";
        }

        return String.format(
                "0x%08X",
                value
                        & 0xFFFFFFFFL);
    }

    private static String formatLong(
            Long value) {

        return value == null
                ? "UNKNOWN"
                : value.toString();
    }

    private static String formatBoolean(
            Boolean value) {

        return value == null
                ? "UNKNOWN"
                : value.toString();
    }
}