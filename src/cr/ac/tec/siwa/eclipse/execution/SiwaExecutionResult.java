/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.nio.file.Path;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Resultado genérico devuelto por cualquier backend de ejecución SIWA.
 *
 * <p>El modelo es deliberadamente independiente de MiniRV, VCS y Eclipse.
 * Normaliza rutas, colecciones y valores opcionales antes de exponerlos
 * al resto del complemento.
 *
 * @param backendId identificador del backend
 * @param sessionId identificador de la sesión
 * @param executed indica si se realizó una ejecución
 * @param success indica si el resultado fue satisfactorio
 * @param finalState estado final de la sesión
 * @param exitCode código de salida
 * @param message mensaje descriptivo
 * @param standardOutput salida estándar capturada
 * @param traceFile archivo de traza opcional
 * @param resultFiles archivos de resultado adicionales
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

    /**
     * Normaliza valores opcionales, rutas y archivos de resultado.
     */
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

    /**
     * Crea un resultado que representa una ejecución que no llegó a
     * realizarse.
     *
     * @param backendId identificador del backend
     * @param sessionId identificador de la sesión
     * @param message causa o descripción
     * @return resultado no ejecutado
     */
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