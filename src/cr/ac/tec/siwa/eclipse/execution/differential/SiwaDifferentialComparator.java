/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Realiza la comparación arquitectónica entre snapshots normalizados de
 * SIWA MiniRV y VCS.
 *
 * <p>Antes de comparar el estado arquitectónico, verifica que ambos
 * resultados pertenezcan al mismo proyecto, identifiquen artefactos
 * compatibles y representen una condición de parada comparable. Cuando esas
 * condiciones no se cumplen, los campos arquitectónicos se marcan como
 * {@code NOT_COMPARABLE} en lugar de declarar una coincidencia inválida.
 *
 * <p>El valor {@code mtime} se mantiene deliberadamente fuera de la
 * comparación directa porque el tiempo funcional de MiniRV no se considera
 * equivalente a ciclos RTL.
 */
public final class SiwaDifferentialComparator {

    /** Estados posibles para una comparación diferencial. */
    public enum ComparisonStatus {

        MATCH,
        MISMATCH,
        NOT_COMPARABLE
    }

    /** Resultado de comparar un campo arquitectónico individual. */
    public record ComparisonEntry(
            String field,
            ComparisonStatus status,
            String miniRvValue,
            String vcsValue,
            String note) {
    }

    /**
     * Informe completo de una comparación diferencial MiniRV-VCS.
     */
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

    /**
     * Compara dos snapshots normalizados y genera el informe diferencial.
     *
     * @param miniRv snapshot de SIWA MiniRV
     * @param vcs snapshot de VCS
     * @return informe con coincidencias, discrepancias y campos no comparables
     */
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
         * Primero se establece si ambos snapshots corresponden a los mismos
         * artefactos ejecutables.
         *
         * La ausencia de identidad se tolera para resultados heredados,
         * pero una discrepancia explícita no.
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
         * La condición de parada forma parte del contrato de correspondencia
         * entre ambas ejecuciones.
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
         * mtime de MiniRV representa tiempo funcional y nunca se interpreta
         * directamente como ciclos RTL.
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
             * Por ejemplo, los artefactos pueden coincidir mientras la
             * condición de parada permanece ausente.
             *
             * La igualdad de artefactos por sí sola no es suficiente para
             * declarar una coincidencia arquitectónica.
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

    /**
     * Determina si existe una razón que impida comparar el estado
     * arquitectónico de ambos snapshots.
     */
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

    /**
     * Compara los campos arquitectónicos cuando el contrato permite hacerlo.
     */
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

    /**
     * Registra el estado arquitectónico como no comparable cuando una
     * condición previa bloquea la comparación.
     */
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

    /**
     * Compara valores textuales y registra el estado resultante.
     */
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

    /**
     * Compara dos valores como enteros sin signo de 32 bits.
     */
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

    /** Compara dos valores decimales opcionales. */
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

    /** Compara dos valores booleanos opcionales. */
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

    /** Compara los 32 registros de propósito general. */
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

    /** Compara la unión de nombres CSR presente en ambos snapshots. */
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

    /** Marca los registros como no comparables por una condición previa. */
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

    /** Marca los CSR como no comparables por una condición previa. */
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

    /** Obtiene la unión ordenada de nombres CSR de ambos resultados. */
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

    /** Registra un valor de 32 bits bloqueado como no comparable. */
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

    /** Registra un valor decimal bloqueado como no comparable. */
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

    /** Registra un valor booleano bloqueado como no comparable. */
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

    /**
     * Verifica que ambos snapshots pertenezcan al mismo proyecto.
     */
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

    /** Formatea un valor opcional como hexadecimal de 32 bits. */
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

    /** Formatea un valor decimal opcional. */
    private static String formatDecimal(
            Long value) {

        return value == null
                ? "UNKNOWN"
                : Long.toString(
                        value);
    }

    /** Formatea un valor booleano opcional. */
    private static String formatBoolean(
            Boolean value) {

        return value == null
                ? "UNKNOWN"
                : value.toString();
    }

    /** Sustituye textos ausentes por {@code UNKNOWN}. */
    private static String text(
            String value) {

        return value == null
                || value.isBlank()
                        ? "UNKNOWN"
                        : value;
    }
}