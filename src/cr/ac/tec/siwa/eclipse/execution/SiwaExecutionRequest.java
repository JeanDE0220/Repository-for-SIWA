/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Representa una solicitud de ejecución SIWA independiente del backend.
 *
 * <p>La clase no contiene tipos de Eclipse. La información específica del
 * proyecto debe convertirse a este modelo neutral antes de llegar a un
 * backend de ejecución.
 *
 * <p>La solicitud conserva el identificador de ejecución, proyecto,
 * directorio de trabajo, artefactos ejecutables, breakpoints, opciones
 * adicionales y la solicitud opcional de traza.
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
    // CONSTRUCTOR DE SOLICITUDES
    // =========================================================

    /**
     * Crea un constructor de solicitudes de ejecución.
     *
     * @param projectName nombre del proyecto
     * @param workingDirectory directorio de trabajo
     * @param artifacts artefactos ejecutables
     * @return constructor inicializado
     */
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

        /**
         * Inicializa el constructor con los datos obligatorios.
         *
         * @param projectName nombre del proyecto
         * @param workingDirectory directorio de trabajo
         * @param artifacts artefactos ejecutables
         */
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

        /**
         * Define un identificador explícito para la ejecución.
         *
         * @param executionId identificador solicitado
         * @return este constructor
         */
        public Builder executionId(
                String executionId) {

            this.executionId =
                    executionId;

            return this;
        }

        /**
         * Agrega una dirección PC de breakpoint.
         *
         * @param address dirección PC
         * @return este constructor
         */
        public Builder breakpointAddress(
                long address) {

            breakpointAddresses.add(
                    address);

            return this;
        }

        /**
         * Agrega varias direcciones PC de breakpoint.
         *
         * @param addresses direcciones que se desean agregar
         * @return este constructor
         */
        public Builder breakpointAddresses(
                List<Long> addresses) {

            if (addresses != null) {

                breakpointAddresses.addAll(
                        addresses);
            }

            return this;
        }

        /**
         * Define si la ejecución debe solicitar una traza.
         *
         * @param traceRequested estado solicitado
         * @return este constructor
         */
        public Builder traceRequested(
                boolean traceRequested) {

            this.traceRequested =
                    traceRequested;

            return this;
        }

        /**
         * Agrega una opción específica para el backend.
         *
         * @param key nombre de la opción
         * @param value valor asociado
         * @return este constructor
         */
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

        /**
         * Construye la solicitud inmutable.
         *
         * @return solicitud de ejecución
         */
        public SiwaExecutionRequest build() {

            return new SiwaExecutionRequest(
                    this);
        }
    }

    // =========================================================
    // ACCESORES
    // =========================================================

    /** @return identificador de ejecución */
    public String getExecutionId() {

        return executionId;
    }

    /** @return nombre del proyecto */
    public String getProjectName() {

        return projectName;
    }

    /** @return directorio de trabajo normalizado */
    public Path getWorkingDirectory() {

        return workingDirectory;
    }

    /** @return conjunto de artefactos ejecutables */
    public SiwaExecutableArtifacts getArtifacts() {

        return artifacts;
    }

    /** @return direcciones PC de breakpoint */
    public List<Long> getBreakpointAddresses() {

        return breakpointAddresses;
    }

    /** @return {@code true} si existen breakpoints configurados */
    public boolean hasBreakpointAddresses() {

        return !breakpointAddresses.isEmpty();
    }

    /** @return {@code true} si se solicitó una traza */
    public boolean isTraceRequested() {

        return traceRequested;
    }

    /** @return opciones adicionales de ejecución */
    public Map<String, String> getOptions() {

        return options;
    }
}