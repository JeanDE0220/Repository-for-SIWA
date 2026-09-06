/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.compatibility;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Status;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import cr.ac.tec.siwa.eclipse.validation.SiwaUnsupportedElement;
import cr.ac.tec.siwa.eclipse.validation.SiwaUnsupportedElementType;

/**
 * Stores SIWA-compatible functions and libraries
 * registered by the user for a specific project.
 *
 * Project-specific compatibility is stored in:
 *
 * .siwa/functions.json
 * .siwa/libraries.json
 */
public final class SiwaCompatibilityStore {

    private static final String CONFIG_FOLDER =
            ".siwa";

    private static final String FUNCTIONS_FILE =
            "functions.json";

    private static final String LIBRARIES_FILE =
            "libraries.json";

    private static final Gson GSON =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .create();

    private SiwaCompatibilityStore() {
        // Utility class.
    }

    // =========================================================
    // REGISTER
    // =========================================================

    /**
     * Registers an unsupported element as compatible.
     */
    public static void register(
            IProject project,
            SiwaUnsupportedElement element)
            throws CoreException {

        if (!isValidProject(project)
                || element == null) {

            return;
        }

        switch (element.type()) {

            case FUNCTION:

                registerFunction(
                        project,
                        element.name());

                break;

            case LIBRARY:

                registerLibrary(
                        project,
                        element.name());

                break;

            default:
                break;
        }
    }

    /**
     * Registers one function.
     */
    public static void registerFunction(
            IProject project,
            String functionName)
            throws CoreException {

        if (!isValidName(functionName)) {
            return;
        }

        IFile file =
                getConfigurationFile(
                        project,
                        FUNCTIONS_FILE);

        JsonObject root =
                readOrCreateConfiguration(
                        file,
                        "functions");

        JsonArray functions =
                root.getAsJsonArray(
                        "functions");

        if (containsName(
                functions,
                functionName)) {

            return;
        }

        JsonObject function =
                new JsonObject();

        function.addProperty(
                "name",
                functionName.trim());

        function.addProperty(
                "description",
                "Registered as SIWA compatible by the user");

        functions.add(
                function);

        writeConfiguration(
                file,
                root);
    }

    /**
     * Registers one library.
     */
    public static void registerLibrary(
            IProject project,
            String libraryName)
            throws CoreException {

        if (!isValidName(libraryName)) {
            return;
        }

        IFile file =
                getConfigurationFile(
                        project,
                        LIBRARIES_FILE);

        JsonObject root =
                readOrCreateConfiguration(
                        file,
                        "libraries");

        JsonArray libraries =
                root.getAsJsonArray(
                        "libraries");

        if (containsName(
                libraries,
                libraryName)) {

            return;
        }

        JsonObject library =
                new JsonObject();

        library.addProperty(
                "name",
                libraryName.trim());

        libraries.add(
                library);

        writeConfiguration(
                file,
                root);
    }

    // =========================================================
    // READ REGISTERED ELEMENTS
    // =========================================================

    /**
     * Returns every compatibility element explicitly
     * registered by the current project.
     *
     * Base elements from resources/siwa are NOT returned
     * because the project must not edit those entries.
     */
    public static List<SiwaRegisteredElement>
            getRegisteredElements(
                    IProject project)
                    throws CoreException {

        List<SiwaRegisteredElement> result =
                new ArrayList<>();

        if (!isValidProject(project)) {
            return result;
        }

        loadRegisteredFunctions(
                project,
                result);

        loadRegisteredLibraries(
                project,
                result);

        return result;
    }

    /**
     * Reads project functions.
     */
    private static void loadRegisteredFunctions(
            IProject project,
            List<SiwaRegisteredElement> result)
            throws CoreException {

        JsonArray functions =
                readArrayIfExists(
                        project,
                        FUNCTIONS_FILE,
                        "functions");

        for (JsonElement element : functions) {

            if (!element.isJsonObject()) {
                continue;
            }

            JsonObject object =
                    element.getAsJsonObject();

            if (!object.has("name")) {
                continue;
            }

            String name =
                    object.get("name")
                            .getAsString();

            String description = "";

            if (object.has("description")
                    && !object.get("description")
                            .isJsonNull()) {

                description =
                        object.get("description")
                                .getAsString();
            }

            result.add(
                    new SiwaRegisteredElement(
                            SiwaUnsupportedElementType.FUNCTION,
                            name,
                            description));
        }
    }

    /**
     * Reads project libraries.
     */
    private static void loadRegisteredLibraries(
            IProject project,
            List<SiwaRegisteredElement> result)
            throws CoreException {

        JsonArray libraries =
                readArrayIfExists(
                        project,
                        LIBRARIES_FILE,
                        "libraries");

        for (JsonElement element : libraries) {

            if (!element.isJsonObject()) {
                continue;
            }

            JsonObject object =
                    element.getAsJsonObject();

            if (!object.has("name")) {
                continue;
            }

            String name =
                    object.get("name")
                            .getAsString();

            result.add(
                    new SiwaRegisteredElement(
                            SiwaUnsupportedElementType.LIBRARY,
                            name,
                            ""));
        }
    }

    // =========================================================
    // EDIT
    // =========================================================

    /**
     * Modifies a project-specific compatibility entry.
     */
    public static void update(
            IProject project,
            SiwaRegisteredElement original,
            String newName,
            String newDescription)
            throws CoreException {

        if (!isValidProject(project)
                || original == null
                || !isValidName(newName)) {

            return;
        }

        switch (original.type()) {

            case FUNCTION:

                updateEntry(
                        project,
                        FUNCTIONS_FILE,
                        "functions",
                        original.name(),
                        newName,
                        newDescription,
                        true);

                break;

            case LIBRARY:

                updateEntry(
                        project,
                        LIBRARIES_FILE,
                        "libraries",
                        original.name(),
                        newName,
                        "",
                        false);

                break;

            default:
                break;
        }
    }

    /**
     * Updates one JSON registration.
     */
    private static void updateEntry(
            IProject project,
            String fileName,
            String arrayName,
            String oldName,
            String newName,
            String newDescription,
            boolean hasDescription)
            throws CoreException {

        IFile file =
                getConfigurationFile(
                        project,
                        fileName);

        JsonObject root =
                readOrCreateConfiguration(
                        file,
                        arrayName);

        JsonArray array =
                root.getAsJsonArray(
                        arrayName);

        String normalizedNewName =
                newName.trim();

        /*
         * Do not allow two project registrations
         * with the same name.
         */
        if (!oldName.equalsIgnoreCase(
                normalizedNewName)
                && containsName(
                        array,
                        normalizedNewName)) {

            throw new CoreException(
                    Status.error(
                            "A SIWA compatibility entry named '"
                                    + normalizedNewName
                                    + "' already exists."));
        }

        JsonObject target =
                findByName(
                        array,
                        oldName);

        if (target == null) {

            throw new CoreException(
                    Status.error(
                            "Unable to find registered SIWA element '"
                                    + oldName
                                    + "'."));
        }

        target.addProperty(
                "name",
                normalizedNewName);

        if (hasDescription) {

            target.addProperty(
                    "description",
                    newDescription == null
                            ? ""
                            : newDescription.trim());
        }

        writeConfiguration(
                file,
                root);
    }

    // =========================================================
    // REMOVE
    // =========================================================

    /**
     * Removes a project-specific compatibility entry.
     */
    public static void remove(
            IProject project,
            SiwaRegisteredElement element)
            throws CoreException {

        if (!isValidProject(project)
                || element == null) {

            return;
        }

        switch (element.type()) {

            case FUNCTION:

                removeEntry(
                        project,
                        FUNCTIONS_FILE,
                        "functions",
                        element.name());

                break;

            case LIBRARY:

                removeEntry(
                        project,
                        LIBRARIES_FILE,
                        "libraries",
                        element.name());

                break;

            default:
                break;
        }
    }

    /**
     * Removes one entry from a project JSON file.
     */
    private static void removeEntry(
            IProject project,
            String fileName,
            String arrayName,
            String name)
            throws CoreException {

        IFolder folder =
                project.getFolder(
                        CONFIG_FOLDER);

        if (!folder.exists()) {
            return;
        }

        IFile file =
                folder.getFile(
                        fileName);

        if (!file.exists()) {
            return;
        }

        JsonObject root =
                readConfiguration(
                        file);

        if (!root.has(arrayName)
                || !root.get(arrayName)
                        .isJsonArray()) {

            return;
        }

        JsonArray array =
                root.getAsJsonArray(
                        arrayName);

        boolean removed = false;

        for (int index = array.size() - 1;
                index >= 0;
                index--) {

            JsonElement element =
                    array.get(index);

            if (!element.isJsonObject()) {
                continue;
            }

            JsonObject object =
                    element.getAsJsonObject();

            if (!object.has("name")) {
                continue;
            }

            String existingName =
                    object.get("name")
                            .getAsString();

            if (existingName.equalsIgnoreCase(
                    name)) {

                array.remove(index);
                removed = true;
            }
        }

        if (removed) {

            writeConfiguration(
                    file,
                    root);
        }
    }

    // =========================================================
    // COMPATIBILITY LOOKUP
    // =========================================================

    public static boolean isFunctionRegistered(
            IProject project,
            String functionName) {

        return isRegistered(
                project,
                FUNCTIONS_FILE,
                "functions",
                functionName);
    }

    public static boolean isLibraryRegistered(
            IProject project,
            String libraryName) {

        return isRegistered(
                project,
                LIBRARIES_FILE,
                "libraries",
                libraryName);
    }

    private static boolean isRegistered(
            IProject project,
            String fileName,
            String arrayName,
            String name) {

        if (!isValidProject(project)
                || !isValidName(name)) {

            return false;
        }

        IFolder folder =
                project.getFolder(
                        CONFIG_FOLDER);

        if (!folder.exists()) {
            return false;
        }

        IFile file =
                folder.getFile(
                        fileName);

        if (!file.exists()) {
            return false;
        }

        try {

            JsonObject root =
                    readConfiguration(
                            file);

            if (!root.has(arrayName)
                    || !root.get(arrayName)
                            .isJsonArray()) {

                return false;
            }

            return containsName(
                    root.getAsJsonArray(
                            arrayName),
                    name);

        } catch (CoreException
                | RuntimeException exception) {

            return false;
        }
    }

    // =========================================================
    // JSON HELPERS
    // =========================================================

    private static JsonObject findByName(
            JsonArray array,
            String name) {

        for (JsonElement element : array) {

            if (!element.isJsonObject()) {
                continue;
            }

            JsonObject object =
                    element.getAsJsonObject();

            if (!object.has("name")) {
                continue;
            }

            if (object.get("name")
                    .getAsString()
                    .equalsIgnoreCase(name)) {

                return object;
            }
        }

        return null;
    }

    private static boolean containsName(
            JsonArray array,
            String name) {

        return findByName(
                array,
                name) != null;
    }

    private static JsonArray readArrayIfExists(
            IProject project,
            String fileName,
            String arrayName)
            throws CoreException {

        IFolder folder =
                project.getFolder(
                        CONFIG_FOLDER);

        if (!folder.exists()) {
            return new JsonArray();
        }

        IFile file =
                folder.getFile(
                        fileName);

        if (!file.exists()) {
            return new JsonArray();
        }

        JsonObject root =
                readConfiguration(
                        file);

        if (!root.has(arrayName)
                || !root.get(arrayName)
                        .isJsonArray()) {

            return new JsonArray();
        }

        return root.getAsJsonArray(
                arrayName);
    }

    private static IFile getConfigurationFile(
            IProject project,
            String fileName)
            throws CoreException {

        if (!isValidProject(project)) {

            throw new CoreException(
                    Status.error(
                            "Invalid Eclipse project."));
        }

        IFolder folder =
                project.getFolder(
                        CONFIG_FOLDER);

        if (!folder.exists()) {

            folder.create(
                    true,
                    true,
                    new NullProgressMonitor());
        }

        return folder.getFile(
                fileName);
    }

    private static JsonObject readOrCreateConfiguration(
            IFile file,
            String arrayName)
            throws CoreException {

        if (!file.exists()) {

            JsonObject root =
                    new JsonObject();

            root.addProperty(
                    "author",
                    "Jean Paul Dobrosky Espinoza");

            root.add(
                    arrayName,
                    new JsonArray());

            return root;
        }

        JsonObject root =
                readConfiguration(
                        file);

        if (!root.has(arrayName)
                || !root.get(arrayName)
                        .isJsonArray()) {

            root.add(
                    arrayName,
                    new JsonArray());
        }

        return root;
    }

    private static JsonObject readConfiguration(
            IFile file)
            throws CoreException {

        try (
            InputStream input =
                    file.getContents();

            Reader reader =
                    new InputStreamReader(
                            input,
                            StandardCharsets.UTF_8)
        ) {

            JsonElement element =
                    JsonParser.parseReader(
                            reader);

            if (!element.isJsonObject()) {

                throw new CoreException(
                        Status.error(
                                "Invalid SIWA compatibility JSON: "
                                        + file.getFullPath()));
            }

            return element.getAsJsonObject();

        } catch (IOException exception) {

            throw new CoreException(
                    Status.error(
                            "Unable to read SIWA compatibility file: "
                                    + file.getFullPath(),
                            exception));

        } catch (RuntimeException exception) {

            throw new CoreException(
                    Status.error(
                            "Invalid SIWA compatibility file: "
                                    + file.getFullPath(),
                            exception));
        }
    }

    private static void writeConfiguration(
            IFile file,
            JsonObject root)
            throws CoreException {

        String json =
                GSON.toJson(
                        root);

        byte[] bytes =
                json.getBytes(
                        StandardCharsets.UTF_8);

        ByteArrayInputStream input =
                new ByteArrayInputStream(
                        bytes);

        if (file.exists()) {

            file.setContents(
                    input,
                    true,
                    true,
                    new NullProgressMonitor());

        } else {

            file.create(
                    input,
                    true,
                    new NullProgressMonitor());
        }
    }

    // =========================================================
    // GENERAL HELPERS
    // =========================================================

    private static boolean isValidProject(
            IProject project) {

        return project != null
                && project.exists()
                && project.isOpen();
    }

    private static boolean isValidName(
            String name) {

        return name != null
                && !name.isBlank();
    }
}