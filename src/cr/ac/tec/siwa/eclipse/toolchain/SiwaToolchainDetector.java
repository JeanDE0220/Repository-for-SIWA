/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.toolchain;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.concurrent.TimeUnit;

/**
 * Detects and inspects the RISC-V GCC toolchain
 * required for SIWA development.
 *
 * Automatic detection searches the operating
 * system PATH.
 *
 * Manual inspection validates an explicitly
 * selected executable.
 */
public final class SiwaToolchainDetector {

    /**
     * GCC executable expected for the current
     * SIWA RISC-V development environment.
     */
    public static final String GCC_EXECUTABLE =
            "riscv64-unknown-elf-gcc";

    /**
     * Maximum time allowed for a toolchain
     * detection command.
     */
    private static final long COMMAND_TIMEOUT_SECONDS =
            5;

    private SiwaToolchainDetector() {
        // Utility class.
    }

    /**
     * Automatically detects RISC-V GCC using
     * the PATH environment variable.
     *
     * @return detection result
     */
    public static DetectionResult detect() {

        Path executable =
                findExecutableInPath(
                        GCC_EXECUTABLE);

        if (executable == null) {

            return new DetectionResult(
                    false,
                    null,
                    null,
                    "RISC-V GCC was not found in PATH.");
        }

        return inspect(
                executable);
    }

    /**
     * Inspects an explicitly selected compiler
     * executable.
     *
     * This method is used by manual toolchain
     * configuration.
     *
     * @param executable compiler executable
     * @return inspection result
     */
    public static DetectionResult inspect(
            Path executable) {

        if (executable == null) {

            return new DetectionResult(
                    false,
                    null,
                    null,
                    "No RISC-V GCC executable was selected.");
        }

        Path normalized =
                executable
                        .toAbsolutePath()
                        .normalize();

        if (!Files.isRegularFile(
                normalized)) {

            return new DetectionResult(
                    false,
                    normalized,
                    null,
                    "The selected GCC path does not "
                            + "exist or is not a file.");
        }

        if (!Files.isExecutable(
                normalized)) {

            return new DetectionResult(
                    false,
                    normalized,
                    null,
                    "The selected GCC file is not executable.");
        }

        try {

            String version =
                    readVersion(
                            normalized);

            return new DetectionResult(
                    true,
                    normalized,
                    version,
                    "RISC-V GCC detected successfully.");

        } catch (IOException exception) {

            return new DetectionResult(
                    false,
                    normalized,
                    null,
                    "The selected executable could not "
                            + "be identified as a working GCC: "
                            + exception.getMessage());

        } catch (InterruptedException exception) {

            Thread.currentThread()
                    .interrupt();

            return new DetectionResult(
                    false,
                    normalized,
                    null,
                    "RISC-V GCC detection was interrupted.");
        }
    }

    /**
     * Searches for an executable in every
     * directory declared in PATH.
     */
    private static Path findExecutableInPath(
            String executableName) {

        String pathEnvironment =
                System.getenv(
                        "PATH");

        if (pathEnvironment == null
                || pathEnvironment.isBlank()) {

            return null;
        }

        String[] directories =
                pathEnvironment.split(
                        File.pathSeparator);

        for (String directory : directories) {

            if (directory == null
                    || directory.isBlank()) {

                continue;
            }

            Path candidate =
                    Path.of(
                            directory,
                            executableName);

            if (Files.isRegularFile(
                    candidate)
                    && Files.isExecutable(
                            candidate)) {

                return candidate
                        .toAbsolutePath()
                        .normalize();
            }
        }

        return null;
    }

    /**
     * Executes:
     *
     * gcc --version
     *
     * and returns the first output line.
     */
    private static String readVersion(
            Path executable)
            throws IOException,
            InterruptedException {

        ProcessBuilder processBuilder =
                new ProcessBuilder(
                        executable.toString(),
                        "--version");

        processBuilder.redirectErrorStream(
                true);

        Process process =
                processBuilder.start();

        String firstLine;

        try (
            BufferedReader reader =
                    new BufferedReader(
                            new InputStreamReader(
                                    process.getInputStream(),
                                    StandardCharsets.UTF_8))
        ) {

            firstLine =
                    reader.readLine();
        }

        boolean finished =
                process.waitFor(
                        COMMAND_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS);

        if (!finished) {

            process.destroyForcibly();

            throw new IOException(
                    "GCC version command timed out.");
        }

        if (process.exitValue() != 0) {

            throw new IOException(
                    "GCC returned exit code "
                            + process.exitValue()
                            + ".");
        }

        if (firstLine == null
                || firstLine.isBlank()) {

            throw new IOException(
                    "GCC returned no version information.");
        }

        return firstLine.trim();
    }

    /**
     * Result returned by automatic detection
     * or manual executable inspection.
     */
    public record DetectionResult(
            boolean available,
            Path executable,
            String version,
            String message) {
    }
}