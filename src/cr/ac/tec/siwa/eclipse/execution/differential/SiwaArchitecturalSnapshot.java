/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Backend-independent architectural state used for
 * differential comparison.
 */
public record SiwaArchitecturalSnapshot(
        String schema,
        int version,
        String backend,
        String project,
        String executionId,
        String status,
        String stopReason,
        Long pc,
        Long lastInstruction,
        Long retiredInstructions,
        Long mtime,
        Boolean trapPending,
        Map<String, Long> csrs,
        Map<String, Long> registers) {

    public SiwaArchitecturalSnapshot {

        csrs =
                csrs == null
                        ? Map.of()
                        : Map.copyOf(
                                new LinkedHashMap<>(
                                        csrs));

        registers =
                registers == null
                        ? Map.of()
                        : Map.copyOf(
                                new LinkedHashMap<>(
                                        registers));
    }
}