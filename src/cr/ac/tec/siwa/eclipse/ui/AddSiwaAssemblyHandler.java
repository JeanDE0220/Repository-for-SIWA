/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IAdaptable;

import org.eclipse.jface.dialogs.MessageDialog;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.ITextSelection;

import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;

import org.eclipse.jface.window.Window;

import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.texteditor.ITextEditor;

import cr.ac.tec.siwa.eclipse.assembly.SiwaAssemblyCodeService;
import cr.ac.tec.siwa.eclipse.core.SiwaProjectService;

/**
 * Controlador del asistente para agregar código Assembly a SIWA.
 *
 * <p>Permite:
 * <ul>
 *   <li>Insertar Assembly inline en un archivo C.</li>
 *   <li>Crear una función Assembly externa en un archivo .S.</li>
 * </ul>
 *
 * <p>El nombre de la función externa se obtiene del asistente y se transmite
 * al servicio de generación sin modificar el punto de entrada del runtime.
 */
public final class AddSiwaAssemblyHandler
        extends AbstractHandler {

    /**
     * Ejecuta el comando Add SIWA Assembly Code.
     *
     * <p>Comprueba el proyecto, abre el asistente
     * y ejecuta la operación seleccionada.
     *
     * @param event evento del comando Eclipse
     * @return null después de procesar el comando
     * @throws ExecutionException si ocurre un error
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        /*
         * Selección actual del entorno Eclipse.
         */
        ISelection selection =
                HandlerUtil.getCurrentSelection(event);

        /*
         * Proyecto donde se insertará el código.
         */
        IProject project =
                resolveProject(selection, event);

        if (project == null) {

            MessageDialog.openWarning(
                    HandlerUtil.getActiveShell(event),
                    "SIWA Assembly",
                    "Select a project or a source file first.");

            return null;
        }

        /*
         * El asistente solamente está disponible
         * para proyectos habilitados como SIWA.
         */
        try {

            if (!SiwaProjectService
                    .isSiwaProject(project)) {

                MessageDialog.openWarning(
                        HandlerUtil.getActiveShell(event),
                        "SIWA Assembly",
                        "SIWA support is not enabled for project '"
                                + project.getName()
                                + "'.\n\n"
                                + "Enable SIWA Support first.");

                return null;
            }

        } catch (CoreException exception) {

            throw new ExecutionException(
                    "Unable to check SIWA project configuration.",
                    exception);
        }

        /*
         * Ventana que presenta las opciones Assembly.
         */
        AddSiwaAssemblyDialog dialog =
                new AddSiwaAssemblyDialog(
                        HandlerUtil.getActiveShell(event));

        if (dialog.open() != Window.OK) {
            return null;
        }

        /*
         * Cada modo conserva su propio procedimiento.
         */
        if (dialog.isInlineMode()) {

            insertInlineAssembly(
                    event,
                    project,
                    dialog.getAssemblyCode());

        } else {

            createAssemblyFile(
                    event,
                    project,
                    dialog.getFileName(),
                    dialog.getAssemblyCode(),
                    dialog.getFunctionName());
        }

        return null;
    }

    /**
     * Inserta un bloque Assembly inline en el editor C.
     *
     * <p>Conserva la verificación del editor activo,
     * la pertenencia al proyecto y la indentación.
     *
     * @param event evento Eclipse
     * @param project proyecto SIWA seleccionado
     * @param assemblyCode instrucciones Assembly
     * @throws ExecutionException si falla la inserción
     */
    private static void insertInlineAssembly(
            ExecutionEvent event,
            IProject project,
            String assemblyCode)
            throws ExecutionException {

        /*
         * Editor actualmente activo.
         */
        IEditorPart editor =
                HandlerUtil.getActiveEditor(event);

        if (!(editor instanceof ITextEditor textEditor)) {

            MessageDialog.openWarning(
                    HandlerUtil.getActiveShell(event),
                    "SIWA Assembly",
                    "Open the target C file before "
                            + "inserting inline Assembly.");

            return;
        }

        /*
         * Archivo asociado al editor.
         */
        IFile file =
                resolveEditorFile(editor);

        if (file == null) {

            MessageDialog.openWarning(
                    HandlerUtil.getActiveShell(event),
                    "SIWA Assembly",
                    "The active editor is not associated "
                            + "with an Eclipse source file.");

            return;
        }

        /*
         * Evitar insertar código en otro proyecto.
         */
        if (!file.getProject().equals(project)) {

            MessageDialog.openWarning(
                    HandlerUtil.getActiveShell(event),
                    "SIWA Assembly",
                    "The active C file belongs to a "
                            + "different project.");

            return;
        }

        /*
         * El modo inline permanece limitado
         * a archivos fuente C.
         */
        String extension =
                file.getFileExtension();

        if (extension == null
                || !extension.equalsIgnoreCase("c")) {

            MessageDialog.openWarning(
                    HandlerUtil.getActiveShell(event),
                    "SIWA Assembly",
                    "Inline SIWA Assembly can currently "
                            + "be inserted only into .c files.");

            return;
        }

        /*
         * Documento editable proporcionado por Eclipse.
         */
        IDocument document =
                textEditor.getDocumentProvider()
                        .getDocument(
                                textEditor.getEditorInput());

        if (document == null) {

            throw new ExecutionException(
                    "Unable to access the active C document.");
        }

        /*
         * Posición o selección actual del editor.
         */
        ISelection editorSelection =
                textEditor.getSelectionProvider()
                        .getSelection();

        if (!(editorSelection
                instanceof ITextSelection textSelection)) {

            throw new ExecutionException(
                    "Unable to determine the current "
                            + "text selection.");
        }

        /*
         * Desplazamiento inicial de la selección.
         */
        int offset =
                textSelection.getOffset();

        /*
         * Cantidad de caracteres seleccionados.
         */
        int length =
                textSelection.getLength();

        /*
         * Bloque C generado por el servicio.
         */
        String generatedCode =
                SiwaAssemblyCodeService
                        .buildInlineAssemblyBlock(
                                assemblyCode);

        try {

            /*
             * Indentación existente antes del cursor.
             */
            String indentation =
                    detectIndentation(document, offset);

            /*
             * Código ajustado al formato del editor.
             */
            String formattedCode =
                    applyIndentation(
                            generatedCode,
                            indentation);

            /*
             * Insertar o reemplazar el texto seleccionado.
             */
            document.replace(
                    offset,
                    length,
                    formattedCode);

            MessageDialog.openInformation(
                    HandlerUtil.getActiveShell(event),
                    "SIWA Assembly",
                    "Inline SIWA Assembly was inserted "
                            + "successfully.\n\n"
                            + "Save the C file to run "
                            + "SIWA validation.");

        } catch (BadLocationException exception) {

            throw new ExecutionException(
                    "Unable to insert inline Assembly.",
                    exception);
        }
    }

    /**
     * Crea un archivo Assembly externo mediante el servicio de generación SIWA.
     *
     * <p>El servicio recibe explícitamente el nombre de la función exportada,
     * por lo que este flujo no genera ni sustituye el símbolo {@code _start}.
     *
     * @param event evento Eclipse
     * @param project proyecto de destino
     * @param fileName nombre del archivo .S
     * @param assemblyCode cuerpo de la función
     * @param functionName símbolo exportado
     * @throws ExecutionException error del comando
     */
    private static void createAssemblyFile(
            ExecutionEvent event,
            IProject project,
            String fileName,
            String assemblyCode,
            String functionName)
            throws ExecutionException {

        try {

            /*
             * Archivo creado por el servicio SIWA.
             */
            IFile file =
                    SiwaAssemblyCodeService
                            .createAssemblyFile(
                                    project,
                                    fileName,
                                    assemblyCode,
                                    functionName);

            MessageDialog.openInformation(
                    HandlerUtil.getActiveShell(event),
                    "SIWA Assembly",
                    "Assembly file created successfully.\n\n"
                            + "File: "
                            + file.getProjectRelativePath());

        } catch (CoreException exception) {

            MessageDialog.openError(
                    HandlerUtil.getActiveShell(event),
                    "SIWA Assembly",
                    exception.getStatus().getMessage());
        }
    }

    /**
     * Identifica el proyecto Eclipse asociado
     * a la selección o al editor activo.
     *
     * @param selection selección del explorador
     * @param event evento Eclipse
     * @return proyecto encontrado o null
     */
    private static IProject resolveProject(
            ISelection selection,
            ExecutionEvent event) {

        if (selection
                instanceof IStructuredSelection
                structuredSelection) {

            /*
             * Elemento seleccionado en Eclipse.
             */
            Object element =
                    structuredSelection.getFirstElement();

            if (element instanceof IProject project) {
                return project;
            }

            if (element instanceof IResource resource) {
                return resource.getProject();
            }

            if (element instanceof IAdaptable adaptable) {

                /*
                 * Recurso obtenido desde un adaptador.
                 */
                IResource resource =
                        adaptable.getAdapter(IResource.class);

                if (resource != null) {
                    return resource.getProject();
                }
            }
        }

        /*
         * Utilizar el editor cuando la selección
         * del explorador no identifica un proyecto.
         */
        IEditorPart editor =
                HandlerUtil.getActiveEditor(event);

        IFile file =
                resolveEditorFile(editor);

        if (file != null) {
            return file.getProject();
        }

        return null;
    }

    /**
     * Obtiene el archivo Eclipse asociado a un editor.
     *
     * @param editor editor que se examinará
     * @return archivo o null
     */
    private static IFile resolveEditorFile(
            IEditorPart editor) {

        if (editor == null) {
            return null;
        }

        if (editor.getEditorInput()
                instanceof IFileEditorInput fileInput) {

            return fileInput.getFile();
        }

        return null;
    }

    /**
     * Obtiene la indentación anterior al cursor.
     *
     * @param document documento actual
     * @param offset posición del cursor
     * @return indentación encontrada
     * @throws BadLocationException posición inválida
     */
    private static String detectIndentation(
            IDocument document,
            int offset)
            throws BadLocationException {

        /*
         * Línea que contiene la posición del cursor.
         */
        int line =
                document.getLineOfOffset(offset);

        /*
         * Posición donde comienza la línea.
         */
        int lineOffset =
                document.getLineOffset(line);

        /*
         * Texto situado antes del cursor.
         */
        String prefix =
                document.get(
                        lineOffset,
                        offset - lineOffset);

        if (prefix.isBlank()) {
            return prefix;
        }

        return "";
    }

    /**
     * Aplica la indentación a las líneas generadas.
     *
     * @param code bloque de código
     * @param indentation indentación que se aplicará
     * @return código formateado
     */
    private static String applyIndentation(
            String code,
            String indentation) {

        if (indentation == null
                || indentation.isEmpty()) {

            return code;
        }

        return code.replace(
                "\n",
                "\n" + indentation);
    }
}