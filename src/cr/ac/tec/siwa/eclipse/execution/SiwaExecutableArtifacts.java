/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.nio.file.Path;

import java.util.Objects;

/**
 * Represents the executable artifacts derived from
 * one SIWA GCC build.
 *
 * Stage 20.14-A introduced the common artifact
 * contract.
 *
 * Stage 20.14-C completes that contract with generic
 * artifact lookup and consistent HEX semantics.
 *
 * IMPORTANT:
 *
 * program.elf is always the authoritative artifact.
 *
 * BIN, HEX, MAP, LISTING and MANIFEST are derived or
 * supporting artifacts and must never replace the
 * ELF as the source of architectural/debug truth.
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
         * HEX has explicit semantics.
         *
         * No file:
         *
         *     format = NONE
         *
         * File present without a known format:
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
    // BUILDER
    // =========================================================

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

        public Builder binFile(
                Path binFile) {

            this.binFile =
                    binFile;

            return this;
        }

        public Builder hexFile(
                Path hexFile,
                SiwaHexFormat hexFormat) {

            this.hexFile =
                    hexFile;

            this.hexFormat =
                    hexFormat;

            return this;
        }

        public Builder mapFile(
                Path mapFile) {

            this.mapFile =
                    mapFile;

            return this;
        }

        public Builder listingFile(
                Path listingFile) {

            this.listingFile =
                    listingFile;

            return this;
        }

        public Builder manifestFile(
                Path manifestFile) {

            this.manifestFile =
                    manifestFile;

            return this;
        }

        public SiwaExecutableArtifacts build() {

            return new SiwaExecutableArtifacts(
                    this);
        }
    }

    // =========================================================
    // AUTHORITATIVE ARTIFACT
    // =========================================================

    public Path getElfFile() {

        return elfFile;
    }

    /**
     * Returns the directory containing the
     * authoritative ELF.
     */
    public Path getBuildDirectory() {

        return elfFile.getParent();
    }

    // =========================================================
    // DERIVED ARTIFACTS
    // =========================================================

    public Path getBinFile() {

        return binFile;
    }

    public boolean hasBinFile() {

        return binFile != null;
    }

    public Path getHexFile() {

        return hexFile;
    }

    public boolean hasHexFile() {

        return hexFile != null;
    }

    public SiwaHexFormat getHexFormat() {

        return hexFormat;
    }

    public Path getMapFile() {

        return mapFile;
    }

    public boolean hasMapFile() {

        return mapFile != null;
    }

    public Path getListingFile() {

        return listingFile;
    }

    public boolean hasListingFile() {

        return listingFile != null;
    }

    public Path getManifestFile() {

        return manifestFile;
    }

    public boolean hasManifestFile() {

        return manifestFile != null;
    }

    // =========================================================
    // GENERIC ARTIFACT ACCESS
    // =========================================================

    /**
     * Returns the path associated with one artifact
     * kind.
     *
     * Optional artifacts return null when absent.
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
     * Returns true when the selected artifact has a
     * path associated with this bundle.
     *
     * This method does not access the filesystem.
     *
     * Use SiwaExecutableArtifactsValidator when
     * filesystem validation is required.
     */
    public boolean hasArtifact(
            SiwaArtifactKind kind) {

        return getPath(
                kind) != null;
    }

    /**
     * Returns the authoritative ELF path.
     *
     * This explicit alias helps backend code avoid
     * treating BIN or HEX as the canonical executable.
     */
    public Path getAuthoritativeArtifact() {

        return elfFile;
    }

    // =========================================================
    // PATH NORMALIZATION
    // =========================================================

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

    private static Path normalizeOptional(
            Path path) {

        if (path == null) {

            return null;
        }

        return path
                .toAbsolutePath()
                .normalize();
    }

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