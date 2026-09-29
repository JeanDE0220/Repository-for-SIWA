/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.nio.file.Path;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Backend-independent SIWA execution request.
 *
 * Stage 20.14-A.
 *
 * This class deliberately contains no Eclipse types.
 *
 * Eclipse-specific project information must be
 * converted to this neutral model before the request
 * reaches an execution backend.
 */
public final class SiwaExecutionRequest {

    private final String executionId;

    private final String projectName;

    private final Path workingDirectory;

    private final SiwaExecutableArtifacts artifacts;

    private final List<Long> breakpointAddresses;

    private final boolean traceRequested;

    private final Map<String, String> options;

    private SiwaExecutionRequest(
            Builder builder) {

        this.executionId =
                builder.executionId == null
                        || builder.executionId.isBlank()
                                ? UUID
                                        .randomUUID()
                                        .toString()
                                : builder.executionId.trim();

        if (builder.projectName == null
                || builder.projectName.isBlank()) {

            throw new IllegalArgumentException(
                    "SIWA execution requires "
                            + "a project name.");
        }

        this.projectName =
                builder.projectName.trim();

        if (builder.workingDirectory == null) {

            throw new IllegalArgumentException(
                    "SIWA execution requires "
                            + "a working directory.");
        }

        this.workingDirectory =
                builder
                        .workingDirectory
                        .toAbsolutePath()
                        .normalize();

        if (builder.artifacts == null) {

            throw new IllegalArgumentException(
                    "SIWA execution requires "
                            + "executable artifacts.");
        }

        this.artifacts =
                builder.artifacts;

        LinkedHashSet<Long> uniqueAddresses =
                new LinkedHashSet<>(
                        builder.breakpointAddresses);

        this.breakpointAddresses =
                List.copyOf(
                        uniqueAddresses);

        this.traceRequested =
                builder.traceRequested;

        this.options =
                Collections.unmodifiableMap(
                        new LinkedHashMap<>(
                                builder.options));
    }

    // =========================================================
    // BUILDER
    // =========================================================

    public static Builder builder(
            String projectName,
            Path workingDirectory,
            SiwaExecutableArtifacts artifacts) {

        return new Builder(
                projectName,
                workingDirectory,
                artifacts);
    }

    public static final class Builder {

        private String executionId;

        private final String projectName;

        private final Path workingDirectory;

        private final SiwaExecutableArtifacts artifacts;

        private final List<Long> breakpointAddresses =
                new ArrayList<>();

        private boolean traceRequested;

        private final Map<String, String> options =
                new LinkedHashMap<>();

        private Builder(
                String projectName,
                Path workingDirectory,
                SiwaExecutableArtifacts artifacts) {

            this.projectName =
                    projectName;

            this.workingDirectory =
                    workingDirectory;

            this.artifacts =
                    artifacts;
        }

        public Builder executionId(
                String executionId) {

            this.executionId =
                    executionId;

            return this;
        }

        public Builder breakpointAddress(
                long address) {

            breakpointAddresses.add(
                    address);

            return this;
        }

        public Builder breakpointAddresses(
                List<Long> addresses) {

            if (addresses != null) {

                breakpointAddresses.addAll(
                        addresses);
            }

            return this;
        }

        public Builder traceRequested(
                boolean traceRequested) {

            this.traceRequested =
                    traceRequested;

            return this;
        }

        public Builder option(
                String key,
                String value) {

            if (key == null
                    || key.isBlank()) {

                throw new IllegalArgumentException(
                        "Execution option key "
                                + "cannot be empty.");
            }

            options.put(
                    key,
                    value == null
                            ? ""
                            : value);

            return this;
        }

        public SiwaExecutionRequest build() {

            return new SiwaExecutionRequest(
                    this);
        }
    }

    // =========================================================
    // ACCESSORS
    // =========================================================

    public String getExecutionId() {

        return executionId;
    }

    public String getProjectName() {

        return projectName;
    }

    public Path getWorkingDirectory() {

        return workingDirectory;
    }

    public SiwaExecutableArtifacts getArtifacts() {

        return artifacts;
    }

    public List<Long> getBreakpointAddresses() {

        return breakpointAddresses;
    }

    public boolean hasBreakpointAddresses() {

        return !breakpointAddresses.isEmpty();
    }

    public boolean isTraceRequested() {

        return traceRequested;
    }

    public Map<String, String> getOptions() {

        return options;
    }
}
