/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.toolchain;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

import java.nio.charset.StandardCharsets;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import java.util.Objects;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;

import cr.ac.tec.siwa.eclipse.toolchain.SiwaToolchainConfiguration.CompilerMode;

/**
 * Guarda y carga la configuración de la cadena de herramientas RISC-V GCC
 * asociada con un proyecto SIWA.
 *
 * La configuración se almacena en:
 *
 * Project/.siwa/toolchain.json
 *
 * AUTO_DETECT no persiste una ruta absoluta del compilador; PATH se consulta
 * de nuevo cada vez que se carga la configuración.
 *
 * MANUAL persiste la ruta del ejecutable seleccionado.
 */
public final class SiwaToolchainStore {

    /**
     * Directorio interno del proyecto utilizado para persistir
     * configuración propia de SIWA.
     */
    private static final String SIWA_FOLDER =
            ".siwa";

    /**
     * Nombre del archivo JSON que almacena la configuración del compilador.
     */
    private static final String TOOLCHAIN_FILE =
            "toolchain.json";

    /**
     * Autor registrado en la representación persistida de la configuración.
     */
    private static final String AUTHOR =
            "Jean Paul Dobrosky Espinoza";

    /**
     * Serializador JSON utilizado para leer y escribir toolchain.json.
     */
    private static final Gson GSON =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .create();

    private SiwaToolchainStore() {
        // Clase utilitaria; no debe instanciarse.
    }

    /**
     * Carga la configuración de la cadena de herramientas del proyecto.
     *
     * Si toolchain.json no existe, crea y persiste una configuración automática.
     *
     * @param project proyecto SIWA de Eclipse
     * @return configuración de la cadena de herramientas del proyecto
     * @throws CoreException si la configuración no puede leerse o crearse
     */
    public static SiwaToolchainConfiguration
            loadOrCreate(
                    IProject project)
                    throws CoreException {

        validateProject(
                project);

        IFile file =
                getConfigurationFile(
                        project);

        if (!file.exists()) {

            SiwaToolchainConfiguration configuration =
                    createAutomaticConfiguration();

            save(
                    project,
                    configuration);

            return configuration;
        }

        return load(
                project);
    }

    /**
     * Carga una configuración existente de la cadena de herramientas.
     *
     * Si el archivo no existe, devuelve una configuración automática sin crear
     * el archivo.
     *
     * @param project proyecto de Eclipse
     * @return configuración cargada
     * @throws CoreException si el archivo es inválido
     */
    public static SiwaToolchainConfiguration load(
            IProject project)
            throws CoreException {

        validateProject(
                project);

        IFile file =
                getConfigurationFile(
                        project);

        if (!file.exists()) {

            return createAutomaticConfiguration();
        }

        String json =
                readFile(
                        file);

        PersistedConfiguration persisted;

        try {

            persisted =
                    GSON.fromJson(
                            json,
                            PersistedConfiguration.class);

        } catch (JsonSyntaxException exception) {

            throw new CoreException(
                    Status.error(
                            "Invalid SIWA toolchain configuration in "
                                    + file.getProjectRelativePath()
                                    + ".",
                            exception));
        }

        if (persisted == null
                || persisted.compilerMode == null
                || persisted.compilerMode.isBlank()) {

            throw new CoreException(
                    Status.error(
                            "SIWA toolchain configuration does not "
                                    + "define compilerMode."));
        }

        CompilerMode mode;

        try {

            mode =
                    CompilerMode.valueOf(
                            persisted.compilerMode);

        } catch (IllegalArgumentException exception) {

            throw new CoreException(
                    Status.error(
                            "Unknown SIWA compiler mode: "
                                    + persisted.compilerMode,
                            exception));
        }

        if (mode == CompilerMode.AUTO_DETECT) {

            /*
             * AUTO_DETECT vuelve a resolver deliberadamente el compilador mediante el PATH actual.
             */
            return createAutomaticConfiguration();
        }

        if (persisted.compilerExecutable == null
                || persisted.compilerExecutable.isBlank()) {

            throw new CoreException(
                    Status.error(
                            "Manual SIWA toolchain configuration "
                                    + "does not define a compiler path."));
        }

        try {

            return SiwaToolchainConfiguration.manual(
                    Path.of(
                            persisted.compilerExecutable));

        } catch (InvalidPathException exception) {

            throw new CoreException(
                    Status.error(
                            "Invalid manual GCC path in "
                                    + TOOLCHAIN_FILE
                                    + ": "
                                    + persisted.compilerExecutable,
                            exception));
        }
    }

    /**
     * Guarda la configuración de la cadena de herramientas del proyecto.
     *
     * AUTO_DETECT:
     * solo persiste el modo.
     *
     * MANUAL:
     * persiste el modo y la ruta absoluta del compilador.
     *
     * @param project proyecto de Eclipse
     * @param configuration configuración que se desea guardar
     * @throws CoreException si la configuración no puede escribirse
     */
    public static void save(
            IProject project,
            SiwaToolchainConfiguration configuration)
            throws CoreException {

        validateProject(
                project);

        Objects.requireNonNull(
                configuration,
                "Toolchain configuration cannot be null.");

        ensureSiwaFolder(
                project);

        PersistedConfiguration persisted =
                new PersistedConfiguration();

        persisted.author =
                AUTHOR;

        persisted.compilerMode =
                configuration
                        .getCompilerMode()
                        .name();

        /*
         * El modo automático debe permanecer portable; no se persiste la ruta /usr/bin/... detectada actualmente.
         */
        if (configuration.getCompilerMode()
                == CompilerMode.MANUAL) {

            persisted.compilerExecutable =
                    configuration
                            .getCompilerExecutableString();
        }

        String json =
                GSON.toJson(
                        persisted);

        writeFile(
                getConfigurationFile(
                        project),
                json);
    }

    /**
     * Restablece la detección automática de GCC mediante PATH y persiste
     * esa configuración.
     *
     * @param project proyecto de Eclipse
     * @return configuración automática
     * @throws CoreException si no puede guardarse
     */
    public static SiwaToolchainConfiguration
            resetToAutomatic(
                    IProject project)
                    throws CoreException {

        SiwaToolchainConfiguration configuration =
                createAutomaticConfiguration();

        save(
                project,
                configuration);

        return configuration;
    }

    /**
     * Indica si el proyecto ya posee una configuración SIWA persistida.
     */
    public static boolean hasConfiguration(
            IProject project) {

        return project != null
                && project.isAccessible()
                && getConfigurationFile(
                        project)
                        .exists();
    }

    /**
     * Devuelve el archivo de Eclipse utilizado para persistir la configuración.
     */
    public static IFile getConfigurationFile(
            IProject project) {

        return project
                .getFolder(
                        SIWA_FOLDER)
                .getFile(
                        TOOLCHAIN_FILE);
    }

    /**
     * Crea una configuración utilizando el detector automático actual; AUTO_DETECT sigue siendo válido aunque GCC esté temporalmente ausente.
     */
    private static SiwaToolchainConfiguration
            createAutomaticConfiguration() {

        SiwaToolchainConfiguration detected =
                SiwaToolchainConfiguration
                        .fromAutomaticDetection();

        if (detected != null) {

            return detected;
        }

        return new SiwaToolchainConfiguration(
                CompilerMode.AUTO_DETECT,
                null);
    }

    /**
     * Garantiza la existencia del directorio Project/.siwa.
     */
    private static void ensureSiwaFolder(
            IProject project)
            throws CoreException {

        IFolder folder =
                project.getFolder(
                        SIWA_FOLDER);

        if (!folder.exists()) {

            folder.create(
                    true,
                    true,
                    null);
        }
    }

    /**
     * Lee un archivo UTF-8 del workspace.
     */
    private static String readFile(
            IFile file)
            throws CoreException {

        try (
            InputStream input =
                    file.getContents()
        ) {

            return new String(
                    input.readAllBytes(),
                    StandardCharsets.UTF_8);

        } catch (IOException exception) {

            throw new CoreException(
                    Status.error(
                            "Unable to read SIWA toolchain "
                                    + "configuration.",
                            exception));
        }
    }

    /**
     * Escribe un archivo UTF-8 del workspace.
     */
    private static void writeFile(
            IFile file,
            String content)
            throws CoreException {

        byte[] bytes =
                content.getBytes(
                        StandardCharsets.UTF_8);

        try (
            ByteArrayInputStream input =
                    new ByteArrayInputStream(
                            bytes)
        ) {

            if (file.exists()) {

                file.setContents(
                        input,
                        true,
                        true,
                        null);

            } else {

                file.create(
                        input,
                        true,
                        null);
            }

        } catch (IOException exception) {

            throw new CoreException(
                    Status.error(
                            "Unable to write SIWA toolchain "
                                    + "configuration.",
                            exception));
        }
    }

    /**
     * Valida la referencia al proyecto de Eclipse.
     */
    private static void validateProject(
            IProject project)
            throws CoreException {

        if (project == null
                || !project.isAccessible()) {

            throw new CoreException(
                    Status.error(
                            "SIWA toolchain configuration requires "
                                    + "an accessible Eclipse project."));
        }
    }

    /**
     * Representación JSON almacenada en Project/.siwa/toolchain.json.
     */
    private static final class PersistedConfiguration {

        /*
         * Campo utilizado indirectamente por Gson durante la serialización y deserialización.
         */
        @SuppressWarnings("unused")
        private String author;

        private String compilerMode;

        private String compilerExecutable;
    }
}