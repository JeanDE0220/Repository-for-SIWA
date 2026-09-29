/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.nio.file.Path;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Generic execution result returned by any SIWA
 * backend.
 *
 * Stage 20.14-A.
 *
 * The result is intentionally independent from
 * MiniRV, VCS and Eclipse.
 */
public record SiwaExecutionResult(
        String backendId,
        String sessionId,
        boolean executed,
        boolean success,
        SiwaExecutionState finalState,
        int exitCode,
        String message,
        String standardOutput,
        Path traceFile,
        Map<String, Path> resultFiles) {

    public SiwaExecutionResult {

        backendId =
                backendId == null
                        ? ""
                        : backendId;

        sessionId =
                sessionId == null
                        ? ""
                        : sessionId;

        finalState =
                finalState == null
                        ? SiwaExecutionState.FAILED
                        : finalState;

        message =
                message == null
                        ? ""
                        : message;

        standardOutput =
                standardOutput == null
                        ? ""
                        : standardOutput;

        if (traceFile != null) {

            traceFile =
                    traceFile
                            .toAbsolutePath()
                            .normalize();
        }

        LinkedHashMap<String, Path> normalizedFiles =
                new LinkedHashMap<>();

        if (resultFiles != null) {

            for (Map.Entry<String, Path> entry
                    : resultFiles.entrySet()) {

                if (entry.getKey() == null
                        || entry.getKey().isBlank()
                        || entry.getValue() == null) {

                    continue;
                }

                normalizedFiles.put(
                        entry.getKey(),
                        entry
                                .getValue()
                                .toAbsolutePath()
                                .normalize());
            }
        }

        resultFiles =
                Collections.unmodifiableMap(
                        normalizedFiles);
    }

    public static SiwaExecutionResult notExecuted(
            String backendId,
            String sessionId,
            String message) {

        return new SiwaExecutionResult(
                backendId,
                sessionId,
                false,
                false,
                SiwaExecutionState.FAILED,
                -1,
                message,
                "",
                null,
                Map.of());
    }
}