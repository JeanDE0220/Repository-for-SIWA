/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.toolchain;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Represents the RISC-V GCC toolchain configuration
 * associated with a SIWA project.
 *
 * Stage 20.2:
 *
 * This class only models toolchain configuration.
 *
 * Project persistence, compiler flags, ISA/ABI,
 * optimization and actual compilation are handled
 * in later Stage 20 steps.
 */
public final class SiwaToolchainConfiguration {

    /**
     * Determines how the GCC executable was selected.
     */
    public enum CompilerMode {

        /**
         * GCC is detected automatically using PATH.
         */
        AUTO_DETECT,

        /**
         * GCC executable was explicitly selected.
         */
        MANUAL
    }

    private final CompilerMode compilerMode;

    private final Path compilerExecutable;

    /**
     * Creates a SIWA toolchain configuration.
     *
     * @param compilerMode mode used to locate GCC
     * @param compilerExecutable GCC executable path
     */
    public SiwaToolchainConfiguration(
            CompilerMode compilerMode,
            Path compilerExecutable) {

        this.compilerMode =
                Objects.requireNonNull(
                        compilerMode,
                        "Compiler mode cannot be null.");

        this.compilerExecutable =
                normalizePath(
                        compilerExecutable);
    }

    /**
     * Creates an automatically detected
     * toolchain configuration.
     *
     * @param executable detected GCC executable
     * @return automatic configuration
     */
    public static SiwaToolchainConfiguration
            automatic(
                    Path executable) {

        return new SiwaToolchainConfiguration(
                CompilerMode.AUTO_DETECT,
                executable);
    }

    /**
     * Creates a manually configured
     * toolchain configuration.
     *
     * @param executable manually selected GCC executable
     * @return manual configuration
     */
    public static SiwaToolchainConfiguration
            manual(
                    Path executable) {

        return new SiwaToolchainConfiguration(
                CompilerMode.MANUAL,
                executable);
    }

    /**
     * Creates a configuration directly from
     * the current automatic detector.
     *
     * @return detected configuration, or null
     *         when GCC is unavailable
     */
    public static SiwaToolchainConfiguration
            fromAutomaticDetection() {

        SiwaToolchainDetector.DetectionResult result =
                SiwaToolchainDetector.detect();

        if (!result.available()
                || result.executable() == null) {

            return null;
        }

        return automatic(
                result.executable());
    }

    /**
     * Returns how the compiler was selected.
     */
    public CompilerMode getCompilerMode() {

        return compilerMode;
    }

    /**
     * Returns the configured GCC executable.
     */
    public Path getCompilerExecutable() {

        return compilerExecutable;
    }

    /**
     * Returns whether automatic PATH detection
     * is being used.
     */
    public boolean isAutoDetect() {

        return compilerMode
                == CompilerMode.AUTO_DETECT;
    }

    /**
     * Returns whether a compiler path is present.
     */
    public boolean isConfigured() {

        return compilerExecutable != null;
    }

    /**
     * Returns whether the configured path currently
     * represents an existing executable file.
     */
    public boolean isExecutableAvailable() {

        return compilerExecutable != null
                && Files.isRegularFile(
                        compilerExecutable)
                && Files.isExecutable(
                        compilerExecutable);
    }

    /**
     * Returns the compiler path as text.
     *
     * Useful for UI and future persistence.
     */
    public String getCompilerExecutableString() {

        if (compilerExecutable == null) {
            return "";
        }

        return compilerExecutable.toString();
    }

    /**
     * Returns a human-readable description
     * of the current configuration.
     */
    public String getDescription() {

        if (!isConfigured()) {

            return "RISC-V GCC is not configured.";
        }

        return switch (compilerMode) {

            case AUTO_DETECT ->
                "RISC-V GCC automatically detected at "
                        + compilerExecutable;

            case MANUAL ->
                "RISC-V GCC manually configured at "
                        + compilerExecutable;
        };
    }

    /**
     * Normalizes compiler paths before storing them.
     */
    private static Path normalizePath(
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

        return getDescription();
    }

    @Override
    public int hashCode() {

        return Objects.hash(
                compilerMode,
                compilerExecutable);
    }

    @Override
    public boolean equals(
            Object object) {

        if (this == object) {
            return true;
        }

        if (!(object
                instanceof SiwaToolchainConfiguration other)) {

            return false;
        }

        return compilerMode
                == other.compilerMode
                && Objects.equals(
                        compilerExecutable,
                        other.compilerExecutable);
    }
}
