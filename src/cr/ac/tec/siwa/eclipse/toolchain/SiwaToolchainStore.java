/* Created by: Jean Paul Dobrosky Espinoza */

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
 * Stores and loads the RISC-V GCC toolchain
 * configuration associated with a SIWA project.
 *
 * Stage 20.3:
 *
 * Configuration is stored inside:
 *
 * Project/.siwa/toolchain.json
 *
 * AUTO_DETECT mode intentionally does not persist
 * an absolute compiler path. The current PATH is
 * checked again whenever the configuration is loaded.
 *
 * MANUAL mode persists the selected executable path.
 */
public final class SiwaToolchainStore {

    private static final String SIWA_FOLDER =
            ".siwa";

    private static final String TOOLCHAIN_FILE =
            "toolchain.json";

    private static final String AUTHOR =
            "Jean Paul Dobrosky Espinoza";

    private static final Gson GSON =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .create();

    private SiwaToolchainStore() {
        // Utility class.
    }

    /**
     * Loads the project toolchain configuration.
     *
     * If toolchain.json does not exist, an automatic
     * configuration is created and persisted.
     *
     * @param project SIWA Eclipse project
     * @return project toolchain configuration
     * @throws CoreException if configuration cannot
     *         be read or created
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
     * Loads an existing toolchain configuration.
     *
     * If the file does not exist, an automatic
     * configuration is returned without creating
     * the file.
     *
     * @param project Eclipse project
     * @return loaded configuration
     * @throws CoreException if the file is invalid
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
             * AUTO_DETECT intentionally resolves the
             * compiler again from the current PATH.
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
     * Saves the project toolchain configuration.
     *
     * AUTO_DETECT:
     * only the mode is persisted.
     *
     * MANUAL:
     * mode and absolute compiler path are persisted.
     *
     * @param project Eclipse project
     * @param configuration configuration to save
     * @throws CoreException if the configuration
     *         cannot be written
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
         * Automatic mode must remain portable.
         *
         * Do not persist the currently detected
         * /usr/bin/... path.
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
     * Resets the project to automatic PATH-based
     * GCC detection and persists that setting.
     *
     * @param project Eclipse project
     * @return automatic configuration
     * @throws CoreException if it cannot be saved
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
     * Returns true when the project already has
     * a persisted SIWA toolchain configuration.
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
     * Returns the Eclipse file handle used for
     * toolchain persistence.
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
     * Creates a configuration using the current
     * automatic GCC detector.
     *
     * AUTO_DETECT remains a valid configuration
     * even when GCC is temporarily unavailable.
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
     * Ensures that Project/.siwa exists.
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
     * Reads a UTF-8 workspace file.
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
     * Writes a UTF-8 workspace file.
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
     * Validates the Eclipse project handle.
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
     * JSON representation stored in
     * Project/.siwa/toolchain.json.
     */
    private static final class PersistedConfiguration {

        /*
         * Used indirectly by Gson during
         * serialization/deserialization.
         */
        @SuppressWarnings("unused")
        private String author;

        private String compilerMode;

        private String compilerExecutable;
    }
}