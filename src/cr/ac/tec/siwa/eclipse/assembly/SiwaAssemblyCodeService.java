/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.assembly;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;

/**
 * Servicio encargado de generar código Assembly para SIWA.
 *
 * <p>Permite:
 * <ul>
 *   <li>Generar bloques Assembly inline para archivos C.</li>
 *   <li>Crear archivos Assembly independientes.</li>
 *   <li>Generar funciones Assembly invocables desde C.</li>
 * </ul>
 *
 * <p>OE6-H02:
 * El punto de entrada _start pertenece al startup.S
 * generado por SIWA. Las funciones externas creadas
 * desde el asistente no deben redefinirlo.
 */
public final class SiwaAssemblyCodeService {

    /**
     * Patrón para detectar intentos de definir o exportar
     * el punto de entrada reservado _start.
     */
    private static final Pattern START_PATTERN =
            Pattern.compile(
                    "(?m)^\\s*(?:_start\\s*:|"
                    + "\\.globl\\s+_start\\b|"
                    + "\\.global\\s+_start\\b)");

    /**
     * Constructor privado.
     *
     * Esta clase ofrece únicamente métodos estáticos.
     */
    private SiwaAssemblyCodeService() {
        // No se permite crear instancias.
    }

    /**
     * Crea un archivo Assembly usando el comportamiento
     * histórico de SIWA.
     *
     * <p>Se conserva para mantener compatibilidad con
     * posibles consumidores anteriores del servicio.
     *
     * <p>IMPORTANTE: este método genera _start y NO debe
     * utilizarse para crear funciones externas enlazadas
     * con el runtime automático de SIWA.
     *
     * @param project proyecto Eclipse de destino
     * @param fileName nombre solicitado para el archivo
     * @param assemblyCode instrucciones Assembly
     * @return archivo Assembly creado
     * @throws CoreException si ocurre un problema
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
     * Crea un archivo Assembly que implementa una función
     * externa invocable desde código C.
     *
     * <p>El nombre de la función es independiente del
     * nombre del archivo .S.
     *
     * @param project proyecto Eclipse de destino
     * @param fileName nombre del archivo Assembly
     * @param assemblyCode cuerpo de la función
     * @param functionName símbolo global de la función
     * @return archivo Assembly creado
     * @throws CoreException si la creación falla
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
     * Crea físicamente un archivo dentro del proyecto.
     *
     * <p>Centraliza la validación del proyecto, el nombre
     * del archivo y la protección contra sobrescritura.
     *
     * @param project proyecto de destino
     * @param fileName nombre solicitado
     * @param content contenido final del archivo
     * @return archivo creado
     * @throws CoreException si no puede crearse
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
     * Genera el contenido histórico de un programa
     * Assembly independiente con punto de entrada.
     *
     * <p>Se mantiene por compatibilidad. El asistente
     * actualizado debe utilizar
     * buildExternalFunctionContent().
     *
     * @param assemblyCode instrucciones del programa
     * @return contenido Assembly generado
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
     * Genera una función Assembly externa compatible
     * con una llamada ordinaria desde C.
     *
     * <p>La función recibe sus argumentos y devuelve
     * sus resultados de acuerdo con el ABI del programa.
     * Este método no modifica registros automáticamente.
     *
     * <p>El usuario debe proporcionar el cuerpo Assembly,
     * incluida la instrucción ret cuando corresponda.
     *
     * @param functionName nombre global de la función
     * @param assemblyCode instrucciones de la función
     * @return código Assembly completo
     * @throws IllegalArgumentException si los datos
     *         introducidos no son válidos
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
     * Valida el identificador de una función Assembly
     * que será invocada desde código C.
     *
     * @param functionName nombre que se desea exportar
     * @return true si es un identificador permitido
     */
    public static boolean isValidExternalFunctionName(
            String functionName) {

        return functionName != null
                && !"_start".equals(functionName)
                && functionName.matches(
                        "[A-Za-z_][A-Za-z0-9_]*");
    }

    /**
     * Genera un bloque Assembly inline para código C.
     *
     * <p>Se conserva el formato utilizado anteriormente
     * por el asistente SIWA.
     *
     * @param assemblyCode instrucciones Assembly
     * @return bloque __asm__ volatile(...)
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
     * Normaliza el nombre de un archivo Assembly.
     *
     * <p>Conserva la convención .S del asistente,
     * sin modificar el comportamiento existente.
     *
     * @param fileName nombre recibido del asistente
     * @return nombre con extensión .S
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
     * Añade las instrucciones Assembly con indentación.
     *
     * @param builder destino del contenido generado
     * @param assemblyCode instrucciones proporcionadas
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
     * Normaliza el texto Assembly.
     *
     * <p>Conserva el comportamiento anterior que utiliza
     * nop cuando recibe un bloque vacío.
     *
     * @param assemblyCode texto original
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
     * Escapa caracteres especiales para insertar
     * una instrucción dentro de una cadena C.
     *
     * @param text instrucción original
     * @return instrucción escapada
     */
    private static String escapeCString(String text) {

        return text
                .replace("\\", "\\\\")
                .replace("\"", "\\\"");
    }
}