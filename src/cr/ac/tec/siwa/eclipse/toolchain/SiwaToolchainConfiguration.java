/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.toolchain;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Representa la configuración de la cadena de herramientas RISC-V GCC
 * asociada con un proyecto SIWA.
 *
 * La clase modela el modo de selección del compilador y la ruta del
 * ejecutable. La persistencia y la ejecución se gestionan en componentes
 * específicos del complemento.
 */
public final class SiwaToolchainConfiguration {

    /**
     * Define cómo fue seleccionado el ejecutable GCC.
     */
    public enum CompilerMode {

        /**
         * GCC se detecta automáticamente mediante PATH.
         */
        AUTO_DETECT,

        /**
         * El ejecutable GCC fue seleccionado explícitamente.
         */
        MANUAL
    }

    /**
     * Modo con el que se localiza el compilador: detección automática
     * o selección manual.
     */
    private final CompilerMode compilerMode;

    /**
     * Ruta normalizada del ejecutable GCC configurado; puede ser
     * {@code null} cuando AUTO_DETECT no encuentra GCC temporalmente.
     */
    private final Path compilerExecutable;

    /**
     * Crea una configuración de la cadena de herramientas SIWA.
     *
     * @param compilerMode modo utilizado para localizar GCC
     * @param compilerExecutable ruta del ejecutable GCC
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
     * Crea una configuración obtenida mediante detección automática.
     *
     * @param executable ejecutable GCC detectado
     * @return configuración automática
     */
    public static SiwaToolchainConfiguration
            automatic(
                    Path executable) {

        return new SiwaToolchainConfiguration(
                CompilerMode.AUTO_DETECT,
                executable);
    }

    /**
     * Crea una configuración manual de la cadena de herramientas.
     *
     * @param executable ejecutable GCC seleccionado manualmente
     * @return configuración manual
     */
    public static SiwaToolchainConfiguration
            manual(
                    Path executable) {

        return new SiwaToolchainConfiguration(
                CompilerMode.MANUAL,
                executable);
    }

    /**
     * Crea una configuración directamente a partir del detector automático actual.
     *
     * @return configuración detectada o {@code null} cuando GCC no está disponible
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
     * Devuelve el modo utilizado para seleccionar el compilador.
     */
    public CompilerMode getCompilerMode() {

        return compilerMode;
    }

    /**
     * Devuelve el ejecutable GCC configurado.
     */
    public Path getCompilerExecutable() {

        return compilerExecutable;
    }

    /**
     * Indica si se utiliza detección automática mediante PATH.
     */
    public boolean isAutoDetect() {

        return compilerMode
                == CompilerMode.AUTO_DETECT;
    }

    /**
     * Indica si existe una ruta de compilador configurada.
     */
    public boolean isConfigured() {

        return compilerExecutable != null;
    }

    /**
     * Indica si la ruta configurada corresponde actualmente a un archivo ejecutable existente.
     */
    public boolean isExecutableAvailable() {

        return compilerExecutable != null
                && Files.isRegularFile(
                        compilerExecutable)
                && Files.isExecutable(
                        compilerExecutable);
    }

    /**
     * Devuelve la ruta del compilador como texto para su uso en interfaz y persistencia.
     */
    public String getCompilerExecutableString() {

        if (compilerExecutable == null) {
            return "";
        }

        return compilerExecutable.toString();
    }

    /**
     * Devuelve una descripción legible de la configuración actual.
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
     * Normaliza las rutas del compilador antes de almacenarlas.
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