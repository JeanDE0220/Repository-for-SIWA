/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Administra la persistencia de funciones y bibliotecas registradas
 * por el usuario como compatibles con SIWA para un proyecto específico.
 *
 * <p>La compatibilidad definida por el proyecto se almacena dentro
 * de la carpeta {@code .siwa} mediante los archivos:
 * <ul>
 *   <li>{@code .siwa/functions.json}</li>
 *   <li>{@code .siwa/libraries.json}</li>
 * </ul>
 *
 * <p>La clase permite registrar, consultar, editar y eliminar elementos
 * sin modificar la configuración base incluida en los recursos de SIWA.
 */
public final class SiwaCompatibilityStore {

    /** Carpeta del proyecto donde se almacena la configuración local. */
    private static final String CONFIG_FOLDER =
            ".siwa";

    /** Archivo JSON que contiene las funciones registradas. */
    private static final String FUNCTIONS_FILE =
            "functions.json";

    /** Archivo JSON que contiene las bibliotecas registradas. */
    private static final String LIBRARIES_FILE =
            "libraries.json";

    /** Serializador JSON utilizado para persistir la configuración. */
    private static final Gson GSON =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .create();

    private SiwaCompatibilityStore() {
        // Clase de utilidad.
    }

    // =========================================================
    // REGISTRO
    // =========================================================

    /**
     * Registra como compatible un elemento previamente identificado
     * como no soportado.
     *
     * @param project proyecto donde se almacenará el registro
     * @param element elemento que se desea registrar
     * @throws CoreException si no puede actualizarse la configuración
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
     * Registra una función como compatible con SIWA.
     *
     * @param project proyecto donde se almacenará el registro
     * @param functionName nombre de la función
     * @throws CoreException si no puede actualizarse el archivo JSON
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
     * Registra una biblioteca como compatible con SIWA.
     *
     * @param project proyecto donde se almacenará el registro
     * @param libraryName nombre de la biblioteca
     * @throws CoreException si no puede actualizarse el archivo JSON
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
    // LECTURA DE ELEMENTOS REGISTRADOS
    // =========================================================

    /**
     * Obtiene todos los elementos de compatibilidad registrados
     * explícitamente por el proyecto actual.
     *
     * <p>Los elementos base incluidos en {@code resources/siwa} no se
     * devuelven porque esta capa no debe modificar la configuración
     * incorporada con el complemento.
     *
     * @param project proyecto que se desea consultar
     * @return elementos registrados específicamente por el proyecto
     * @throws CoreException si la configuración no puede leerse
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
     * Lee las funciones registradas por el proyecto y las incorpora
     * a la lista de resultados.
     *
     * @param project proyecto consultado
     * @param result lista donde se agregarán los elementos encontrados
     * @throws CoreException si el archivo no puede leerse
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
     * Lee las bibliotecas registradas por el proyecto y las incorpora
     * a la lista de resultados.
     *
     * @param project proyecto consultado
     * @param result lista donde se agregarán los elementos encontrados
     * @throws CoreException si el archivo no puede leerse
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
    // EDICIÓN
    // =========================================================

    /**
     * Modifica un registro de compatibilidad específico del proyecto.
     *
     * @param project proyecto propietario del registro
     * @param original elemento actualmente registrado
     * @param newName nuevo nombre
     * @param newDescription nueva descripción
     * @throws CoreException si la configuración no puede actualizarse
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
     * Actualiza una entrada concreta dentro de un archivo JSON.
     *
     * @param project proyecto propietario
     * @param fileName nombre del archivo de configuración
     * @param arrayName nombre del arreglo JSON
     * @param oldName nombre actual
     * @param newName nuevo nombre
     * @param newDescription nueva descripción
     * @param hasDescription indica si el tipo admite descripción
     * @throws CoreException si la entrada no existe, está duplicada
     *         o no puede persistirse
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
         * No se permiten dos registros del proyecto
         * con el mismo nombre.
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
    // ELIMINACIÓN
    // =========================================================

    /**
     * Elimina un registro de compatibilidad específico del proyecto.
     *
     * @param project proyecto propietario del registro
     * @param element elemento que se desea eliminar
     * @throws CoreException si no puede actualizarse la configuración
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
     * Elimina una entrada de uno de los archivos JSON del proyecto.
     *
     * @param project proyecto propietario
     * @param fileName archivo de configuración
     * @param arrayName arreglo JSON que contiene la entrada
     * @param name nombre que se desea eliminar
     * @throws CoreException si el archivo no puede leerse o escribirse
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
    // CONSULTA DE COMPATIBILIDAD
    // =========================================================

    /**
     * Comprueba si una función está registrada como compatible
     * en la configuración específica del proyecto.
     *
     * @param project proyecto que se desea consultar
     * @param functionName nombre de la función
     * @return {@code true} si existe el registro
     */
    public static boolean isFunctionRegistered(
            IProject project,
            String functionName) {

        return isRegistered(
                project,
                FUNCTIONS_FILE,
                "functions",
                functionName);
    }

    /**
     * Comprueba si una biblioteca está registrada como compatible
     * en la configuración específica del proyecto.
     *
     * @param project proyecto que se desea consultar
     * @param libraryName nombre de la biblioteca
     * @return {@code true} si existe el registro
     */
    public static boolean isLibraryRegistered(
            IProject project,
            String libraryName) {

        return isRegistered(
                project,
                LIBRARIES_FILE,
                "libraries",
                libraryName);
    }

    /**
     * Consulta un nombre dentro de un archivo de compatibilidad.
     *
     * @param project proyecto que se desea consultar
     * @param fileName archivo JSON
     * @param arrayName arreglo que contiene los registros
     * @param name nombre buscado
     * @return {@code true} si el nombre está registrado
     */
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
    // UTILIDADES JSON
    // =========================================================

    /**
     * Busca una entrada JSON por nombre ignorando mayúsculas y minúsculas.
     *
     * @param array arreglo que contiene los registros
     * @param name nombre buscado
     * @return objeto encontrado o {@code null}
     */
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

    /**
     * Determina si un arreglo contiene una entrada con el nombre indicado.
     *
     * @param array arreglo consultado
     * @param name nombre buscado
     * @return {@code true} si existe la entrada
     */
    private static boolean containsName(
            JsonArray array,
            String name) {

        return findByName(
                array,
                name) != null;
    }

    /**
     * Obtiene un arreglo de configuración cuando el archivo y el miembro
     * existen; en caso contrario devuelve un arreglo vacío.
     *
     * @param project proyecto consultado
     * @param fileName nombre del archivo
     * @param arrayName nombre del arreglo JSON
     * @return arreglo encontrado o arreglo vacío
     * @throws CoreException si un archivo existente no puede leerse
     */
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

    /**
     * Obtiene el archivo de configuración y crea la carpeta {@code .siwa}
     * cuando todavía no existe.
     *
     * @param project proyecto propietario
     * @param fileName nombre del archivo
     * @return recurso Eclipse correspondiente al archivo
     * @throws CoreException si el proyecto no es válido o no puede
     *         crearse la carpeta
     */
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

    /**
     * Lee una configuración existente o crea el modelo JSON inicial
     * cuando el archivo todavía no existe.
     *
     * @param file archivo de configuración
     * @param arrayName nombre del arreglo principal
     * @return objeto JSON listo para ser utilizado
     * @throws CoreException si una configuración existente no puede leerse
     */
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

    /**
     * Lee y valida la raíz JSON de un archivo de compatibilidad.
     *
     * @param file archivo que se desea leer
     * @return objeto raíz de la configuración
     * @throws CoreException si el archivo no puede leerse o el JSON es inválido
     */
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

    /**
     * Serializa y escribe una configuración JSON utilizando UTF-8.
     *
     * @param file archivo de destino
     * @param root objeto raíz que se desea persistir
     * @throws CoreException si Eclipse no puede escribir el recurso
     */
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
    // UTILIDADES GENERALES
    // =========================================================

    /**
     * Comprueba que un proyecto exista y se encuentre abierto.
     *
     * @param project proyecto que se desea validar
     * @return {@code true} si puede utilizarse para la configuración
     */
    private static boolean isValidProject(
            IProject project) {

        return project != null
                && project.exists()
                && project.isOpen();
    }

    /**
     * Comprueba que un nombre de compatibilidad tenga contenido.
     *
     * @param name nombre que se desea validar
     * @return {@code true} si no es nulo ni vacío
     */
    private static boolean isValidName(
            String name) {

        return name != null
                && !name.isBlank();
    }
}