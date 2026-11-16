/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.minirv;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.runtime.FileLocator;
import org.osgi.framework.Bundle;

import cr.ac.tec.siwa.eclipse.Activator;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionException;

/**
 * Resuelve la ubicación del ejecutable nativo de SIWA MiniRV.
 *
 * <p>El orden de resolución es:
 * <ol>
 *   <li>Propiedad JVM {@code -Dsiwa.minirv.executable=/ruta/siwa-minirv}.</li>
 *   <li>Variable de entorno {@code SIWA_MINIRV_EXECUTABLE}.</li>
 *   <li>{@code native/siwa-minirv/build/siwa-minirv} dentro del bundle.</li>
 * </ol>
 *
 * <p>La ruta seleccionada se normaliza y se valida como archivo ejecutable.
 */
public final class SiwaMiniRvExecutableLocator {

    public static final String SYSTEM_PROPERTY =
            "siwa.minirv.executable";

    public static final String ENVIRONMENT_VARIABLE =
            "SIWA_MINIRV_EXECUTABLE";

    public static final String BUNDLE_RELATIVE_PATH =
            "native/siwa-minirv/build/siwa-minirv";

    private SiwaMiniRvExecutableLocator() {
    }

    /**
     * Resuelve el ejecutable siguiendo el orden de prioridad definido por
     * esta clase.
     *
     * @return ruta ejecutable y descripción de su origen
     * @throws SiwaExecutionException si no puede localizarse un ejecutable válido
     */
    public static Resolution resolve()
            throws SiwaExecutionException {

        String property =
                System.getProperty(
                        SYSTEM_PROPERTY);

        if (property != null
                && !property.isBlank()) {

            return validate(
                    Path.of(property),
                    "propiedad JVM "
                            + SYSTEM_PROPERTY);
        }

        String environment =
                System.getenv(
                        ENVIRONMENT_VARIABLE);

        if (environment != null
                && !environment.isBlank()) {

            return validate(
                    Path.of(environment),
                    "variable de entorno "
                            + ENVIRONMENT_VARIABLE);
        }

        Activator activator =
                Activator.getDefault();

        if (activator == null) {

            throw new SiwaExecutionException(
                    "El plug-in SIWA no está activo; no se puede resolver "
                            + "el ejecutable SIWA MiniRV incluido en el bundle.");
        }

        Bundle bundle =
                activator.getBundle();

        URL entry =
                bundle.getEntry(
                        BUNDLE_RELATIVE_PATH);

        if (entry != null) {

            try {

                URL fileUrl =
                        FileLocator.toFileURL(
                                entry);

                return validate(
                        toPath(fileUrl),
                        "bundle del plug-in SIWA");

            } catch (IOException exception) {

                throw new SiwaExecutionException(
                        "No fue posible materializar el ejecutable "
                                + "SIWA MiniRV incluido en el bundle.",
                        exception);
            }
        }

        /*
         * Ruta alternativa utilizada durante la ejecución de desarrollo:
         *
         * Run As
         * -> Eclipse Application
         */
        URL root =
                bundle.getEntry("/");

        if (root != null) {

            try {

                Path candidate =
                        toPath(
                                FileLocator.toFileURL(
                                        root))
                                .resolve(
                                        BUNDLE_RELATIVE_PATH)
                                .toAbsolutePath()
                                .normalize();

                if (Files.isRegularFile(
                        candidate)) {

                    return validate(
                            candidate,
                            "raíz del bundle PDE");
                }

            } catch (IOException exception) {

                throw new SiwaExecutionException(
                        "No fue posible inspeccionar "
                                + "la raíz del bundle SIWA.",
                        exception);
            }
        }

        throw new SiwaExecutionException(
                "No se encontró SIWA MiniRV. Compile '"
                        + BUNDLE_RELATIVE_PATH
                        + "' o configure -D"
                        + SYSTEM_PROPERTY
                        + "=/ruta/absoluta/siwa-minirv.");
    }

    /**
     * Normaliza una ruta, comprueba que sea un archivo regular y garantiza
     * que posea permiso de ejecución.
     */
    private static Resolution validate(
            Path path,
            String source)
            throws SiwaExecutionException {

        Path normalized =
                path
                        .toAbsolutePath()
                        .normalize();

        if (!Files.isRegularFile(
                normalized)) {

            throw new SiwaExecutionException(
                    "El ejecutable SIWA MiniRV no existe: "
                            + normalized);
        }

        if (!Files.isExecutable(
                normalized)) {

            normalized
                    .toFile()
                    .setExecutable(
                            true,
                            true);
        }

        if (!Files.isExecutable(
                normalized)) {

            throw new SiwaExecutionException(
                    "SIWA MiniRV existe, pero no tiene "
                            + "permiso de ejecución: "
                            + normalized);
        }

        return new Resolution(
                normalized,
                source);
    }

    /**
     * Convierte una URL del bundle en una ruta del sistema de archivos.
     */
    private static Path toPath(
            URL url)
            throws SiwaExecutionException {

        try {

            URI uri =
                    url.toURI();

            return Path.of(
                    uri);

        } catch (URISyntaxException
                | IllegalArgumentException exception) {

            throw new SiwaExecutionException(
                    "No fue posible convertir la URL "
                            + "del bundle a una ruta: "
                            + url,
                    exception);
        }
    }

    /**
     * Resultado normalizado de resolver el ejecutable MiniRV.
     */
    public record Resolution(
            Path executable,
            String source) {

        public Resolution {

            if (executable != null) {

                executable =
                        executable
                                .toAbsolutePath()
                                .normalize();
            }

            source =
                    source == null
                            ? ""
                            : source;
        }
    }
}