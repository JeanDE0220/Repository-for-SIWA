/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Representa un estado arquitectónico normalizado producido por un backend
 * de ejecución SIWA.
 *
 * <p>El registro unifica la información necesaria para comparar resultados
 * provenientes de SIWA MiniRV y VCS: identidad de artefactos, condición de
 * parada, PC, última instrucción, contadores, estado de trampa, CSR y
 * registros de propósito general.
 *
 * <p>Las rutas y hashes textuales se normalizan al construir el registro y
 * los mapas se exponen como estructuras inmutables.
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

    /**
     * Normaliza los campos opcionales y convierte los mapas recibidos en
     * representaciones inmutables.
     */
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

    /**
     * Normaliza un texto opcional eliminando espacios exteriores.
     *
     * @param value texto original
     * @return texto normalizado o {@code null} cuando no contiene información
     */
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

    /**
     * Normaliza un hash textual y lo convierte a minúsculas.
     *
     * @param value hash recibido
     * @return hash normalizado o {@code null}
     */
    private static String normalizeHash(
            String value) {

        String normalized =
                normalizeText(
                        value);

        return normalized == null
                ? null
                : normalized.toLowerCase();
    }

    /**
     * Copia un mapa de valores arquitectónicos ignorando entradas nulas y lo
     * devuelve como una vista inmutable.
     *
     * @param source mapa original
     * @return mapa inmutable normalizado
     */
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