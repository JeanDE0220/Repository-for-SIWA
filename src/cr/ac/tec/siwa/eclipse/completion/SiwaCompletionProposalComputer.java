/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.completion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.cdt.core.model.ICProject;
import org.eclipse.cdt.core.model.ITranslationUnit;

import org.eclipse.cdt.ui.text.ICPartitions;
import org.eclipse.cdt.ui.text.contentassist.ContentAssistInvocationContext;
import org.eclipse.cdt.ui.text.contentassist.ICEditorContentAssistInvocationContext;
import org.eclipse.cdt.ui.text.contentassist.ICompletionProposalComputer;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.TextUtilities;

import org.eclipse.jface.text.contentassist.CompletionProposal;
import org.eclipse.jface.text.contentassist.ICompletionProposal;
import org.eclipse.jface.text.contentassist.IContextInformation;

import cr.ac.tec.siwa.eclipse.compatibility.SiwaCompatibilityStore;
import cr.ac.tec.siwa.eclipse.compatibility.SiwaRegisteredElement;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;

import cr.ac.tec.siwa.eclipse.model.SiwaCSR;
import cr.ac.tec.siwa.eclipse.model.SiwaFunction;
import cr.ac.tec.siwa.eclipse.model.SiwaInstruction;
import cr.ac.tec.siwa.eclipse.model.SiwaLibrary;

import cr.ac.tec.siwa.eclipse.validation.SiwaUnsupportedElementType;

/**
 * Proporciona propuestas de autocompletado SIWA sensibles al contexto
 * dentro del editor CDT de Eclipse.
 *
 * <p>Las sugerencias ofrecidas dependen del lugar donde se invoque
 * Content Assist:
 * <ul>
 *   <li>En código C se proponen funciones compatibles con SIWA.</li>
 *   <li>En directivas {@code #include "..."} se proponen bibliotecas.</li>
 *   <li>En Assembly inline o archivos Assembly se proponen
 *       instrucciones y registros CSR.</li>
 * </ul>
 *
 * <p>La clase combina la configuración base de {@link SiwaArchitecture}
 * con los elementos de compatibilidad registrados específicamente por
 * el proyecto mediante {@link SiwaCompatibilityStore}.
 *
 * <p>Las propuestas solo se generan para proyectos que poseen la
 * naturaleza SIWA y se filtran dinámicamente según el prefijo escrito
 * por el usuario.
 */
public final class SiwaCompletionProposalComputer
        implements ICompletionProposalComputer {

    /**
     * Identificador de la naturaleza Eclipse utilizada para reconocer
     * proyectos configurados con soporte SIWA.
     */
    private static final String SIWA_NATURE_ID =
            "cr.ac.tec.siwa.eclipse.siwaNature";

    /**
     * Cantidad máxima de caracteres que se inspeccionan hacia atrás
     * desde el cursor al detectar un bloque de Assembly inline.
     */
    private static final int ASM_LOOKBACK =
            4000;

    /**
     * Patrón utilizado para detectar el inicio de bloques Assembly
     * inline compatibles con la sintaxis de GCC.
     *
     * <p>Se reconocen, entre otras, las formas {@code asm(...)},
     * {@code asm volatile(...)}, {@code __asm(...)} y
     * {@code __asm__ volatile(...)}.
     */
    private static final Pattern ASM_PATTERN =
            Pattern.compile(
                    "\\b(?:__asm__|__asm|asm)\\b"
                    + "\\s*"
                    + "(?:(?:volatile|__volatile__)\\s*)?"
                    + "\\(");

    /**
     * Último mensaje de error generado durante el cálculo de propuestas.
     */
    private String errorMessage;

    /**
     * Contextos reconocidos por el sistema de autocompletado SIWA.
     */
    private enum SiwaCompletionContext {

        /**
         * Código fuente C ordinario.
         */
        C_CODE,

        /**
         * Directiva local {@code #include "..."}.
         */
        LOCAL_INCLUDE,

        /**
         * Cadena perteneciente a un bloque Assembly inline.
         */
        INLINE_ASSEMBLY,

        /**
         * Archivo Assembly independiente.
         */
        ASSEMBLY_FILE,

        /**
         * Contexto donde no deben ofrecerse propuestas SIWA.
         */
        NONE
    }

    /**
     * Constructor público sin argumentos requerido por CDT para crear
     * el proveedor de propuestas de autocompletado.
     */
    public SiwaCompletionProposalComputer() {
        // Requerido por Eclipse.
    }

    // =========================================================
    // SESIÓN DE CONTENT ASSIST
    // =========================================================

    /**
     * Inicia una nueva sesión de Content Assist y limpia cualquier
     * mensaje de error conservado por una invocación anterior.
     */
    @Override
    public void sessionStarted() {

        errorMessage = null;
    }

    // =========================================================
    // AUTOCOMPLETADO
    // =========================================================

    /**
     * Calcula las propuestas de autocompletado SIWA correspondientes
     * al contexto actual del editor.
     *
     * <p>La operación determina el proyecto, valida que utilice SIWA,
     * identifica el contexto del cursor, calcula el prefijo escrito y
     * agrega únicamente las categorías de propuestas aplicables.
     *
     * @param context contexto de invocación proporcionado por CDT
     * @param monitor monitor de progreso de Eclipse
     * @return propuestas de autocompletado disponibles para el contexto
     */
    @Override
    public List<ICompletionProposal>
            computeCompletionProposals(
                    ContentAssistInvocationContext context,
                    IProgressMonitor monitor) {

        List<ICompletionProposal> proposals =
                new ArrayList<>();

        /*
         * El autocompletado SIWA requiere el contexto
         * específico del editor CDT.
         */
        if (!(context
                instanceof ICEditorContentAssistInvocationContext
                        cContext)) {

            return proposals;
        }

        /*
         * Resolver el proyecto Eclipse actual.
         */
        IProject project =
                resolveProject(
                        cContext);

        /*
         * No ofrecer propuestas SIWA en proyectos CDT
         * que no tengan habilitada la naturaleza SIWA.
         */
        if (!isSiwaProject(
                project)) {

            return proposals;
        }

        /*
         * Determinar el contexto donde se invocó Content Assist.
         */
        SiwaCompletionContext siwaContext;

        try {

            siwaContext =
                    determineContext(
                            context,
                            cContext);

        } catch (BadLocationException exception) {

            errorMessage =
                    "Unable to determine SIWA "
                    + "completion context: "
                    + exception.getMessage();

            return proposals;
        }

        /*
         * No ofrecer sugerencias SIWA en comentarios,
         * cadenas ordinarias u otros contextos excluidos.
         */
        if (siwaContext
                == SiwaCompletionContext.NONE) {

            return proposals;
        }

        String prefix;

        try {

            if (siwaContext
                    == SiwaCompletionContext.LOCAL_INCLUDE) {

                prefix =
                        computeIncludePrefix(
                                context);

            } else {

                CharSequence prefixSequence =
                        context.computeIdentifierPrefix();

                prefix =
                        prefixSequence == null
                                ? ""
                                : prefixSequence.toString();
            }

        } catch (BadLocationException exception) {

            errorMessage =
                    "Unable to determine SIWA "
                    + "completion prefix: "
                    + exception.getMessage();

            return proposals;
        }

        int invocationOffset =
                context.getInvocationOffset();

        Set<String> addedNames =
                new HashSet<>();

        SiwaArchitecture architecture =
                SiwaArchitecture.getInstance();

        /*
         * Agregar propuestas según el contexto detectado.
         */
        switch (siwaContext) {

            case C_CODE:

                addBaseFunctions(
                        architecture,
                        proposals,
                        addedNames,
                        prefix,
                        invocationOffset);

                addProjectFunctions(
                        project,
                        proposals,
                        addedNames,
                        prefix,
                        invocationOffset);

                break;

            case LOCAL_INCLUDE:

                addBaseLibraries(
                        architecture,
                        proposals,
                        addedNames,
                        prefix,
                        invocationOffset);

                addProjectLibraries(
                        project,
                        proposals,
                        addedNames,
                        prefix,
                        invocationOffset);

                break;

            case INLINE_ASSEMBLY:
            case ASSEMBLY_FILE:

                addInstructions(
                        architecture,
                        proposals,
                        addedNames,
                        prefix,
                        invocationOffset);

                addCSRs(
                        architecture,
                        proposals,
                        addedNames,
                        prefix,
                        invocationOffset);

                break;

            case NONE:
            default:

                break;
        }

        return proposals;
    }

    // =========================================================
    // DETECCIÓN DEL CONTEXTO
    // =========================================================

    /**
     * Determina qué tipo de elemento SIWA es válido en la posición
     * actual del cursor.
     *
     * @param context contexto general de Content Assist
     * @param cContext contexto específico del editor CDT
     * @return contexto de autocompletado SIWA detectado
     * @throws BadLocationException si no puede inspeccionarse
     *         la posición solicitada del documento
     */
    private static SiwaCompletionContext determineContext(
            ContentAssistInvocationContext context,
            ICEditorContentAssistInvocationContext cContext)
            throws BadLocationException {

        /*
         * Los archivos .S y .s se consideran
         * fuentes Assembly independientes.
         */
        IFile file =
                resolveFile(
                        cContext);

        if (isAssemblyFile(
                file)) {

            return SiwaCompletionContext.ASSEMBLY_FILE;
        }

        IDocument document =
                context.getDocument();

        if (document == null
                || document.getLength() == 0) {

            return SiwaCompletionContext.C_CODE;
        }

        int invocationOffset =
                context.getInvocationOffset();

        /*
         * Consultar la partición correspondiente al carácter
         * inmediatamente anterior al cursor.
         */
        int partitionOffset =
                Math.max(
                        0,
                        Math.min(
                                invocationOffset - 1,
                                document.getLength() - 1));

        String contentType =
                TextUtilities.getContentType(
                        document,
                        ICPartitions.C_PARTITIONING,
                        partitionOffset,
                        true);

        /*
         * Contexto del preprocesador.
         *
         * La compatibilidad SIWA solamente interviene
         * en inclusiones locales con #include "...".
         */
        if (ICPartitions.C_PREPROCESSOR.equals(
                contentType)) {

            if (isLocalIncludeContext(
                    document,
                    invocationOffset)) {

                return SiwaCompletionContext.LOCAL_INCLUDE;
            }

            return SiwaCompletionContext.NONE;
        }

        /*
         * Cadena de C.
         *
         * Solo las cadenas pertenecientes a un bloque
         * Assembly inline reciben propuestas de
         * instrucciones y CSR de SIWA.
         */
        if (ICPartitions.C_STRING.equals(
                contentType)) {

            if (isInlineAssemblyContext(
                    document,
                    invocationOffset)) {

                return SiwaCompletionContext.INLINE_ASSEMBLY;
            }

            return SiwaCompletionContext.NONE;
        }

        /*
         * Partición ordinaria de código fuente C.
         */
        if (IDocument.DEFAULT_CONTENT_TYPE.equals(
                contentType)) {

            return SiwaCompletionContext.C_CODE;
        }

        /*
         * Los comentarios, literales de carácter y demás
         * particiones no reciben propuestas SIWA.
         */
        return SiwaCompletionContext.NONE;
    }

    /**
     * Comprueba si el cursor se encuentra dentro de una inclusión
     * local iniciada con comillas dobles.
     *
     * <p>Por ejemplo: {@code #include "cust|}.
     *
     * @param document documento que se está editando
     * @param offset posición actual del cursor
     * @return {@code true} si corresponde a una inclusión local
     * @throws BadLocationException si no puede leerse la línea actual
     */
    private static boolean isLocalIncludeContext(
            IDocument document,
            int offset)
            throws BadLocationException {

        String line =
                getLineBeforeCursor(
                        document,
                        offset);

        return line.matches(
                "\\s*#\\s*include\\s*\"[^\"]*");
    }

    /**
     * Determina si una cadena de C pertenece a una expresión
     * Assembly inline todavía abierta.
     *
     * @param document documento que se está editando
     * @param offset posición actual del cursor
     * @return {@code true} si la cadena pertenece a Assembly inline
     * @throws BadLocationException si no puede inspeccionarse el documento
     */
    private static boolean isInlineAssemblyContext(
            IDocument document,
            int offset)
            throws BadLocationException {

        int start =
                Math.max(
                        0,
                        offset - ASM_LOOKBACK);

        String beforeCursor =
                document.get(
                        start,
                        offset - start);

        Matcher matcher =
                ASM_PATTERN.matcher(
                        beforeCursor);

        int lastAssemblyStart =
                -1;

        int assemblyOpeningParenthesis =
                -1;

        while (matcher.find()) {

            lastAssemblyStart =
                    matcher.start();

            assemblyOpeningParenthesis =
                    matcher.end() - 1;
        }

        if (lastAssemblyStart < 0
                || assemblyOpeningParenthesis < 0) {

            return false;
        }

        /*
         * Si la expresión Assembly más reciente ya fue cerrada,
         * la cadena actual no pertenece a ese bloque.
         */
        String afterOpeningParenthesis =
                beforeCursor.substring(
                        assemblyOpeningParenthesis + 1);

        int lastClosedStatement =
                afterOpeningParenthesis
                        .lastIndexOf(");");

        return lastClosedStatement < 0;
    }

    // =========================================================
    // FUNCIONES
    // =========================================================

    /**
     * Agrega las funciones definidas por la configuración base de SIWA.
     *
     * @param architecture arquitectura SIWA cargada
     * @param proposals lista donde se agregarán las propuestas
     * @param addedNames nombres ya incorporados para evitar duplicados
     * @param prefix prefijo escrito por el usuario
     * @param invocationOffset posición de invocación de Content Assist
     */
    private static void addBaseFunctions(
            SiwaArchitecture architecture,
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String prefix,
            int invocationOffset) {

        for (SiwaFunction function
                : architecture.getFunctions()) {

            String description =
                    function.getDescription();

            if (description == null
                    || description.isBlank()) {

                description =
                        "Function from the base "
                        + "SIWA configuration";
            }

            addProposal(
                    proposals,
                    addedNames,
                    function.getName(),
                    "Function",
                    description,
                    prefix,
                    invocationOffset);
        }
    }

    /**
     * Agrega funciones registradas como compatibles específicamente
     * por el proyecto actual.
     *
     * @param project proyecto Eclipse consultado
     * @param proposals lista donde se agregarán las propuestas
     * @param addedNames nombres ya incorporados para evitar duplicados
     * @param prefix prefijo escrito por el usuario
     * @param invocationOffset posición de invocación de Content Assist
     */
    private void addProjectFunctions(
            IProject project,
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String prefix,
            int invocationOffset) {

        try {

            List<SiwaRegisteredElement> elements =
                    SiwaCompatibilityStore
                            .getRegisteredElements(
                                    project);

            for (SiwaRegisteredElement element
                    : elements) {

                if (element.type()
                        != SiwaUnsupportedElementType.FUNCTION) {

                    continue;
                }

                String description =
                        element.description();

                if (description == null
                        || description.isBlank()) {

                    description =
                            "Function registered as "
                            + "SIWA-compatible by "
                            + "this project";
                }

                addProposal(
                        proposals,
                        addedNames,
                        element.name(),
                        "Project Function",
                        description,
                        prefix,
                        invocationOffset);
            }

        } catch (CoreException exception) {

            errorMessage =
                    "Unable to read project SIWA "
                    + "functions: "
                    + exception.getMessage();
        }
    }

    // =========================================================
    // BIBLIOTECAS
    // =========================================================

    /**
     * Agrega las bibliotecas definidas por la configuración base de SIWA.
     *
     * @param architecture arquitectura SIWA cargada
     * @param proposals lista donde se agregarán las propuestas
     * @param addedNames nombres ya incorporados para evitar duplicados
     * @param prefix prefijo escrito por el usuario
     * @param invocationOffset posición de invocación de Content Assist
     */
    private static void addBaseLibraries(
            SiwaArchitecture architecture,
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String prefix,
            int invocationOffset) {

        for (SiwaLibrary library
                : architecture.getLibraries()) {

            addProposal(
                    proposals,
                    addedNames,
                    library.getName(),
                    "Library",
                    "Library from the base "
                            + "SIWA configuration",
                    prefix,
                    invocationOffset);
        }
    }

    /**
     * Agrega bibliotecas registradas como compatibles específicamente
     * por el proyecto actual.
     *
     * @param project proyecto Eclipse consultado
     * @param proposals lista donde se agregarán las propuestas
     * @param addedNames nombres ya incorporados para evitar duplicados
     * @param prefix prefijo escrito por el usuario
     * @param invocationOffset posición de invocación de Content Assist
     */
    private void addProjectLibraries(
            IProject project,
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String prefix,
            int invocationOffset) {

        try {

            List<SiwaRegisteredElement> elements =
                    SiwaCompatibilityStore
                            .getRegisteredElements(
                                    project);

            for (SiwaRegisteredElement element
                    : elements) {

                if (element.type()
                        != SiwaUnsupportedElementType.LIBRARY) {

                    continue;
                }

                addProposal(
                        proposals,
                        addedNames,
                        element.name(),
                        "Project Library",
                        "Library registered as "
                                + "SIWA-compatible by "
                                + "this project",
                        prefix,
                        invocationOffset);
            }

        } catch (CoreException exception) {

            errorMessage =
                    "Unable to read project SIWA "
                    + "libraries: "
                    + exception.getMessage();
        }
    }

    // =========================================================
    // INSTRUCCIONES ASSEMBLY
    // =========================================================

    /**
     * Agrega las instrucciones soportadas por la arquitectura SIWA
     * cuando el contexto actual corresponde a Assembly.
     *
     * @param architecture arquitectura SIWA cargada
     * @param proposals lista donde se agregarán las propuestas
     * @param addedNames nombres ya incorporados para evitar duplicados
     * @param prefix prefijo escrito por el usuario
     * @param invocationOffset posición de invocación de Content Assist
     */
    private static void addInstructions(
            SiwaArchitecture architecture,
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String prefix,
            int invocationOffset) {

        for (SiwaInstruction instruction
                : architecture.getInstructions()) {

            addProposal(
                    proposals,
                    addedNames,
                    instruction.getName(),
                    "Instruction",
                    "Instruction supported by SIWA",
                    prefix,
                    invocationOffset);
        }
    }

    // =========================================================
    // CSR
    // =========================================================

    /**
     * Agrega los registros de control y estado disponibles en la
     * arquitectura SIWA.
     *
     * @param architecture arquitectura SIWA cargada
     * @param proposals lista donde se agregarán las propuestas
     * @param addedNames nombres ya incorporados para evitar duplicados
     * @param prefix prefijo escrito por el usuario
     * @param invocationOffset posición de invocación de Content Assist
     */
    private static void addCSRs(
            SiwaArchitecture architecture,
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String prefix,
            int invocationOffset) {

        for (SiwaCSR csr
                : architecture.getCSRs()) {

            String information =
                    String.format(
                            "SIWA CSR - address 0x%02X",
                            csr.getAddress());

            addProposal(
                    proposals,
                    addedNames,
                    csr.getName(),
                    "CSR",
                    information,
                    prefix,
                    invocationOffset);
        }
    }

    // =========================================================
    // CREACIÓN DE PROPUESTAS
    // =========================================================

    /**
     * Agrega una propuesta cuando su nombre coincide con el prefijo
     * escrito por el usuario y todavía no fue incorporada.
     *
     * @param proposals lista de propuestas
     * @param addedNames conjunto utilizado para evitar duplicados
     * @param name texto que se insertará
     * @param type tipo descriptivo mostrado por Eclipse
     * @param information información adicional de la propuesta
     * @param prefix prefijo actual
     * @param invocationOffset posición de invocación
     */
    private static void addProposal(
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String name,
            String type,
            String information,
            String prefix,
            int invocationOffset) {

        if (name == null
                || name.isBlank()) {

            return;
        }

        String safePrefix =
                prefix == null
                        ? ""
                        : prefix;

        String normalizedName =
                name.toLowerCase(
                        Locale.ROOT);

        String normalizedPrefix =
                safePrefix.toLowerCase(
                        Locale.ROOT);

        /*
         * Filtrado dinámico por prefijo.
         *
         * Ejemplo:
         *
         * e  -> ECALL, EBREAK
         * eb -> EBREAK
         */
        if (!normalizedName.startsWith(
                normalizedPrefix)) {

            return;
        }

        if (!addedNames.add(
                normalizedName)) {

            return;
        }

        int replacementOffset =
                invocationOffset
                        - safePrefix.length();

        int replacementLength =
                safePrefix.length();

        String displayString =
                name
                        + " - SIWA "
                        + type;

        CompletionProposal proposal =
                new CompletionProposal(
                        name,
                        replacementOffset,
                        replacementLength,
                        name.length(),
                        null,
                        displayString,
                        null,
                        information);

        proposals.add(
                proposal);
    }

    // =========================================================
    // PREFIJO DE INCLUDE
    // =========================================================

    /**
     * Calcula el prefijo escrito después de la comilla inicial
     * de una inclusión local.
     *
     * <p>Por ejemplo, para {@code #include "custom_dr|},
     * el prefijo obtenido es {@code custom_dr}.
     *
     * @param context contexto actual de Content Assist
     * @return prefijo de la biblioteca dentro del include
     * @throws BadLocationException si no puede obtenerse la línea actual
     */
    private static String computeIncludePrefix(
            ContentAssistInvocationContext context)
            throws BadLocationException {

        IDocument document =
                context.getDocument();

        if (document == null) {
            return "";
        }

        String line =
                getLineBeforeCursor(
                        document,
                        context.getInvocationOffset());

        int quote =
                line.lastIndexOf('"');

        if (quote < 0
                || quote + 1 > line.length()) {

            return "";
        }

        return line.substring(
                quote + 1);
    }

    // =========================================================
    // UTILIDADES DEL DOCUMENTO
    // =========================================================

    /**
     * Obtiene el contenido de la línea actual desde su inicio
     * hasta la posición del cursor.
     *
     * @param document documento que se está editando
     * @param offset posición actual del cursor
     * @return texto comprendido entre el inicio de la línea y el cursor
     * @throws BadLocationException si la posición no es válida
     */
    private static String getLineBeforeCursor(
            IDocument document,
            int offset)
            throws BadLocationException {

        if (document.getLength() == 0) {
            return "";
        }

        int safeOffset =
                Math.max(
                        0,
                        Math.min(
                                offset,
                                document.getLength()));

        int lineOffsetProbe =
                safeOffset == document.getLength()
                        ? Math.max(
                                0,
                                safeOffset - 1)
                        : safeOffset;

        int lineNumber =
                document.getLineOfOffset(
                        lineOffsetProbe);

        IRegion lineInformation =
                document.getLineInformation(
                        lineNumber);

        int lineStart =
                lineInformation.getOffset();

        int length =
                Math.max(
                        0,
                        safeOffset - lineStart);

        return document.get(
                lineStart,
                length);
    }

    // =========================================================
    // RESOLUCIÓN DE PROYECTO Y ARCHIVO
    // =========================================================

    /**
     * Obtiene el proyecto Eclipse asociado con el contexto CDT actual.
     *
     * @param context contexto específico del editor CDT
     * @return proyecto Eclipse o {@code null} si no existe uno asociado
     */
    private static IProject resolveProject(
            ICEditorContentAssistInvocationContext context) {

        ICProject cProject =
                context.getProject();

        if (cProject == null) {
            return null;
        }

        return cProject.getProject();
    }

    /**
     * Resuelve la unidad de traducción actual de CDT al recurso
     * {@link IFile} correspondiente dentro del workspace.
     *
     * @param context contexto específico del editor CDT
     * @return archivo actual o {@code null} si no puede resolverse
     */
    private static IFile resolveFile(
            ICEditorContentAssistInvocationContext context) {

        ITranslationUnit translationUnit =
                context.getTranslationUnit();

        if (translationUnit == null) {
            return null;
        }

        return translationUnit.getFile();
    }

    /**
     * Determina si el recurso actual corresponde a un archivo Assembly
     * con extensión {@code .s} o {@code .S}.
     *
     * @param file archivo que se desea comprobar
     * @return {@code true} si el archivo es una fuente Assembly
     */
    private static boolean isAssemblyFile(
            IFile file) {

        if (file == null) {
            return false;
        }

        String extension =
                file.getFileExtension();

        return extension != null
                && extension.equalsIgnoreCase(
                        "s");
    }

    // =========================================================
    // COMPROBACIÓN DEL PROYECTO SIWA
    // =========================================================

    /**
     * Comprueba si un proyecto accesible posee la naturaleza SIWA.
     *
     * <p>Si Eclipse produce un error al consultar la naturaleza, el
     * mensaje queda disponible mediante {@link #getErrorMessage()}.
     *
     * @param project proyecto que se desea comprobar
     * @return {@code true} si el proyecto utiliza la naturaleza SIWA
     */
    private boolean isSiwaProject(
            IProject project) {

        if (project == null
                || !project.isAccessible()) {

            return false;
        }

        try {

            return project.hasNature(
                    SIWA_NATURE_ID);

        } catch (CoreException exception) {

            errorMessage =
                    "Unable to determine whether "
                    + "the current project uses SIWA: "
                    + exception.getMessage();

            return false;
        }
    }

    // =========================================================
    // INFORMACIÓN DE CONTEXTO
    // =========================================================

    /**
     * Devuelve información de contexto adicional para Content Assist.
     *
     * <p>El proveedor SIWA no define información de contexto separada
     * de sus propuestas, por lo que se devuelve una lista vacía.
     *
     * @param context contexto de invocación
     * @param monitor monitor de progreso
     * @return lista vacía de información de contexto
     */
    @Override
    public List<IContextInformation>
            computeContextInformation(
                    ContentAssistInvocationContext context,
                    IProgressMonitor monitor) {

        return Collections.emptyList();
    }

    /**
     * Obtiene el último mensaje de error producido al calcular
     * las propuestas de autocompletado.
     *
     * @return mensaje de error o {@code null} si no existe uno pendiente
     */
    @Override
    public String getErrorMessage() {

        return errorMessage;
    }

    /**
     * Finaliza la sesión de Content Assist y descarta cualquier
     * mensaje de error conservado.
     */
    @Override
    public void sessionEnded() {

        errorMessage = null;
    }
}