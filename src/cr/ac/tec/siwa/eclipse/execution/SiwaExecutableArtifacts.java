/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.nio.file.Path;

import java.util.Objects;

/**
 * Represents the executable artifacts derived from
 * one SIWA GCC build.
 *
 * Stage 20.14-A defines the central artifact contract.
 *
 * Stage 20.14-B will implement the real generation
 * of derived artifacts.
 *
 * IMPORTANT:
 *
 * The ELF file is always the authoritative artifact.
 *
 * Other files such as BIN, HEX, MAP and LST are
 * derived representations.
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

        this.hexFormat =
                builder.hexFile == null
                        ? SiwaHexFormat.NONE
                        : Objects.requireNonNullElse(
                                builder.hexFormat,
                                SiwaHexFormat.UNKNOWN);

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
                    hexFile == null
                            ? SiwaHexFormat.NONE
                            : Objects.requireNonNullElse(
                                    hexFormat,
                                    SiwaHexFormat.UNKNOWN);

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