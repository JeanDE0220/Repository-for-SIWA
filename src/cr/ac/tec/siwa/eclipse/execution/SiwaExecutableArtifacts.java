/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.nio.file.Path;

import java.util.Objects;

/**
 * Representa el conjunto de artefactos ejecutables derivados de una
 * construcción SIWA realizada con GCC.
 *
 * <p>El archivo {@code program.elf} es siempre el artefacto autoritativo.
 * Los archivos BIN, HEX, MAP, LISTING y MANIFEST son representaciones
 * derivadas o archivos de apoyo y nunca sustituyen al ELF como fuente
 * principal de información arquitectónica o de depuración.
 *
 * <p>La clase normaliza las rutas recibidas y mantiene una semántica
 * explícita para la representación hexadecimal opcional.
 */
public final class SiwaExecutableArtifacts {

    private final Path elfFile;

    private final Path binFile;

    private final Path hexFile;

    private final SiwaHexFormat hexFormat;

    private final Path mapFile;

    private final Path listingFile;

    private final Path manifestFile;

    private SiwaExecutableArtifacts(
            Builder builder) {

        this.elfFile =
                normalizeRequired(
                        builder.elfFile,
                        "ELF file");

        this.binFile =
                normalizeOptional(
                        builder.binFile);

        this.hexFile =
                normalizeOptional(
                        builder.hexFile);

        /*
         * La representación HEX posee una semántica explícita.
         *
         * Sin archivo:
         *
         *     format = NONE
         *
         * Con archivo y sin formato conocido:
         *
         *     format = UNKNOWN
         */
        if (this.hexFile == null) {

            this.hexFormat =
                    SiwaHexFormat.NONE;

        } else {

            this.hexFormat =
                    builder.hexFormat == null
                            || builder.hexFormat
                                    == SiwaHexFormat.NONE
                                            ? SiwaHexFormat.UNKNOWN
                                            : builder.hexFormat;
        }

        this.mapFile =
                normalizeOptional(
                        builder.mapFile);

        this.listingFile =
                normalizeOptional(
                        builder.listingFile);

        this.manifestFile =
                normalizeOptional(
                        builder.manifestFile);
    }

    // =========================================================
    // CONSTRUCTOR DE ARTEFACTOS
    // =========================================================

    /**
     * Crea un constructor de artefactos a partir del ELF autoritativo.
     *
     * @param elfFile ruta del archivo ELF
     * @return constructor inicializado
     */
    public static Builder builder(
            Path elfFile) {

        return new Builder(
                elfFile);
    }

    public static final class Builder {

        private final Path elfFile;

        private Path binFile;

        private Path hexFile;

        private SiwaHexFormat hexFormat =
                SiwaHexFormat.NONE;

        private Path mapFile;

        private Path listingFile;

        private Path manifestFile;

        /**
         * Inicializa el constructor con el ELF obligatorio.
         *
         * @param elfFile ruta del archivo ELF autoritativo
         */
        private Builder(
                Path elfFile) {

            if (elfFile == null) {

                throw new IllegalArgumentException(
                        "The authoritative SIWA ELF "
                                + "file cannot be null.");
            }

            this.elfFile =
                    elfFile;
        }

        /**
         * Asocia una imagen binaria derivada.
         *
         * @param binFile ruta del archivo BIN
         * @return este constructor
         */
        public Builder binFile(
                Path binFile) {

            this.binFile =
                    binFile;

            return this;
        }

        /**
         * Asocia un archivo hexadecimal y su formato.
         *
         * @param hexFile ruta del archivo HEX
         * @param hexFormat formato de la representación hexadecimal
         * @return este constructor
         */
        public Builder hexFile(
                Path hexFile,
                SiwaHexFormat hexFormat) {

            this.hexFile =
                    hexFile;

            this.hexFormat =
                    hexFormat;

            return this;
        }

        /**
         * Asocia el mapa generado por el enlazador.
         *
         * @param mapFile ruta del archivo MAP
         * @return este constructor
         */
        public Builder mapFile(
                Path mapFile) {

            this.mapFile =
                    mapFile;

            return this;
        }

        /**
         * Asocia el listado de fuente y desensamblado.
         *
         * @param listingFile ruta del archivo de listado
         * @return este constructor
         */
        public Builder listingFile(
                Path listingFile) {

            this.listingFile =
                    listingFile;

            return this;
        }

        /**
         * Asocia el manifiesto de metadatos de la construcción.
         *
         * @param manifestFile ruta del archivo MANIFEST
         * @return este constructor
         */
        public Builder manifestFile(
                Path manifestFile) {

            this.manifestFile =
                    manifestFile;

            return this;
        }

        /**
         * Construye el conjunto inmutable de artefactos.
         *
         * @return artefactos ejecutables normalizados
         */
        public SiwaExecutableArtifacts build() {

            return new SiwaExecutableArtifacts(
                    this);
        }
    }

    // =========================================================
    // ARTEFACTO AUTORITATIVO
    // =========================================================

    /**
     * Obtiene la ruta del archivo ELF autoritativo.
     *
     * @return ruta normalizada del ELF
     */
    public Path getElfFile() {

        return elfFile;
    }

    /**
     * Obtiene el directorio que contiene el archivo ELF autoritativo.
     *
     * @return directorio de construcción asociado con el ELF
     */
    public Path getBuildDirectory() {

        return elfFile.getParent();
    }

    // =========================================================
    // ARTEFACTOS DERIVADOS
    // =========================================================

    /**
     * Obtiene la ruta de la imagen binaria derivada.
     *
     * @return ruta del BIN o {@code null}
     */
    public Path getBinFile() {

        return binFile;
    }

    /**
     * Indica si existe una ruta BIN asociada.
     *
     * @return {@code true} si se configuró un BIN
     */
    public boolean hasBinFile() {

        return binFile != null;
    }

    /**
     * Obtiene la ruta del archivo hexadecimal.
     *
     * @return ruta del HEX o {@code null}
     */
    public Path getHexFile() {

        return hexFile;
    }

    /**
     * Indica si existe una ruta HEX asociada.
     *
     * @return {@code true} si se configuró un HEX
     */
    public boolean hasHexFile() {

        return hexFile != null;
    }

    /**
     * Obtiene el formato declarado para el artefacto hexadecimal.
     *
     * @return formato HEX
     */
    public SiwaHexFormat getHexFormat() {

        return hexFormat;
    }

    /**
     * Obtiene la ruta del mapa del enlazador.
     *
     * @return ruta del MAP o {@code null}
     */
    public Path getMapFile() {

        return mapFile;
    }

    /**
     * Indica si existe una ruta MAP asociada.
     *
     * @return {@code true} si se configuró un MAP
     */
    public boolean hasMapFile() {

        return mapFile != null;
    }

    /**
     * Obtiene la ruta del listado de fuente/desensamblado.
     *
     * @return ruta del LISTING o {@code null}
     */
    public Path getListingFile() {

        return listingFile;
    }

    /**
     * Indica si existe una ruta LISTING asociada.
     *
     * @return {@code true} si se configuró un listado
     */
    public boolean hasListingFile() {

        return listingFile != null;
    }

    /**
     * Obtiene la ruta del manifiesto de artefactos.
     *
     * @return ruta del MANIFEST o {@code null}
     */
    public Path getManifestFile() {

        return manifestFile;
    }

    /**
     * Indica si existe una ruta MANIFEST asociada.
     *
     * @return {@code true} si se configuró un manifiesto
     */
    public boolean hasManifestFile() {

        return manifestFile != null;
    }

    // =========================================================
    // ACCESO GENÉRICO A ARTEFACTOS
    // =========================================================

    /**
     * Obtiene la ruta asociada con un tipo de artefacto.
     *
     * <p>Los artefactos opcionales devuelven {@code null} cuando no se
     * encuentran asociados con este conjunto.
     *
     * @param kind tipo de artefacto solicitado
     * @return ruta asociada o {@code null} para un artefacto opcional ausente
     */
    public Path getPath(
            SiwaArtifactKind kind) {

        Objects.requireNonNull(
                kind,
                "Artifact kind cannot be null.");

        return switch (kind) {

            case ELF ->
                    elfFile;

            case BIN ->
                    binFile;

            case HEX ->
                    hexFile;

            case MAP ->
                    mapFile;

            case LISTING ->
                    listingFile;

            case MANIFEST ->
                    manifestFile;
        };
    }

    /**
     * Indica si el conjunto posee una ruta asociada con el tipo de
     * artefacto solicitado.
     *
     * <p>Este método no accede al sistema de archivos. Para validar
     * existencia y legibilidad debe utilizarse
     * {@link SiwaExecutableArtifactsValidator}.
     *
     * @param kind tipo de artefacto
     * @return {@code true} si existe una ruta asociada
     */
    public boolean hasArtifact(
            SiwaArtifactKind kind) {

        return getPath(
                kind) != null;
    }

    /**
     * Obtiene explícitamente el archivo ELF autoritativo.
     *
     * <p>Este alias permite que los backends distingan con claridad el
     * ejecutable canónico de representaciones derivadas como BIN o HEX.
     *
     * @return ruta del ELF autoritativo
     */
    public Path getAuthoritativeArtifact() {

        return elfFile;
    }

    // =========================================================
    // NORMALIZACIÓN DE RUTAS
    // =========================================================

    /**
     * Normaliza una ruta obligatoria y rechaza valores nulos.
     *
     * @param path ruta recibida
     * @param description descripción usada en mensajes de error
     * @return ruta absoluta normalizada
     */
    private static Path normalizeRequired(
            Path path,
            String description) {

        if (path == null) {

            throw new IllegalArgumentException(
                    description
                            + " cannot be null.");
        }

        return path
                .toAbsolutePath()
                .normalize();
    }

    /**
     * Normaliza una ruta opcional.
     *
     * @param path ruta recibida
     * @return ruta absoluta normalizada o {@code null}
     */
    private static Path normalizeOptional(
            Path path) {

        if (path == null) {

            return null;
        }

        return path
                .toAbsolutePath()
                .normalize();
    }

    /**
     * Genera una representación textual del conjunto de artefactos.
     *
     * @return descripción de las rutas y del formato HEX
     */
    @Override
    public String toString() {

        return "SiwaExecutableArtifacts[elf="
                + elfFile
                + ", bin="
                + binFile
                + ", hex="
                + hexFile
                + ", hexFormat="
                + hexFormat
                + ", map="
                + mapFile
                + ", listing="
                + listingFile
                + ", manifest="
                + manifestFile
                + "]";
    }
}