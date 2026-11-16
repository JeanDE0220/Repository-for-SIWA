/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.assembly;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;

/**
 * Servicio responsable de generar y crear código Assembly asociado
 * a proyectos SIWA.
 *
 * <p>Centraliza las operaciones utilizadas por el asistente de Eclipse
 * para transformar instrucciones Assembly introducidas por el usuario
 * en representaciones compatibles con el flujo de construcción SIWA.
 *
 * <p>Responsabilidades principales:
 * <ul>
 *   <li>Generar bloques de Assembly inline para insertarlos en código C.</li>
 *   <li>Crear archivos Assembly con extensión {@code .S} dentro del proyecto.</li>
 *   <li>Generar funciones Assembly externas que puedan enlazarse desde C.</li>
 *   <li>Conservar compatibilidad con el generador histórico que define
 *       un punto de entrada {@code _start}.</li>
 *   <li>Impedir que una función Assembly externa redefina el punto de
 *       entrada reservado del runtime SIWA.</li>
 * </ul>
 *
 * <p>El punto de entrada {@code _start} pertenece al archivo
 * {@code startup.S} generado automáticamente por SIWA. Por esta razón,
 * las funciones Assembly externas creadas mediante el asistente deben
 * exportar únicamente el símbolo solicitado por el usuario.
 */
public final class SiwaAssemblyCodeService {

    /**
     * Patrón utilizado para detectar intentos de definir o exportar
     * el símbolo reservado {@code _start}.
     *
     * <p>La búsqueda contempla tanto una etiqueta {@code _start:}
     * como las directivas {@code .globl _start} y
     * {@code .global _start}.
     */
    private static final Pattern START_PATTERN =
            Pattern.compile(
                    "(?m)^\\s*(?:_start\\s*:|"
                    + "\\.globl\\s+_start\\b|"
                    + "\\.global\\s+_start\\b)");

    /**
     * Impide la creación de instancias del servicio.
     *
     * <p>La clase expone únicamente operaciones estáticas y no mantiene
     * estado asociado a una instancia.
     */
    private SiwaAssemblyCodeService() {
        // No se permite crear instancias.
    }

    /**
     * Crea un archivo Assembly utilizando el comportamiento histórico
     * del servicio SIWA.
     *
     * <p>Este método se conserva únicamente por compatibilidad con
     * consumidores anteriores. El contenido generado declara
     * explícitamente el símbolo {@code _start}, por lo que no debe
     * utilizarse para crear funciones Assembly externas enlazadas con
     * el {@code startup.S} generado automáticamente por SIWA.
     *
     * @param project proyecto Eclipse donde se creará el archivo
     * @param fileName nombre solicitado para el archivo Assembly
     * @param assemblyCode instrucciones que formarán el cuerpo del programa
     * @return recurso Eclipse correspondiente al archivo creado
     * @throws CoreException si el proyecto no es accesible, el archivo ya
     *         existe o Eclipse no puede crear el recurso
     */
    @Deprecated
    public static IFile createAssemblyFile(
            IProject project,
            String fileName,
            String assemblyCode)
            throws CoreException {

        return createFileWithContent(
                project,
                fileName,
                buildAssemblyFileContent(assemblyCode));
    }

    /**
     * Crea un archivo Assembly que implementa una función externa
     * invocable desde código C.
     *
     * <p>El nombre del símbolo exportado es independiente del nombre
     * físico del archivo {@code .S}. Antes de crear el recurso se genera
     * y valida el contenido completo de la función.
     *
     * @param project proyecto Eclipse donde se creará el archivo
     * @param fileName nombre solicitado para el archivo Assembly
     * @param assemblyCode cuerpo Assembly de la función
     * @param functionName símbolo global que podrá resolver el linker
     * @return recurso Eclipse correspondiente al archivo creado
     * @throws CoreException si el contenido no es válido o el archivo
     *         no puede crearse dentro del proyecto
     */
    public static IFile createAssemblyFile(
            IProject project,
            String fileName,
            String assemblyCode,
            String functionName)
            throws CoreException {

        String content;

        try {
            content = buildExternalFunctionContent(
                    functionName,
                    assemblyCode);

        } catch (IllegalArgumentException exception) {

            throw new CoreException(
                    Status.error(exception.getMessage()));
        }

        return createFileWithContent(
                project,
                fileName,
                content);
    }

    /**
     * Crea físicamente un archivo Assembly dentro del proyecto Eclipse.
     *
     * <p>El método centraliza la validación de accesibilidad del proyecto,
     * la normalización del nombre del archivo, la protección contra
     * sobrescritura y la escritura del contenido utilizando UTF-8.
     *
     * @param project proyecto Eclipse de destino
     * @param fileName nombre solicitado para el archivo
     * @param content contenido completo que se escribirá en el recurso
     * @return recurso Eclipse correspondiente al archivo creado
     * @throws CoreException si el proyecto no es accesible, el recurso
     *         ya existe o Eclipse no puede escribir el archivo
     */
    private static IFile createFileWithContent(
            IProject project,
            String fileName,
            String content)
            throws CoreException {

        if (project == null || !project.isAccessible()) {

            throw new CoreException(
                    Status.error(
                            "The selected project is not accessible."));
        }

        /*
         * Nombre normalizado, conservando la extensión
         * .S utilizada para Assembly preprocesado.
         */
        String normalizedFileName =
                normalizeAssemblyFileName(fileName);

        /*
         * Referencia al recurso Eclipse que se creará.
         */
        IFile file =
                project.getFile(normalizedFileName);

        /*
         * No sobrescribir archivos creados anteriormente.
         */
        if (file.exists()) {

            throw new CoreException(
                    Status.error(
                            "The file '"
                                    + normalizedFileName
                                    + "' already exists."));
        }

        /*
         * Flujo de bytes UTF-8 que Eclipse utilizará
         * para crear el archivo.
         */
        ByteArrayInputStream input =
                new ByteArrayInputStream(
                        content.getBytes(StandardCharsets.UTF_8));

        file.create(input, true, null);

        return file;
    }

    /**
     * Genera el contenido histórico de un programa Assembly
     * independiente con punto de entrada propio.
     *
     * <p>El resultado declara la sección {@code .text}, exporta
     * {@code _start} y utiliza ese símbolo como etiqueta inicial.
     * Se mantiene por compatibilidad con el comportamiento anterior;
     * el asistente actualizado debe utilizar
     * {@link #buildExternalFunctionContent(String, String)} para crear
     * funciones que convivan con el runtime automático de SIWA.
     *
     * @param assemblyCode instrucciones que formarán el cuerpo del programa
     * @return contenido Assembly completo generado por el servicio
     */
    @Deprecated
    public static String buildAssemblyFileContent(
            String assemblyCode) {

        StringBuilder builder = new StringBuilder();

        builder.append(".text\n");
        builder.append(".globl _start\n");
        builder.append("\n");
        builder.append("_start:\n");

        appendIndentedAssembly(builder, assemblyCode);

        return builder.toString();
    }

    /**
     * Genera una función Assembly externa compatible con una llamada
     * ordinaria desde código C.
     *
     * <p>El servicio genera la sección de texto, el alineamiento, la
     * directiva de exportación y la etiqueta correspondiente al símbolo
     * solicitado. El cuerpo Assembly se conserva bajo responsabilidad
     * del usuario.
     *
     * <p>La función recibe argumentos y devuelve resultados de acuerdo
     * con el ABI utilizado por el programa. Este método no preserva
     * registros ni agrega automáticamente una instrucción {@code ret}.
     *
     * <p>También impide definir o exportar {@code _start}, ya que ese
     * símbolo pertenece al {@code startup.S} administrado por SIWA.
     *
     * @param functionName nombre del símbolo global de la función
     * @param assemblyCode instrucciones que compondrán el cuerpo
     * @return código Assembly completo de la función externa
     * @throws IllegalArgumentException si el símbolo no es válido, el
     *         cuerpo está vacío o intenta redefinir {@code _start}
     */
    public static String buildExternalFunctionContent(
            String functionName,
            String assemblyCode) {

        /*
         * Nombre del símbolo que podrá resolver el linker.
         */
        String name =
                functionName == null
                        ? ""
                        : functionName.trim();

        if (!isValidExternalFunctionName(name)) {

            throw new IllegalArgumentException(
                    "Enter a valid C-compatible function symbol "
                            + "(letters, digits, underscores; "
                            + "not _start).");
        }

        if (assemblyCode == null || assemblyCode.isBlank()) {

            throw new IllegalArgumentException(
                    "Enter the Assembly instructions for the function.");
        }

        /*
         * El punto de entrada _start es responsabilidad
         * exclusiva del startup.S administrado por SIWA.
         */
        if (START_PATTERN.matcher(assemblyCode).find()) {

            throw new IllegalArgumentException(
                    "Do not define _start in an external function. "
                            + "SIWA generates startup.S automatically.");
        }

        /*
         * Contenedor del archivo Assembly que se generará.
         */
        StringBuilder builder = new StringBuilder();

        builder.append(".text\n");
        builder.append(".align 2\n");

        /*
         * Exportación de la función para que pueda
         * enlazarse desde otro archivo objeto.
         */
        builder.append(".globl ");
        builder.append(name);
        builder.append("\n\n");

        /*
         * Etiqueta que define el inicio de la función.
         */
        builder.append(name);
        builder.append(":\n");

        appendIndentedAssembly(builder, assemblyCode);

        return builder.toString();
    }

    /**
     * Valida el nombre de una función Assembly que será exportada
     * para poder invocarse desde código C.
     *
     * <p>El identificador debe comenzar con una letra o guion bajo,
     * puede contener letras, dígitos y guiones bajos, y no puede
     * utilizar el símbolo reservado {@code _start}.
     *
     * @param functionName nombre que se desea exportar
     * @return {@code true} si el identificador cumple las reglas del servicio;
     *         {@code false} en caso contrario
     */
    public static boolean isValidExternalFunctionName(
            String functionName) {

        return functionName != null
                && !"_start".equals(functionName)
                && functionName.matches(
                        "[A-Za-z_][A-Za-z0-9_]*");
    }

    /**
     * Genera un bloque de Assembly inline listo para insertarse
     * dentro de un archivo C.
     *
     * <p>Cada instrucción se convierte en una cadena C y se escapan
     * los caracteres especiales necesarios. El resultado conserva
     * el formato {@code __asm__ volatile(...)} utilizado por el
     * asistente SIWA.
     *
     * @param assemblyCode instrucciones Assembly proporcionadas por el usuario
     * @return bloque {@code __asm__ volatile(...)} listo para insertarse
     */
    public static String buildInlineAssemblyBlock(
            String assemblyCode) {

        /*
         * Instrucciones separadas por líneas.
         */
        String[] lines =
                normalizeAssemblyCode(assemblyCode)
                        .split("\\R");

        /*
         * Contenido C que será insertado en el editor.
         */
        StringBuilder builder = new StringBuilder();

        builder.append("__asm__ volatile(\n");

        for (int index = 0;
                index < lines.length;
                index++) {

            /*
             * Instrucción escapada para una cadena C.
             */
            String escapedLine =
                    escapeCString(lines[index].trim());

            builder.append("    \"");
            builder.append(escapedLine);

            if (index < lines.length - 1) {

                builder.append("\\n\\t");
            }

            builder.append("\"\n");
        }

        builder.append(");");

        return builder.toString();
    }

    /**
     * Normaliza el nombre de un archivo Assembly según la convención
     * utilizada por SIWA.
     *
     * <p>Si no se proporciona un nombre se utiliza
     * {@code siwa_assembly.S}. Cuando el usuario proporciona una
     * extensión {@code .s} o {@code .S}, se normaliza a {@code .S};
     * en caso contrario, la extensión se agrega automáticamente.
     *
     * @param fileName nombre recibido desde el asistente
     * @return nombre normalizado con extensión {@code .S}
     */
    private static String normalizeAssemblyFileName(
            String fileName) {

        if (fileName == null || fileName.isBlank()) {

            return "siwa_assembly.S";
        }

        /*
         * Nombre original sin espacios exteriores.
         */
        String trimmed = fileName.trim();

        if (trimmed.toLowerCase().endsWith(".s")) {

            return trimmed.substring(
                    0,
                    trimmed.length() - 2) + ".S";
        }

        return trimmed + ".S";
    }

    /**
     * Añade al generador las instrucciones Assembly normalizadas
     * utilizando la indentación empleada por los archivos SIWA.
     *
     * <p>Las líneas vacías se omiten y cada instrucción no vacía se
     * escribe en una línea independiente.
     *
     * @param builder destino donde se acumula el contenido generado
     * @param assemblyCode instrucciones proporcionadas por el usuario
     */
    private static void appendIndentedAssembly(
            StringBuilder builder,
            String assemblyCode) {

        /*
         * Líneas que componen el cuerpo Assembly.
         */
        String[] lines =
                normalizeAssemblyCode(assemblyCode)
                        .split("\\R");

        for (String line : lines) {

            if (line.isBlank()) {
                continue;
            }

            builder.append("    ");
            builder.append(line.trim());
            builder.append("\n");
        }
    }

    /**
     * Normaliza el texto Assembly recibido por el servicio.
     *
     * <p>Cuando el contenido es nulo o está vacío se conserva el
     * comportamiento histórico de utilizar {@code nop}. En cualquier
     * otro caso únicamente se eliminan los espacios exteriores.
     *
     * @param assemblyCode texto Assembly original
     * @return instrucciones normalizadas
     */
    private static String normalizeAssemblyCode(
            String assemblyCode) {

        if (assemblyCode == null || assemblyCode.isBlank()) {

            return "nop";
        }

        return assemblyCode.trim();
    }

    /**
     * Escapa los caracteres especiales necesarios para insertar
     * una instrucción Assembly dentro de una cadena literal de C.
     *
     * <p>Se escapan barras invertidas y comillas dobles para evitar
     * alterar la sintaxis del bloque {@code __asm__}.
     *
     * @param text instrucción Assembly original
     * @return texto escapado para utilizarlo dentro de una cadena C
     */
    private static String escapeCString(String text) {

        return text
                .replace("\\", "\\\\")
                .replace("\"", "\\\"");
    }
}