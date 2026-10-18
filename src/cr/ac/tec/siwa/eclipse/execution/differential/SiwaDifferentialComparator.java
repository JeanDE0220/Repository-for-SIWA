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

        /*
         * First establish whether both snapshots belong
         * to the same executable artifacts.
         *
         * Missing identity is tolerated for legacy results.
         * An explicit mismatch is not.
         */
        ComparisonStatus authoritativeArtifactStatus =
                compareText(
                        entries,
                        "artifact.authoritativeArtifact",
                        miniRv.authoritativeArtifact(),
                        vcs.authoritativeArtifact(),
                        false,
                        "Artifact identity is unavailable "
                                + "in at least one backend.",
                        "The backends reference different "
                                + "authoritative artifacts.");

        ComparisonStatus elfStatus =
                compareText(
                        entries,
                        "artifact.elfSha256",
                        miniRv.elfSha256(),
                        vcs.elfSha256(),
                        true,
                        "ELF identity is unavailable "
                                + "in at least one backend.",
                        "The backends reference different "
                                + "ELF artifacts.");

        ComparisonStatus binaryStatus =
                compareText(
                        entries,
                        "artifact.binarySha256",
                        miniRv.binarySha256(),
                        vcs.binarySha256(),
                        true,
                        "Binary identity is unavailable "
                                + "in at least one backend.",
                        "The backends reference different "
                                + "binary artifacts.");

        /*
         * A stop reason is part of the execution
         * correspondence contract.
         */
        ComparisonStatus stopReasonStatus =
                compareText(
                        entries,
                        "execution.stopReason",
                        miniRv.stopReason(),
                        vcs.stopReason(),
                        true,
                        "Stop reason is unavailable "
                                + "in at least one backend.",
                        "The backends stopped for "
                                + "different reasons.");

        String architecturalBlockReason =
                determineArchitecturalBlockReason(
                        authoritativeArtifactStatus,
                        elfStatus,
                        binaryStatus,
                        stopReasonStatus);

        boolean architecturalComparisonAllowed =
                architecturalBlockReason == null;

        if (architecturalComparisonAllowed) {

            compareArchitecturalState(
                    entries,
                    miniRv,
                    vcs);

        } else {

            addBlockedArchitecturalState(
                    entries,
                    miniRv,
                    vcs,
                    architecturalBlockReason);
        }

        /*
         * MiniRV mtime is functional timing and is
         * intentionally never treated as RTL cycles.
         */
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

        } else if (!architecturalComparisonAllowed) {

            /*
             * For example, both artifacts may match but
             * stopReason may be unavailable.
             *
             * Artifact equality alone is not sufficient
             * to claim an architectural MATCH.
             */
            overallStatus =
                    ComparisonStatus.NOT_COMPARABLE;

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

    private static String determineArchitecturalBlockReason(
            ComparisonStatus authoritativeArtifactStatus,
            ComparisonStatus elfStatus,
            ComparisonStatus binaryStatus,
            ComparisonStatus stopReasonStatus) {

        List<String> reasons =
                new ArrayList<>();

        if (authoritativeArtifactStatus
                == ComparisonStatus.MISMATCH
                || elfStatus
                        == ComparisonStatus.MISMATCH
                || binaryStatus
                        == ComparisonStatus.MISMATCH) {

            reasons.add(
                    "Architectural state comparison was skipped "
                            + "because the backends identify "
                            + "different executable artifacts.");
        }

        if (stopReasonStatus
                == ComparisonStatus.MISMATCH) {

            reasons.add(
                    "Architectural state comparison was skipped "
                            + "because the backends stopped "
                            + "for different reasons.");

        } else if (stopReasonStatus
                == ComparisonStatus.NOT_COMPARABLE) {

            reasons.add(
                    "Architectural state comparison was skipped "
                            + "because the stop condition is "
                            + "unavailable in at least one backend.");
        }

        if (reasons.isEmpty()) {

            return null;
        }

        return String.join(
                " ",
                reasons);
    }

    private static void compareArchitecturalState(
            List<ComparisonEntry> entries,
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs) {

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

        compareDecimal(
                entries,
                "retiredInstructions",
                miniRv.retiredInstructions(),
                vcs.retiredInstructions());

        compareRegisters(
                entries,
                miniRv,
                vcs);

        compareCsrs(
                entries,
                miniRv,
                vcs);
    }

    private static void addBlockedArchitecturalState(
            List<ComparisonEntry> entries,
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs,
            String note) {

        addBlockedUnsigned32(
                entries,
                "pc",
                miniRv.pc(),
                vcs.pc(),
                note);

        addBlockedUnsigned32(
                entries,
                "lastInstruction",
                miniRv.lastInstruction(),
                vcs.lastInstruction(),
                note);

        addBlockedBoolean(
                entries,
                "trapPending",
                miniRv.trapPending(),
                vcs.trapPending(),
                note);

        addBlockedDecimal(
                entries,
                "retiredInstructions",
                miniRv.retiredInstructions(),
                vcs.retiredInstructions(),
                note);

        addBlockedRegisters(
                entries,
                miniRv,
                vcs,
                note);

        addBlockedCsrs(
                entries,
                miniRv,
                vcs,
                note);
    }

    private static ComparisonStatus compareText(
            List<ComparisonEntry> entries,
            String field,
            String miniRvValue,
            String vcsValue,
            boolean ignoreCase,
            String unavailableNote,
            String mismatchNote) {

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

            return ComparisonStatus.NOT_COMPARABLE;
        }

        boolean equal =
                ignoreCase
                        ? miniRvValue.equalsIgnoreCase(
                                vcsValue)
                        : miniRvValue.equals(
                                vcsValue);

        ComparisonStatus status =
                equal
                        ? ComparisonStatus.MATCH
                        : ComparisonStatus.MISMATCH;

        entries.add(
                new ComparisonEntry(
                        field,
                        status,
                        miniRvValue,
                        vcsValue,
                        equal
                                ? null
                                : mismatchNote));

        return status;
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

    private static void compareDecimal(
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
                            formatDecimal(
                                    miniRvValue),
                            formatDecimal(
                                    vcsValue),
                            "Value unavailable in at least one backend."));

            return;
        }

        entries.add(
                new ComparisonEntry(
                        field,
                        miniRvValue.longValue()
                                == vcsValue.longValue()
                                        ? ComparisonStatus.MATCH
                                        : ComparisonStatus.MISMATCH,
                        Long.toString(
                                miniRvValue),
                        Long.toString(
                                vcsValue),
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
                csrNames(
                        miniRv,
                        vcs);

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

    private static void addBlockedRegisters(
            List<ComparisonEntry> entries,
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs,
            String note) {

        for (int index = 0;
             index < 32;
             index++) {

            String name =
                    "x"
                            + index;

            addBlockedUnsigned32(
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
                    note);
        }
    }

    private static void addBlockedCsrs(
            List<ComparisonEntry> entries,
            SiwaArchitecturalSnapshot miniRv,
            SiwaArchitecturalSnapshot vcs,
            String note) {

        Set<String> names =
                csrNames(
                        miniRv,
                        vcs);

        for (String name
                : names) {

            addBlockedUnsigned32(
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
                    note);
        }
    }

    private static Set<String> csrNames(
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

        return names;
    }

    private static void addBlockedUnsigned32(
            List<ComparisonEntry> entries,
            String field,
            Long miniRvValue,
            Long vcsValue,
            String note) {

        entries.add(
                new ComparisonEntry(
                        field,
                        ComparisonStatus.NOT_COMPARABLE,
                        formatUnsigned32(
                                miniRvValue),
                        formatUnsigned32(
                                vcsValue),
                        note));
    }

    private static void addBlockedDecimal(
            List<ComparisonEntry> entries,
            String field,
            Long miniRvValue,
            Long vcsValue,
            String note) {

        entries.add(
                new ComparisonEntry(
                        field,
                        ComparisonStatus.NOT_COMPARABLE,
                        formatDecimal(
                                miniRvValue),
                        formatDecimal(
                                vcsValue),
                        note));
    }

    private static void addBlockedBoolean(
            List<ComparisonEntry> entries,
            String field,
            Boolean miniRvValue,
            Boolean vcsValue,
            String note) {

        entries.add(
                new ComparisonEntry(
                        field,
                        ComparisonStatus.NOT_COMPARABLE,
                        formatBoolean(
                                miniRvValue),
                        formatBoolean(
                                vcsValue),
                        note));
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