/* Created by: Jean Paul Dobrosky Espinoza */

/*
 * Proyecto: SIWA - complemento Eclipse.
 *
 * Correcciones:
 * OE1-H06: palabras reservadas reconocidas como funciones.
 * OE3: compatibilidad de proyectos C multifichero.
 *
 * Responsabilidad:
 * Detectar funciones y cabeceras locales no registradas
 * como compatibles con SIWA.
 *
 * Consideraciones:
 *
 * - Un prototipo no equivale a una implementación.
 * - Una función static pertenece a su archivo fuente.
 * - Una definición externa puede utilizarse desde otro .c.
 * - Registrar compatibilidad no crea código ejecutable.
 * - GCC y el linker siguen validando la compilación y enlace.
 *
 * Métodos principales:
 *
 * analyze:
 *   Detecta elementos de compatibilidad de una unidad fuente.
 *
 * collectProjectFunctionDefinitions:
 *   Identifica funciones externas implementadas en archivos .c.
 *
 * findFunctionDefinitions:
 *   Diferencia definiciones con cuerpo y prototipos.
 *
 * findDeclarationOffsets:
 *   Impide confundir una declaración con una llamada.
 *
 * analyzeLibraries:
 *   Detecta cabeceras locales no registradas.
 *
 * analyzeFunctions:
 *   Detecta llamadas que requieren comprobar compatibilidad.
 *
 * stripCommentsAndStrings:
 *   Elimina comentarios y literales del análisis textual.
 *
 * lineNumber:
 *   Conserva las ubicaciones originales del código.
 *
 * Variables importantes:
 *
 * projectDefinitions:
 *   Funciones externas implementadas en el proyecto.
 *
 * localFunctions:
 *   Funciones implementadas en el archivo actual.
 *
 * declarationOffsets:
 *   Posiciones de prototipos y definiciones.
 *
 * reportedFunctions:
 *   Evita advertencias repetidas de la misma función
 *   dentro de una unidad fuente.
 *
 * IGNORED_NAMES:
 *   Palabras reservadas y construcciones del lenguaje.
 */

package cr.ac.tec.siwa.eclipse.validation;

import java.io.IOException;
import java.io.InputStream;

import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;

import cr.ac.tec.siwa.eclipse.compatibility.SiwaCompatibilityService;

/**
 * Analiza código fuente C para identificar funciones
 * y bibliotecas no registradas como compatibles con SIWA.
 *
 * La clase no crea marcadores Eclipse.
 *
 * Tampoco sustituye al parser de CDT, al compilador GCC
 * ni al enlazador del proyecto.
 */
public final class UnsupportedElementAnalyzer {

    // =========================================================
    // PATRONES DE ANÁLISIS
    // =========================================================

    /**
     * Detecta inclusiones de cabeceras locales.
     *
     * Ejemplo:
     *
     * #include "controlador.h"
     *
     * Las cabeceras del sistema incluidas mediante
     * <...> no forman parte de esta detección.
     */
    private static final Pattern LOCAL_INCLUDE_PATTERN =
            Pattern.compile(
                    "^\\s*#\\s*include\\s*\"(?<library>[^\"]+)\"",
                    Pattern.MULTILINE);

    /**
     * Identifica candidatos a llamadas de funciones.
     *
     * Este patrón por sí solo no demuestra
     * que exista una llamada real.
     *
     * Por eso se complementa con la detección
     * de declaraciones, macros y palabras reservadas.
     */
    private static final Pattern FUNCTION_CALL_PATTERN =
            Pattern.compile(
                    "\\b(?<name>[A-Za-z_][A-Za-z0-9_]*)"
                            + "\\s*\\(");

    /**
     * Detecta prototipos y definiciones de funciones.
     *
     * Ejemplos:
     *
     * int funcion(int valor);
     *
     * int funcion(int valor) {
     *
     * static int funcion(void) {
     *
     * unsigned long funcion(void) {
     *
     * Grupos relevantes:
     *
     * qualifiers:
     *   Modificadores que incluyen static o extern.
     *
     * name:
     *   Nombre de la función.
     *
     * ending:
     *   ';' representa un prototipo.
     *   '{' representa una definición con cuerpo.
     */
    private static final Pattern FUNCTION_DECLARATION_PATTERN =
            Pattern.compile(
                    "(?m)^[ \\t]*"
                    + "(?<qualifiers>"
                    + "(?:(?:static|extern|inline|const|volatile)\\s+)*"
                    + ")"
                    + "(?:"
                    + "(?:void|char|short|int|long|float|double|"
                    + "signed|unsigned|_Bool|"
                    + "[A-Za-z_][A-Za-z0-9_]*_t)\\s+"
                    + ")+"
                    + "\\**[ \\t]*"
                    + "(?<name>[A-Za-z_][A-Za-z0-9_]*)"
                    + "\\s*\\([^;{}]*\\)"
                    + "\\s*(?<ending>;|\\{)");

    /**
     * Detecta macros funcionales del archivo.
     *
     * Ejemplo:
     *
     * #define SUMAR(a, b) ((a) + (b))
     */
    private static final Pattern FUNCTION_MACRO_PATTERN =
            Pattern.compile(
                    "(?m)^\\s*#\\s*define\\s+"
                    + "(?<name>[A-Za-z_][A-Za-z0-9_]*)"
                    + "\\s*\\(");

    // =========================================================
    // PALABRAS RESERVADAS
    // =========================================================

    /**
     * Construcciones C y GNU C que no representan
     * llamadas a funciones externas.
     *
     * Se conserva la corrección de OE1-H06.
     */
    private static final Set<String> IGNORED_NAMES =
            Set.of(

                    /*
                     * Palabras reservadas C clásicas.
                     */
                    "auto",
                    "break",
                    "case",
                    "char",
                    "const",
                    "continue",
                    "default",
                    "do",
                    "double",
                    "else",
                    "enum",
                    "extern",
                    "float",
                    "for",
                    "goto",
                    "if",
                    "inline",
                    "int",
                    "long",
                    "register",
                    "restrict",
                    "return",
                    "short",
                    "signed",
                    "sizeof",
                    "static",
                    "struct",
                    "switch",
                    "typedef",
                    "union",
                    "unsigned",
                    "void",
                    "volatile",
                    "while",

                    /*
                     * Construcciones C11.
                     */
                    "_Alignas",
                    "_Alignof",
                    "_Atomic",
                    "_Bool",
                    "_Complex",
                    "_Generic",
                    "_Imaginary",
                    "_Noreturn",
                    "_Static_assert",
                    "_Thread_local",

                    /*
                     * Construcciones C moderno.
                     */
                    "_BitInt",
                    "alignas",
                    "alignof",
                    "bool",
                    "constexpr",
                    "false",
                    "nullptr",
                    "static_assert",
                    "thread_local",
                    "true",
                    "typeof",
                    "typeof_unqual",

                    /*
                     * Extensiones GNU C.
                     */
                    "asm",
                    "__asm",
                    "__asm__",
                    "__volatile",
                    "__volatile__",
                    "__attribute",
                    "__attribute__",
                    "__inline",
                    "__inline__",
                    "__typeof",
                    "__typeof__",
                    "__alignof",
                    "__alignof__",
                    "__extension__",
                    "__builtin_offsetof",
                    "__builtin_va_arg",
                    "__builtin_choose_expr",
                    "__builtin_types_compatible_p",
                    "_Pragma");

    /**
     * Constructor privado.
     */
    private UnsupportedElementAnalyzer() {
        // Clase utilitaria.
    }

    // =========================================================
    // API PÚBLICA
    // =========================================================

    /**
     * Analiza código fuente sin contexto Eclipse.
     *
     * Se conserva la firma original.
     *
     * @param sourceCode código fuente C
     * @return elementos no registrados
     */
    public static List<SiwaUnsupportedElement> analyze(
            String sourceCode) {

        return analyze(
                sourceCode,
                null);
    }

    /**
     * Analiza código fuente con contexto de proyecto.
     *
     * Se conserva la firma original.
     *
     * OE3:
     * Cuando existe un proyecto accesible, se consultan
     * las definiciones externas de sus archivos C.
     *
     * @param sourceCode código fuente C
     * @param project proyecto Eclipse
     * @return elementos no registrados
     */
    public static List<SiwaUnsupportedElement> analyze(
            String sourceCode,
            IProject project) {

        Set<String> definitions =
                Collections.emptySet();

        if (project != null
                && project.isAccessible()) {

            try {

                definitions =
                        collectProjectFunctionDefinitions(
                                project,
                                null,
                                null);

            } catch (CoreException exception) {

                /*
                 * No convertir un error de lectura
                 * del proyecto en un resultado vacío.
                 */
                throw new IllegalStateException(
                        "No se pudieron analizar las "
                        + "funciones del proyecto SIWA.",
                        exception);
            }
        }

        return analyze(
                sourceCode,
                project,
                definitions);
    }

    /**
     * Analiza una unidad fuente utilizando un índice compartido.
     *
     * Esta sobrecarga permite que el builder
     * y la vista utilicen las mismas definiciones
     * durante un análisis completo.
     *
     * @param sourceCode contenido C
     * @param project proyecto Eclipse
     * @param projectDefinitions funciones externas implementadas
     * @return elementos no registrados con sus líneas originales
     */
    public static List<SiwaUnsupportedElement> analyze(
            String sourceCode,
            IProject project,
            Set<String> projectDefinitions) {

        List<SiwaUnsupportedElement> result =
                new ArrayList<>();

        if (sourceCode == null
                || sourceCode.isBlank()) {

            return result;
        }

        /*
         * Primero detectar cabeceras locales.
         *
         * Se conserva el código original
         * porque sus nombres están entre comillas.
         */
        analyzeLibraries(
                sourceCode,
                project,
                result);

        /*
         * Eliminar comentarios y literales
         * antes de identificar funciones.
         */
        String cleanSource =
                stripCommentsAndStrings(
                        sourceCode);

        /*
         * Utilizar un conjunto vacío cuando
         * no se proporciona índice de proyecto.
         */
        Set<String> definitions =
                projectDefinitions == null
                        ? Collections.emptySet()
                        : projectDefinitions;

        analyzeFunctions(
                cleanSource,
                project,
                definitions,
                result);

        return result;
    }

    // =========================================================
    // ÍNDICE MULTIFICHERO
    // =========================================================

    /**
     * Identifica las definiciones externas disponibles
     * en todos los archivos .c del proyecto.
     *
     * Se consideran únicamente las funciones
     * que tienen un cuerpo de implementación.
     *
     * No se consideran definiciones externas:
     *
     * - Los prototipos terminados en ';'.
     * - Las declaraciones extern sin cuerpo.
     * - Las funciones static de otros archivos.
     *
     * activeFile y activeSource permiten utilizar
     * el contenido sin guardar del editor activo.
     *
     * @param project proyecto Eclipse
     * @param activeFile archivo abierto en el editor
     * @param activeSource texto actual del editor
     * @return funciones con implementación externa
     * @throws CoreException si falla la lectura
     */
    public static Set<String> collectProjectFunctionDefinitions(
            IProject project,
            IFile activeFile,
            String activeSource)
            throws CoreException {

        Set<String> definitions =
                new LinkedHashSet<>();

        if (project == null
                || !project.isAccessible()) {

            return definitions;
        }

        /*
         * Recorrer todos los recursos del proyecto.
         *
         * Únicamente los archivos .c contribuyen
         * definiciones externas a este índice.
         */
        project.accept(
                resource -> {

                    if (resource instanceof IFile file
                            && isCSource(file)) {

                        String source;

                        /*
                         * Si es el archivo activo,
                         * utilizar el texto del editor.
                         */
                        if (activeFile != null
                                && activeFile.equals(file)
                                && activeSource != null) {

                            source =
                                    activeSource;

                        } else {

                            source =
                                    readSource(file);
                        }

                        /*
                         * No reconocer funciones que
                         * aparezcan dentro de comentarios
                         * o cadenas de caracteres.
                         */
                        String cleanSource =
                                stripCommentsAndStrings(
                                        source);

                        definitions.addAll(
                                findFunctionDefinitions(
                                        cleanSource,
                                        false));
                    }

                    return true;
                });

        return definitions;
    }

    /**
     * Obtiene las funciones que tienen una definición
     * con cuerpo dentro de una unidad fuente.
     *
     * @param sourceCode código limpio
     * @param includeStatic true para incluir funciones
     *        static del propio archivo
     * @return nombres de funciones definidas
     */
    private static Set<String> findFunctionDefinitions(
            String sourceCode,
            boolean includeStatic) {

        Set<String> definitions =
                new HashSet<>();

        Matcher matcher =
                FUNCTION_DECLARATION_PATTERN.matcher(
                        sourceCode);

        while (matcher.find()) {

            /*
             * Una declaración terminada en ';'
             * no demuestra que la función exista.
             */
            if (!"{".equals(
                    matcher.group("ending"))) {

                continue;
            }

            String qualifiers =
                    matcher.group("qualifiers");

            /*
             * Las funciones static son locales
             * a su unidad de traducción.
             *
             * No deben considerarse disponibles
             * para otros archivos .c.
             */
            if (!includeStatic
                    && qualifiers != null
                    && Pattern.compile("\\bstatic\\b")
                            .matcher(qualifiers)
                            .find()) {

                continue;
            }

            definitions.add(
                    matcher.group("name"));
        }

        return definitions;
    }

    /**
     * Localiza las posiciones de prototipos
     * y definiciones en el archivo.
     *
     * Es importante no interpretar:
     *
     * extern int procesar(int valor);
     *
     * como una llamada real a procesar().
     *
     * Sin embargo, una llamada posterior
     * sí debe comprobarse.
     *
     * @param sourceCode código C limpio
     * @return posiciones de nombres en declaraciones
     */
    private static Set<Integer> findDeclarationOffsets(
            String sourceCode) {

        Set<Integer> positions =
                new HashSet<>();

        Matcher matcher =
                FUNCTION_DECLARATION_PATTERN.matcher(
                        sourceCode);

        while (matcher.find()) {

            positions.add(
                    matcher.start("name"));
        }

        return positions;
    }

    /**
     * Lee un archivo del workspace usando UTF-8.
     *
     * No modifica el recurso.
     *
     * @param file archivo Eclipse
     * @return contenido del archivo
     * @throws CoreException error de lectura
     */
    private static String readSource(
            IFile file)
            throws CoreException {

        try (InputStream input =
                file.getContents()) {

            return new String(
                    input.readAllBytes(),
                    StandardCharsets.UTF_8);

        } catch (IOException exception) {

            throw new CoreException(
                    Status.error(
                            "No se pudo leer el fuente SIWA: "
                            + file.getFullPath(),
                            exception));
        }
    }

    /**
     * Comprueba si el archivo pertenece a
     * las unidades fuente C del proyecto.
     */
    private static boolean isCSource(
            IFile file) {

        return file.getFileExtension() != null
                && file.getFileExtension()
                        .equalsIgnoreCase("c");
    }

    // =========================================================
    // ANÁLISIS DE BIBLIOTECAS
    // =========================================================

    /**
     * Detecta cabeceras locales no registradas.
     *
     * El resultado representa una ocurrencia
     * dentro del archivo actual.
     *
     * La consolidación entre archivos corresponde
     * a SiwaUnsupportedElementsView.
     *
     * @param sourceCode código fuente
     * @param project proyecto Eclipse
     * @param result resultados acumulados
     */
    private static void analyzeLibraries(
            String sourceCode,
            IProject project,
            List<SiwaUnsupportedElement> result) {

        Matcher matcher =
                LOCAL_INCLUDE_PATTERN.matcher(
                        sourceCode);

        while (matcher.find()) {

            String library =
                    matcher.group("library");

            /*
             * Consultar compatibilidad base
             * y registros específicos del proyecto.
             */
            if (SiwaCompatibilityService
                    .isLibraryCompatible(
                            project,
                            library)) {

                continue;
            }

            /*
             * Conservar la línea de la inclusión.
             *
             * No se eliminan advertencias por el
             * simple hecho de que la cabecera
             * aparezca en otro archivo.
             */
            result.add(
                    new SiwaUnsupportedElement(
                            SiwaUnsupportedElementType.LIBRARY,
                            library,
                            lineNumber(
                                    sourceCode,
                                    matcher.start())));
        }
    }

    // =========================================================
    // ANÁLISIS DE FUNCIONES
    // =========================================================

    /**
     * Detecta las llamadas que requieren comprobar
     * la compatibilidad SIWA.
     *
     * Se excluyen:
     *
     * - Palabras reservadas.
     * - Prototipos y firmas de definiciones.
     * - Funciones implementadas en el archivo.
     * - Funciones externas implementadas en otros .c.
     * - Macros funcionales locales.
     * - Funciones registradas como compatibles.
     *
     * Una función declarada por prototipo pero
     * sin implementación sigue siendo detectable
     * cuando es invocada.
     *
     * @param cleanSource código sin comentarios ni literales
     * @param project proyecto Eclipse
     * @param projectDefinitions implementaciones externas del proyecto
     * @param result elementos detectados
     */
    private static void analyzeFunctions(
            String cleanSource,
            IProject project,
            Set<String> projectDefinitions,
            List<SiwaUnsupportedElement> result) {

        /*
         * Funciones implementadas en este mismo archivo.
         *
         * Se permiten funciones static porque son
         * válidas dentro de su propia unidad fuente.
         */
        Set<String> localFunctions =
                findFunctionDefinitions(
                        cleanSource,
                        true);

        /*
         * Posiciones de declaraciones y definiciones.
         *
         * Las firmas no son llamadas.
         */
        Set<Integer> declarationOffsets =
                findDeclarationOffsets(
                        cleanSource);

        /*
         * Macros funcionales.
         */
        Set<String> macros =
                findFunctionMacros(
                        cleanSource);

        /*
         * Evitar repetir la misma advertencia
         * por función dentro del archivo.
         */
        Set<String> reportedFunctions =
                new HashSet<>();

        Matcher matcher =
                FUNCTION_CALL_PATTERN.matcher(
                        cleanSource);

        while (matcher.find()) {

            String functionName =
                    matcher.group("name");

            /*
             * Conservar OE1-H06.
             *
             * No interpretar return, if, while
             * ni las demás palabras reservadas
             * como funciones externas.
             *
             * Tampoco interpretar el nombre de
             * un prototipo como una invocación.
             */
            if (IGNORED_NAMES.contains(
                    functionName)
                    || declarationOffsets.contains(
                            matcher.start("name"))) {

                continue;
            }

            /*
             * La función está implementada
             * dentro del archivo actual.
             */
            if (localFunctions.contains(
                    functionName)) {

                continue;
            }

            /*
             * La función posee una definición
             * externa en otro archivo .c.
             *
             * El linker continuará comprobando
             * que esa definición sea realmente
             * válida y enlazable.
             */
            if (projectDefinitions.contains(
                    functionName)) {

                continue;
            }

            /*
             * La llamada corresponde a una macro.
             */
            if (macros.contains(
                    functionName)) {

                continue;
            }

            /*
             * Comprobar el registro de compatibilidad.
             *
             * El registro no proporciona una
             * implementación de la función.
             */
            if (SiwaCompatibilityService
                    .isFunctionCompatible(
                            project,
                            functionName)) {

                continue;
            }

            /*
             * Evitar advertencias repetidas
             * por el mismo nombre en esta unidad.
             */
            if (!reportedFunctions.add(
                    functionName)) {

                continue;
            }

            /*
             * Registrar la función no reconocida
             * con su línea original.
             */
            result.add(
                    new SiwaUnsupportedElement(
                            SiwaUnsupportedElementType.FUNCTION,
                            functionName,
                            lineNumber(
                                    cleanSource,
                                    matcher.start())));
        }
    }

    // =========================================================
    // FUNCIONES Y MACROS LOCALES
    // =========================================================

    /**
     * Identifica macros funcionales locales.
     *
     * @param sourceCode código fuente limpio
     * @return nombres de macros
     */
    private static Set<String> findFunctionMacros(
            String sourceCode) {

        Set<String> macros =
                new HashSet<>();

        Matcher matcher =
                FUNCTION_MACRO_PATTERN.matcher(
                        sourceCode);

        while (matcher.find()) {

            macros.add(
                    matcher.group("name"));
        }

        return macros;
    }

    // =========================================================
    // LIMPIEZA DEL CÓDIGO FUENTE
    // =========================================================

    /**
     * Sustituye comentarios, cadenas y caracteres
     * por espacios sin alterar las posiciones
     * ni los saltos de línea.
     *
     * Es fundamental para conservar las líneas
     * de los diagnósticos SIWA.
     *
     * Variables:
     *
     * lineComment:
     *   Indica un comentario de una línea.
     *
     * blockComment:
     *   Indica un comentario de bloque.
     *
     * string:
     *   Indica un literal de cadena.
     *
     * character:
     *   Indica un literal de carácter.
     *
     * escaped:
     *   Indica una secuencia de escape.
     *
     * @param sourceCode contenido original
     * @return texto limpio con las mismas posiciones
     */
    private static String stripCommentsAndStrings(
            String sourceCode) {

        StringBuilder result =
                new StringBuilder(
                        sourceCode.length());

        boolean lineComment = false;
        boolean blockComment = false;
        boolean string = false;
        boolean character = false;
        boolean escaped = false;

        for (int index = 0;
                index < sourceCode.length();
                index++) {

            char current =
                    sourceCode.charAt(index);

            char next =
                    index + 1 < sourceCode.length()
                            ? sourceCode.charAt(index + 1)
                            : '\0';

            /*
             * Procesar un comentario de línea.
             */
            if (lineComment) {

                if (current == '\n') {

                    lineComment = false;
                    result.append('\n');

                } else {

                    result.append(' ');
                }

                continue;
            }

            /*
             * Procesar un comentario de bloque.
             */
            if (blockComment) {

                if (current == '*'
                        && next == '/') {

                    result.append(' ');
                    result.append(' ');

                    index++;
                    blockComment = false;

                    continue;
                }

                if (current == '\n') {

                    result.append('\n');

                } else {

                    result.append(' ');
                }

                continue;
            }

            /*
             * Procesar un literal de cadena.
             */
            if (string) {

                if (current == '\n') {

                    result.append('\n');

                } else {

                    result.append(' ');
                }

                if (escaped) {

                    escaped = false;
                    continue;
                }

                if (current == '\\') {

                    escaped = true;
                    continue;
                }

                if (current == '"') {

                    string = false;
                }

                continue;
            }

            /*
             * Procesar un literal de carácter.
             */
            if (character) {

                if (current == '\n') {

                    result.append('\n');

                } else {

                    result.append(' ');
                }

                if (escaped) {

                    escaped = false;
                    continue;
                }

                if (current == '\\') {

                    escaped = true;
                    continue;
                }

                if (current == '\'') {

                    character = false;
                }

                continue;
            }

            /*
             * Inicio de comentario de línea.
             */
            if (current == '/'
                    && next == '/') {

                result.append(' ');
                result.append(' ');

                index++;
                lineComment = true;

                continue;
            }

            /*
             * Inicio de comentario de bloque.
             */
            if (current == '/'
                    && next == '*') {

                result.append(' ');
                result.append(' ');

                index++;
                blockComment = true;

                continue;
            }

            /*
             * Inicio de literal de cadena.
             */
            if (current == '"') {

                result.append(' ');
                string = true;

                continue;
            }

            /*
             * Inicio de literal de carácter.
             */
            if (current == '\'') {

                result.append(' ');
                character = true;

                continue;
            }

            result.append(
                    current);
        }

        return result.toString();
    }

    // =========================================================
    // LÍNEAS DEL CÓDIGO FUENTE
    // =========================================================

    /**
     * Calcula la línea correspondiente
     * a una posición del texto.
     *
     * La primera línea es la número uno.
     *
     * @param sourceCode código fuente
     * @param offset desplazamiento del carácter
     * @return número de línea
     */
    private static int lineNumber(
            String sourceCode,
            int offset) {

        int line = 1;

        for (int index = 0;
                index < offset;
                index++) {

            if (sourceCode.charAt(index) == '\n') {

                line++;
            }
        }

        return line;
    }
}