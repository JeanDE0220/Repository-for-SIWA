/* Created by: Jean Paul Dobrosky Espinoza */

/*
 * Proyecto: SIWA - complemento Eclipse.
 *
 * Corrección: OE1-H05.
 *
 * Responsabilidades:
 *
 * 1. Habilitar la naturaleza SIWA y el soporte C de CDT.
 * 2. Asociar los archivos C y H con el editor de CDT.
 * 3. Consultar el GCC RISC-V configurado por el proyecto.
 * 4. Descubrir sus rutas de inclusión y macros predefinidas.
 * 5. Registrar dichas entradas para el análisis CDT.
 * 6. Conservar las entradas existentes del usuario.
 * 7. Registrar las entradas agregadas por SIWA.
 *
 * Problema corregido:
 *
 * La versión anterior guardaba todas las rutas y macros
 * en una propiedad persistente de Eclipse.
 *
 * Cuando el valor superaba el límite permitido,
 * Eclipse generaba el error:
 *
 * "Could not set property: cdtRiscvEntries.
 *  Value is too long."
 *
 * Solución:
 *
 * Conservar la información de seguimiento dentro de:
 *
 * Project/.siwa/cdt-indexer-entries.txt
 *
 * El archivo se administra automáticamente.
 *
 * Restricciones:
 *
 * - No modificar GCC.
 * - No modificar RTL.
 * - No modificar MiniRV.
 * - No modificar el ELF.
 * - Mantener rv32i_zicsr e ilp32.
 * - Mantener el flujo freestanding.
 */

package cr.ac.tec.siwa.eclipse.ui;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.eclipse.cdt.core.model.CoreModel;
import org.eclipse.cdt.core.model.ICProject;
import org.eclipse.cdt.core.model.IIncludeEntry;
import org.eclipse.cdt.core.model.IMacroEntry;
import org.eclipse.cdt.core.model.IPathEntry;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.QualifiedName;
import org.eclipse.core.runtime.Status;

import org.eclipse.jface.dialogs.MessageDialog;

import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;

import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.ide.IDE;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;
import cr.ac.tec.siwa.eclipse.core.SiwaProjectService;

import cr.ac.tec.siwa.eclipse.toolchain.SiwaToolchainConfiguration;
import cr.ac.tec.siwa.eclipse.toolchain.SiwaToolchainStore;

/**
 * Habilita SIWA desde la interfaz Eclipse.
 *
 * También configura el editor C de CDT
 * y sincroniza la información necesaria
 * para analizar código del objetivo RISC-V.
 */
public final class EnableSiwaSupportHandler
        extends AbstractHandler {

    /**
     * Editor C/C++ de Eclipse CDT.
     */
    private static final String C_EDITOR_ID =
            "org.eclipse.cdt.ui.editor.CEditor";

    /**
     * Tiempo máximo de consulta al compilador.
     */
    private static final long GCC_QUERY_TIMEOUT_SECONDS = 10;

    /**
     * Propiedad utilizada por versiones anteriores.
     *
     * Se conserva únicamente para recuperar datos
     * antiguos cuando estén disponibles.
     *
     * NO se volverán a guardar listas grandes
     * mediante esta propiedad.
     */
    private static final QualifiedName CDT_ENTRIES_PROPERTY =
            new QualifiedName(
                    "cr.ac.tec.siwa.eclipse",
                    "cdtRiscvEntries");

    /**
     * Carpeta de configuración del proyecto SIWA.
     */
    private static final String SIWA_FOLDER =
            ".siwa";

    /**
     * Archivo que almacena las entradas de CDT
     * agregadas por SIWA.
     *
     * No está limitado a 2 KB como las propiedades
     * persistentes de Eclipse.
     */
    private static final String CDT_ENTRIES_FILE =
            "cdt-indexer-entries.txt";

    // =========================================================
    // COMANDO PRINCIPAL
    // =========================================================

    /**
     * Ejecuta Enable SIWA Support.
     *
     * Conserva la habilitación original
     * e incorpora la sincronización CDT.
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        ISelection selection =
                HandlerUtil.getCurrentSelection(event);

        IProject project =
                resolveProject(selection);

        if (project == null) {

            MessageDialog.openWarning(
                    HandlerUtil.getActiveShell(event),
                    "SIWA",
                    "Selecciona primero un proyecto Eclipse.");

            return null;
        }

        try {

            /*
             * Consultar el estado anterior.
             */
            boolean alreadyEnabled =
                    SiwaProjectService.isSiwaProject(
                            project);

            /*
             * Mantener la habilitación SIWA.
             *
             * Esto conserva:
             *
             * - Naturaleza SIWA.
             * - Naturaleza C de CDT.
             * - Builder SIWA.
             */
            SiwaProjectService.enableSiwaSupport(
                    project);

            /*
             * Mantener las asociaciones del editor.
             */
            configureCEditors(project);

            /*
             * Sincronizar CDT con GCC RISC-V.
             *
             * Un error de sincronización no debe
             * alterar los comandos GCC de SIWA.
             */
            String cdtResult;

            try {

                cdtResult =
                        synchronizeCdtIndex(project);

            } catch (IOException
                    | InterruptedException exception) {

                if (exception instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }

                cdtResult =
                        "El indexador CDT no pudo sincronizarse: "
                        + exception.getMessage()
                        + ". La compilación SIWA no se modificó.";

            } catch (CoreException exception) {

                cdtResult =
                        "No fue posible actualizar CDT: "
                        + exception.getMessage()
                        + ". La compilación SIWA no se modificó.";
            }

            /*
             * Mostrar el resultado al usuario.
             */
            if (alreadyEnabled) {

                MessageDialog.openInformation(
                        HandlerUtil.getActiveShell(event),
                        "SIWA",
                        "El soporte SIWA ya estaba habilitado "
                        + "para el proyecto '"
                        + project.getName()
                        + "'.\n\n"
                        + "Se verificaron la naturaleza C "
                        + "y las asociaciones del editor CDT.\n\n"
                        + cdtResult);

            } else {

                MessageDialog.openInformation(
                        HandlerUtil.getActiveShell(event),
                        "SIWA",
                        "El soporte SIWA se habilitó correctamente "
                        + "para el proyecto '"
                        + project.getName()
                        + "'.\n\n"
                        + "El proyecto se preparó para edición "
                        + "C y Content Assist.\n\n"
                        + cdtResult);
            }

        } catch (CoreException exception) {

            throw new ExecutionException(
                    "No se pudo habilitar el soporte SIWA.",
                    exception);
        }

        return null;
    }

    // =========================================================
    // SINCRONIZACION CDT / GCC
    // =========================================================

    /**
     * Sincroniza las rutas de cabeceras y macros
     * del compilador RISC-V con el modelo CDT.
     *
     * Utiliza el toolchain configurado por el proyecto,
     * sin buscar cabeceras del compilador anfitrión.
     *
     * No compila ni enlaza programas.
     *
     * @param project proyecto Eclipse SIWA
     * @return resumen de sincronización
     */
    private static String synchronizeCdtIndex(
            IProject project)
            throws CoreException,
            IOException,
            InterruptedException {

        /*
         * Recuperar el compilador seleccionado.
         */
        SiwaToolchainConfiguration configuration =
                SiwaToolchainStore.load(project);

        Path compiler =
                configuration.getCompilerExecutable();

        if (compiler == null
                || !Files.isRegularFile(compiler)
                || !Files.isExecutable(compiler)) {

            return "CDT: no se encontraron rutas nuevas. "
                    + "Configura primero un GCC RISC-V ejecutable.";
        }

        /*
         * Verificar el objetivo del compilador.
         */
        String target =
                queryGcc(
                        compiler,
                        "-dumpmachine").strip();

        if (!target.toLowerCase(Locale.ROOT)
                .contains("riscv")) {

            return "CDT: no se modificó el proyecto. "
                    + "El compilador indica el objetivo '"
                    + target
                    + "', que no es RISC-V.";
        }

        /*
         * Recuperar el perfil oficial SIWA.
         */
        var profile =
                SiwaArchitecture
                        .getInstance()
                        .getProfile();

        if (profile == null
                || profile.getIsa() == null
                || profile.getIsa().getGccMarch() == null
                || profile.getAbi() == null) {

            return "CDT: falta configurar la ISA/ABI "
                    + "del perfil SIWA.";
        }

        String march =
                "-march="
                + profile.getIsa()
                        .getGccMarch()
                        .strip();

        String abi =
                "-mabi="
                + profile.getAbi()
                        .strip()
                        .toLowerCase(Locale.ROOT);

        /*
         * Mantener la ISA/ABI de auditoría.
         */
        if (!"-march=rv32i_zicsr".equals(march)
                || !"-mabi=ilp32".equals(abi)) {

            return "CDT: el perfil SIWA no coincide "
                    + "con rv32i_zicsr/ilp32. "
                    + "La configuración no se modificó.";
        }

        /*
         * Consultar las rutas de cabeceras.
         */
        String includesText =
                queryGcc(
                        compiler,
                        march,
                        abi,
                        "-std=gnu11",
                        "-ffreestanding",
                        "-E",
                        "-v",
                        "-x",
                        "c",
                        "-");

        Set<Path> includes =
                readGccIncludePaths(
                        includesText);

        if (includes.isEmpty()) {

            return "CDT: GCC no proporcionó rutas "
                    + "de inclusión válidas. "
                    + "Las entradas anteriores se conservaron.";
        }

        /*
         * Consultar las macros del compilador.
         */
        String macrosText =
                queryGcc(
                        compiler,
                        march,
                        abi,
                        "-std=gnu11",
                        "-ffreestanding",
                        "-dM",
                        "-E",
                        "-x",
                        "c",
                        "-");

        Map<String, String> macros =
                readGccObjectMacros(
                        macrosText);

        /*
         * Obtener el proyecto CDT.
         */
        ICProject cProject =
                CoreModel.getDefault()
                        .getCModel()
                        .getCProject(
                                project.getName());

        if (cProject == null
                || !cProject.exists()) {

            return "CDT: Eclipse todavía no reconoce "
                    + "el proyecto dentro del modelo C.";
        }

        /*
         * Leer las entradas originales.
         *
         * Se conservarán para restaurarlas
         * en caso de error.
         */
        IPathEntry[] originalEntries =
                cProject.getRawPathEntries();

        /*
         * Leer el registro de entradas agregadas
         * por SIWA durante sincronizaciones anteriores.
         *
         * CORRECCIÓN H05:
         *
         * Esta información proviene de un archivo,
         * no de una propiedad persistente grande.
         */
        Set<String> previousSiwaEntries =
                readTrackedEntries(project);

        /*
         * Construir la nueva configuración
         * preservando las entradas ajenas a SIWA.
         */
        List<IPathEntry> entries =
                new ArrayList<>();

        Set<String> paths =
                new LinkedHashSet<>();

        Set<String> names =
                new LinkedHashSet<>();

        for (IPathEntry entry : originalEntries) {

            String key =
                    entryKey(entry);

            /*
             * Reemplazar únicamente entradas
             * cuya procedencia SIWA esté registrada.
             */
            if (key != null
                    && previousSiwaEntries.contains(key)) {

                continue;
            }

            entries.add(entry);

            if (entry instanceof IIncludeEntry include
                    && include.getFullIncludePath() != null) {

                paths.add(
                        include.getFullIncludePath()
                                .toString());

            } else if (entry instanceof IMacroEntry macro) {

                names.add(
                        macro.getMacroName());
            }
        }

        int addedPaths = 0;
        int addedMacros = 0;

        /*
         * Registrar la procedencia de las entradas
         * que SIWA agregará en esta ejecución.
         */
        Set<String> generated =
                new LinkedHashSet<>();

        /*
         * Incorporar rutas nuevas sin duplicarlas.
         */
        for (Path includePath : includes) {

            String absolutePath =
                    includePath.toString();

            if (!paths.add(absolutePath)) {
                continue;
            }

            IIncludeEntry entry =
                    CoreModel.newIncludeEntry(
                            project.getFullPath(),
                            org.eclipse.core.runtime.Path.EMPTY,
                            new org.eclipse.core.runtime.Path(
                                    absolutePath),
                            true);

            entries.add(entry);

            generated.add(
                    entryKey(entry));

            addedPaths++;
        }

        /*
         * Incorporar macros objeto.
         *
         * No sobrescribir macros existentes
         * provenientes de otras configuraciones.
         */
        for (Map.Entry<String, String> macro
                : macros.entrySet()) {

            if (!names.add(macro.getKey())) {
                continue;
            }

            IMacroEntry entry =
                    CoreModel.newMacroEntry(
                            project.getFullPath(),
                            macro.getKey(),
                            macro.getValue());

            entries.add(entry);

            generated.add(
                    entryKey(entry));

            addedMacros++;
        }

        /*
         * Preparar el nuevo conjunto de entradas.
         */
        IPathEntry[] updated =
                entries.toArray(
                        IPathEntry[]::new);

        boolean changed =
                !Arrays.equals(
                        originalEntries,
                        updated);

        if (changed) {

            cProject.setRawPathEntries(
                    updated,
                    new NullProgressMonitor());
        }

        /*
         * CORRECCIÓN OE1-H05.
         *
         * Guardar las entradas en un recurso del proyecto.
         *
         * Si la escritura falla, intentar restaurar
         * las entradas CDT originales.
         *
         * Nunca se guarda la lista grande mediante
         * setPersistentProperty.
         */
        try {

            writeTrackedEntries(
                    project,
                    generated);

        } catch (CoreException exception) {

            if (changed) {

                try {

                    cProject.setRawPathEntries(
                            originalEntries,
                            new NullProgressMonitor());

                } catch (CoreException rollbackFailure) {

                    exception.addSuppressed(
                            rollbackFailure);
                }
            }

            throw exception;
        }

        return "CDT: rutas GCC RISC-V registradas: "
                + addedPaths
                + "; macros: "
                + addedMacros
                + ". Objetivo: "
                + target
                + ". Si continúa algún marcador antiguo, "
                + "reconstruye el índice CDT. "
                + "GCC sigue validando la compilación y el enlace.";
    }

    // =========================================================
    // LECTURA DEL REGISTRO DE ENTRADAS
    // =========================================================

    /**
     * Recupera las entradas creadas por SIWA.
     *
     * La fuente principal es:
     *
     * Project/.siwa/cdt-indexer-entries.txt
     *
     * Si el archivo todavía no existe, puede recuperar
     * una propiedad del mecanismo anterior.
     *
     * En una sincronización que falló anteriormente,
     * algunas entradas pueden estar presentes en CDT
     * pero no registradas en el archivo de seguimiento.
     *
     * Esas entradas se conservan y la deduplicación
     * impide agregarlas nuevamente.
     *
     * @param project proyecto Eclipse
     * @return claves de entradas anteriores
     */
    private static Set<String> readTrackedEntries(
            IProject project)
            throws CoreException {

        Set<String> result =
                new LinkedHashSet<>();

        IFile file =
                project.getFolder(SIWA_FOLDER)
                        .getFile(CDT_ENTRIES_FILE);

        /*
         * Migración del formato anterior.
         */
        if (!file.exists()) {

            String legacy =
                    project.getPersistentProperty(
                            CDT_ENTRIES_PROPERTY);

            if (legacy != null
                    && !legacy.isBlank()) {

                result.addAll(
                        Arrays.asList(
                                legacy.split("\\n")));
            }

            return result;
        }

        /*
         * Leer el archivo de seguimiento
         * respetando la codificación UTF-8.
         */
        try (InputStream input =
                file.getContents();

                BufferedReader reader =
                        new BufferedReader(
                                new InputStreamReader(
                                        input,
                                        StandardCharsets.UTF_8))) {

            String line;

            while ((line = reader.readLine()) != null) {

                if (!line.isEmpty()) {
                    result.add(line);
                }
            }

        } catch (IOException exception) {

            throw new CoreException(
                    Status.error(
                            "No se pudo leer el registro "
                            + "de entradas CDT de SIWA: "
                            + file.getFullPath(),
                            exception));
        }

        return result;
    }

    // =========================================================
    // ESCRITURA DEL REGISTRO DE ENTRADAS
    // =========================================================

    /**
     * Almacena las entradas creadas por SIWA
     * en un archivo del proyecto Eclipse.
     *
     * A diferencia de las propiedades persistentes,
     * este archivo puede almacenar listas extensas.
     *
     * El formato utiliza claves:
     *
     * I:<ruta de inclusión>
     * M:<nombre>=<valor>
     *
     * El archivo se actualiza desde Eclipse,
     * no mediante modificaciones externas.
     *
     * @param project proyecto Eclipse
     * @param generated entradas creadas por SIWA
     * @throws CoreException si falla la escritura
     */
    private static void writeTrackedEntries(
            IProject project,
            Set<String> generated)
            throws CoreException {

        /*
         * Obtener o crear la carpeta .siwa.
         */
        IFolder folder =
                project.getFolder(
                        SIWA_FOLDER);

        if (!folder.exists()) {

            folder.create(
                    true,
                    true,
                    new NullProgressMonitor());
        }

        /*
         * Archivo donde se conservará
         * la información de seguimiento.
         */
        IFile file =
                folder.getFile(
                        CDT_ENTRIES_FILE);

        /*
         * Generar el contenido textual.
         */
        String content =
                String.join(
                        "\n",
                        generated);

        if (!content.isEmpty()) {

            content += "\n";
        }

        ByteArrayInputStream input =
                new ByteArrayInputStream(
                        content.getBytes(
                                StandardCharsets.UTF_8));

        /*
         * Actualizar o crear el archivo.
         */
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
    // CONSULTAS AL COMPILADOR GCC
    // =========================================================

    /**
     * Ejecuta una consulta al GCC RISC-V configurado.
     *
     * Se combinan stdout y stderr porque GCC -v
     * informa las rutas de búsqueda mediante stderr.
     *
     * Se utiliza un archivo temporal para evitar
     * bloquear el proceso por exceso de salida.
     */
    private static String queryGcc(
            Path compiler,
            String... args)
            throws IOException,
            InterruptedException {

        List<String> command =
                new ArrayList<>();

        command.add(
                compiler.toString());

        command.addAll(
                Arrays.asList(args));

        Path outputFile =
                Files.createTempFile(
                        "siwa-cdt-gcc-",
                        ".txt");

        try {

            Process process =
                    new ProcessBuilder(command)
                            .redirectErrorStream(true)
                            .redirectOutput(
                                    outputFile.toFile())
                            .start();

            /*
             * No se envía un archivo fuente.
             * GCC consulta su configuración
             * con la entrada estándar vacía.
             */
            process.getOutputStream().close();

            boolean finished =
                    process.waitFor(
                            GCC_QUERY_TIMEOUT_SECONDS,
                            TimeUnit.SECONDS);

            if (!finished) {

                process.destroyForcibly();
                process.waitFor();

                throw new IOException(
                        "La consulta al compilador "
                        + "excedió el tiempo permitido.");
            }

            String output =
                    Files.readString(
                            outputFile,
                            StandardCharsets.UTF_8);

            if (process.exitValue() != 0) {

                throw new IOException(
                        "GCC devolvió "
                        + process.exitValue()
                        + ": "
                        + output.strip());
            }

            return output;

        } finally {

            Files.deleteIfExists(
                    outputFile);
        }
    }

    // =========================================================
    // DESCUBRIMIENTO DE RUTAS GCC
    // =========================================================

    /**
     * Recupera los directorios de cabeceras
     * informados por GCC mediante -E -v.
     *
     * No utiliza rutas absolutas predefinidas.
     *
     * Se excluyen explícitamente los directorios
     * generales del compilador anfitrión.
     */
    private static Set<Path> readGccIncludePaths(
            String text) {

        Set<Path> includes =
                new LinkedHashSet<>();

        boolean inList = false;

        for (String line : text.split("\\R")) {

            String item =
                    line.strip();

            if (item.contains(
                    "search starts here:")) {

                inList = true;
                continue;
            }

            if ("End of search list.".equals(item)) {

                inList = false;
                continue;
            }

            if (!inList
                    || !item.startsWith("/")) {

                continue;
            }

            item = item.replace(
                    " (framework directory)",
                    "");

            try {

                Path path =
                        Path.of(item)
                                .toAbsolutePath()
                                .normalize();

                if (!path.equals(
                        Path.of("/usr/include"))
                        && !path.equals(
                                Path.of("/usr/local/include"))
                        && Files.isDirectory(path)) {

                    includes.add(path);
                }

            } catch (RuntimeException ignored) {

                /*
                 * La línea no contiene
                 * una ruta válida.
                 */
            }
        }

        return includes;
    }

    // =========================================================
    // DESCUBRIMIENTO DE MACROS GCC
    // =========================================================

    /**
     * Recupera las macros objeto
     * informadas por GCC mediante -dM.
     *
     * Las macros funcionales no se incorporan
     * mediante este procedimiento.
     */
    private static Map<String, String> readGccObjectMacros(
            String text) {

        Map<String, String> result =
                new LinkedHashMap<>();

        for (String line : text.split("\\R")) {

            if (!line.startsWith(
                    "#define ")) {

                continue;
            }

            String definition =
                    line.substring(
                            "#define ".length());

            int separator =
                    definition.indexOf(' ');

            String name =
                    separator >= 0
                            ? definition.substring(
                                    0,
                                    separator)
                            : definition;

            if (!name.matches(
                    "[A-Za-z_][A-Za-z0-9_]*")) {

                continue;
            }

            String value =
                    separator >= 0
                            ? definition.substring(
                                    separator + 1)
                            : "";

            result.put(
                    name,
                    value);
        }

        return result;
    }

    // =========================================================
    // IDENTIFICACION DE ENTRADAS CDT
    // =========================================================

    /**
     * Devuelve una clave para identificar
     * las entradas de inclusión y macros.
     *
     * Esto permite reemplazar únicamente
     * entradas que SIWA registró anteriormente.
     */
    private static String entryKey(
            IPathEntry entry) {

        if (entry instanceof IIncludeEntry include
                && include.getFullIncludePath() != null) {

            return "I:"
                    + include.getFullIncludePath();
        }

        if (entry instanceof IMacroEntry macro) {

            return "M:"
                    + macro.getMacroName()
                    + "="
                    + macro.getMacroValue();
        }

        return null;
    }

    // =========================================================
    // ASOCIACION CON EL EDITOR CDT
    // =========================================================

    /**
     * Configura el editor CDT para los archivos
     * C y H existentes dentro del proyecto.
     *
     * Se conserva el comportamiento anterior.
     */
    private static void configureCEditors(
            IProject project)
            throws CoreException {

        project.accept(
                resource -> {

                    if (resource instanceof IFile file
                            && isCFile(file)) {

                        IDE.setDefaultEditor(
                                file,
                                C_EDITOR_ID);
                    }

                    return true;
                });
    }

    /**
     * Comprueba si corresponde utilizar
     * el editor C/C++ de CDT.
     */
    private static boolean isCFile(
            IFile file) {

        String extension =
                file.getFileExtension();

        if (extension == null) {

            return false;
        }

        return extension.equalsIgnoreCase(
                "c")
                || extension.equalsIgnoreCase(
                        "h");
    }

    // =========================================================
    // RESOLUCION DEL PROYECTO ECLIPSE
    // =========================================================

    /**
     * Obtiene el proyecto seleccionado.
     *
     * Admite seleccionar el proyecto directamente
     * o cualquiera de sus recursos.
     */
    private static IProject resolveProject(
            ISelection selection) {

        if (!(selection
                instanceof IStructuredSelection
                        structuredSelection)) {

            return null;
        }

        Object element =
                structuredSelection
                        .getFirstElement();

        if (element instanceof IProject project) {

            return project;
        }

        if (element instanceof IResource resource) {

            return resource.getProject();
        }

        if (element instanceof IAdaptable adaptable) {

            IResource resource =
                    adaptable.getAdapter(
                            IResource.class);

            if (resource != null) {

                return resource.getProject();
            }
        }

        return null;
    }
}