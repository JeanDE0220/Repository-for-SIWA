/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Detecta e inspecciona la cadena de herramientas RISC-V GCC requerida por SIWA.
 *
 * La detección automática busca en PATH y la inspección manual valida un
 * ejecutable seleccionado explícitamente.
 */
public final class SiwaToolchainDetector {

    /**
     * Nombre del ejecutable GCC esperado para el entorno RISC-V utilizado por SIWA.
     */
    public static final String GCC_EXECUTABLE =
            "riscv64-unknown-elf-gcc";

    /**
     * Tiempo máximo permitido para un comando de detección de la cadena de herramientas.
     */
    private static final long COMMAND_TIMEOUT_SECONDS =
            5;

    private SiwaToolchainDetector() {
        // Clase utilitaria; no debe instanciarse.
    }

    /**
     * Detecta automáticamente RISC-V GCC mediante la variable de entorno PATH.
     *
     * @return resultado de la detección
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
     * Inspecciona un ejecutable de compilador seleccionado explícitamente.
     *
     * Este método se utiliza para la configuración manual de la cadena de herramientas.
     *
     * @param executable ejecutable del compilador
     * @return resultado de la inspección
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
     * Busca un ejecutable en cada directorio declarado en PATH.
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
     * Ejecuta:
     *
     * gcc --version
     *
     * y devuelve la primera línea de salida.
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
     * Resultado devuelto por la detección automática o la inspección manual del ejecutable.
     */
    public record DetectionResult(
            boolean available,
            Path executable,
            String version,
            String message) {
    }
}