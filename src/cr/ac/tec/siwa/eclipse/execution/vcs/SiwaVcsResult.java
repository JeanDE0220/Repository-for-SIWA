/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.vcs;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Normalized architectural result imported from
 * the external VCS/RTL environment.
 *
 * Values that cannot currently be produced by VCS
 * may remain null.
 */
public final class SiwaVcsResult {

    private final String backend;

    private final String project;

    private final String executionId;

    private final String status;

    private final String stopReason;

    private final Long pc;

    private final Long lastInstruction;

    private final Long retiredInstructions;

    private final Long mtime;

    private final Boolean trapPending;

    private final Map<String, Long> csrs;

    private final Map<String, Long> registers;

    SiwaVcsResult(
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

        this.backend =
                backend;

        this.project =
                project;

        this.executionId =
                executionId;

        this.status =
                status;

        this.stopReason =
                stopReason;

        this.pc =
                pc;

        this.lastInstruction =
                lastInstruction;

        this.retiredInstructions =
                retiredInstructions;

        this.mtime =
                mtime;

        this.trapPending =
                trapPending;

        this.csrs =
                Collections.unmodifiableMap(
                        new LinkedHashMap<>(
                                csrs));

        this.registers =
                Collections.unmodifiableMap(
                        new LinkedHashMap<>(
                                registers));
    }

    public String getBackend() {

        return backend;
    }

    public String getProject() {

        return project;
    }

    public String getExecutionId() {

        return executionId;
    }

    public String getStatus() {

        return status;
    }

    public String getStopReason() {

        return stopReason;
    }

    public Long getPc() {

        return pc;
    }

    public Long getLastInstruction() {

        return lastInstruction;
    }

    public Long getRetiredInstructions() {

        return retiredInstructions;
    }

    public Long getMtime() {

        return mtime;
    }

    public Boolean getTrapPending() {

        return trapPending;
    }

    public Map<String, Long> getCsrs() {

        return csrs;
    }

    public Map<String, Long> getRegisters() {

        return registers;
    }
}