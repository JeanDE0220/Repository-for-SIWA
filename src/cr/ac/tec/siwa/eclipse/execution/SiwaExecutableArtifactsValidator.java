/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.nio.file.Files;
import java.nio.file.Path;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Valida la integridad a nivel de sistema de archivos de un conjunto
 * de artefactos ejecutables SIWA.
 *
 * <p>La clase no depende de Eclipse y se limita a comprobar disponibilidad,
 * legibilidad y coherencia estructural de los artefactos.
 *
 * <p>Los valores SHA-256 almacenados en {@code manifest.json} se generan
 * durante la construcción del paquete. El análisis del manifiesto no se
 * duplica en esta clase.
 */
public final class SiwaExecutableArtifactsValidator {

    private SiwaExecutableArtifactsValidator() {
        // Clase de utilidad; no requiere instancias.
    }

    /**
     * Valida el conjunto común de artefactos producido por la construcción.
     *
     * <p>Se requieren ELF, BIN, MAP, LISTING y MANIFEST. El archivo HEX
     * no se exige porque su representación específica para VCS debe ser
     * validada por el backend que la necesite.
     *
     * @param artifacts conjunto de artefactos que se desea validar
     * @return resultado estructural de la validación
     */
    public static ValidationResult validateCommonBundle(
            SiwaExecutableArtifacts artifacts) {

        return validate(
                artifacts,
                Set.of(
                        SiwaArtifactKind.ELF,
                        SiwaArtifactKind.BIN,
                        SiwaArtifactKind.MAP,
                        SiwaArtifactKind.LISTING,
                        SiwaArtifactKind.MANIFEST));
    }

    /**
     * Valida un conjunto de artefactos según los requisitos seleccionados.
     *
     * <p>El ELF siempre se considera obligatorio, incluso si no aparece
     * explícitamente en el conjunto de requisitos recibido.
     *
     * @param artifacts conjunto de artefactos
     * @param requirements tipos adicionales que deben estar disponibles
     * @return resultado detallado de la validación
     */
    public static ValidationResult validate(
            SiwaExecutableArtifacts artifacts,
            Set<SiwaArtifactKind> requirements) {

        LinkedHashSet<SiwaArtifactKind> required =
                new LinkedHashSet<>();

        required.add(
                SiwaArtifactKind.ELF);

        if (requirements != null) {

            required.addAll(
                    requirements);
        }

        LinkedHashSet<SiwaArtifactKind> missing =
                new LinkedHashSet<>();

        LinkedHashSet<SiwaArtifactKind> unreadable =
                new LinkedHashSet<>();

        LinkedHashSet<String> issues =
                new LinkedHashSet<>();

        if (artifacts == null) {

            missing.addAll(
                    required);

            issues.add(
                    "SIWA executable artifacts are unavailable.");

            return createResult(
                    false,
                    required,
                    missing,
                    unreadable,
                    issues,
                    "SIWA executable artifact validation failed.");
        }

        for (SiwaArtifactKind kind
                : required) {

            Path path =
                    artifacts.getPath(
                            kind);

            if (path == null
                    || !Files.isRegularFile(
                            path)) {

                missing.add(
                        kind);

                continue;
            }

            if (!Files.isReadable(
                    path)) {

                unreadable.add(
                        kind);
            }
        }

        // =====================================================
        // ELF AUTORITATIVO
        // =====================================================

        Path authoritative =
                artifacts
                        .getAuthoritativeArtifact();

        if (authoritative == null) {

            issues.add(
                    "The SIWA bundle does not define "
                            + "an authoritative ELF.");
        }

        // =====================================================
        // COHERENCIA DEL ARTEFACTO HEX
        // =====================================================

        if (!artifacts.hasHexFile()
                && artifacts.getHexFormat()
                        != SiwaHexFormat.NONE) {

            issues.add(
                    "HEX format is "
                            + artifacts.getHexFormat()
                            + " but no HEX file is present.");
        }

        if (artifacts.hasHexFile()
                && artifacts.getHexFormat()
                        == SiwaHexFormat.NONE) {

            issues.add(
                    "A HEX file is present but its "
                            + "format is NONE.");
        }

        /*
         * UNKNOWN es estructuralmente válido.
         *
         * Un backend que requiera una representación HEX concreta debe
         * rechazar explícitamente UNKNOWN según sus propias capacidades.
         */

        boolean success =
                missing.isEmpty()
                        && unreadable.isEmpty()
                        && issues.isEmpty();

        String message;

        if (success) {

            message =
                    "SIWA executable artifact bundle "
                            + "is structurally valid.";

        } else {

            StringBuilder builder =
                    new StringBuilder(
                            "SIWA executable artifact "
                                    + "validation failed.");

            if (!missing.isEmpty()) {

                builder.append(
                        " Missing: ");

                builder.append(
                        missing);

                builder.append(
                        ".");
            }

            if (!unreadable.isEmpty()) {

                builder.append(
                        " Unreadable: ");

                builder.append(
                        unreadable);

                builder.append(
                        ".");
            }

            if (!issues.isEmpty()) {

                builder.append(
                        " Issues: ");

                builder.append(
                        issues);
            }

            message =
                    builder.toString();
        }

        return createResult(
                success,
                required,
                missing,
                unreadable,
                issues,
                message);
    }

    /**
     * Construye un resultado inmutable a partir de las colecciones
     * acumuladas durante la validación.
     *
     * @param success estado general
     * @param required artefactos requeridos
     * @param missing artefactos ausentes
     * @param unreadable artefactos no legibles
     * @param issues problemas estructurales
     * @param message resumen descriptivo
     * @return resultado normalizado
     */
    private static ValidationResult createResult(
            boolean success,
            Set<SiwaArtifactKind> required,
            Set<SiwaArtifactKind> missing,
            Set<SiwaArtifactKind> unreadable,
            Set<String> issues,
            String message) {

        return new ValidationResult(
                success,
                Collections.unmodifiableSet(
                        new LinkedHashSet<>(
                                required)),
                Collections.unmodifiableSet(
                        new LinkedHashSet<>(
                                missing)),
                Collections.unmodifiableSet(
                        new LinkedHashSet<>(
                                unreadable)),
                List.copyOf(
                        issues),
                message);
    }

    /**
     * Resultado de una validación del conjunto de artefactos.
     *
     * @param success indica si la validación fue satisfactoria
     * @param requiredArtifacts artefactos requeridos
     * @param missingArtifacts artefactos ausentes
     * @param unreadableArtifacts artefactos existentes pero no legibles
     * @param issues problemas estructurales adicionales
     * @param message resumen de la validación
     */
    public record ValidationResult(
            boolean success,
            Set<SiwaArtifactKind> requiredArtifacts,
            Set<SiwaArtifactKind> missingArtifacts,
            Set<SiwaArtifactKind> unreadableArtifacts,
            List<String> issues,
            String message) {

        /**
         * Normaliza las colecciones y el mensaje del resultado.
         */
        public ValidationResult {

            requiredArtifacts =
                    requiredArtifacts == null
                            ? Set.of()
                            : requiredArtifacts;

            missingArtifacts =
                    missingArtifacts == null
                            ? Set.of()
                            : missingArtifacts;

            unreadableArtifacts =
                    unreadableArtifacts == null
                            ? Set.of()
                            : unreadableArtifacts;

            issues =
                    issues == null
                            ? List.of()
                            : List.copyOf(
                                    issues);

            message =
                    message == null
                            ? ""
                            : message;
        }
    }
}