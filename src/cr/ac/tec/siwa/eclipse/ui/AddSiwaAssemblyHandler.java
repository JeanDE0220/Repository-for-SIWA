/* Created by: Jean Paul Dobrosky Espinoza */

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
 * Opens the graphical assistant used to add
 * SIWA assembly code.
 *
 * The user can:
 *
 * - Insert inline Assembly into an active C file.
 * - Create a new standalone .S file.
 */
public final class AddSiwaAssemblyHandler
        extends AbstractHandler {

    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        /*
         * Obtain the current Eclipse selection.
         */
        ISelection selection =
                HandlerUtil.getCurrentSelection(
                        event);

        /*
         * Resolve the project associated with
         * the current selection.
         */
        IProject project =
                resolveProject(
                        selection,
                        event);

        if (project == null) {

            MessageDialog.openWarning(
                    HandlerUtil.getActiveShell(event),
                    "SIWA Assembly",
                    "Select a project or a source file first.");

            return null;
        }

        try {

            /*
             * Assembly assistance is only available
             * for SIWA-enabled projects.
             */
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
         * Open the graphical Assembly assistant.
         */
        AddSiwaAssemblyDialog dialog =
                new AddSiwaAssemblyDialog(
                        HandlerUtil.getActiveShell(event));

        if (dialog.open() != Window.OK) {

            /*
             * User pressed Cancel.
             */
            return null;
        }

        /*
         * Execute the selected operation.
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
                    dialog.getAssemblyCode());
        }

        return null;
    }

    /**
     * Inserts generated inline Assembly into
     * the currently active C editor.
     */
    private static void insertInlineAssembly(
            ExecutionEvent event,
            IProject project,
            String assemblyCode)
            throws ExecutionException {

        IEditorPart editor =
                HandlerUtil.getActiveEditor(
                        event);

        /*
         * Inline insertion requires a text editor.
         */
        if (!(editor instanceof ITextEditor textEditor)) {

            MessageDialog.openWarning(
                    HandlerUtil.getActiveShell(event),
                    "SIWA Assembly",
                    "Open the target C file before "
                            + "inserting inline Assembly.");

            return;
        }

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
         * The active file must belong to the same
         * SIWA project selected by the user.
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
         * For this first version of the assistant,
         * inline Assembly is inserted only in .c files.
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

        IDocument document =
                textEditor
                        .getDocumentProvider()
                        .getDocument(
                                textEditor.getEditorInput());

        if (document == null) {

            throw new ExecutionException(
                    "Unable to access the active C document.");
        }

        /*
         * Obtain current cursor position or
         * selected text.
         */
        ISelection editorSelection =
                textEditor
                        .getSelectionProvider()
                        .getSelection();

        if (!(editorSelection
                instanceof ITextSelection textSelection)) {

            throw new ExecutionException(
                    "Unable to determine the current "
                            + "text selection.");
        }

        int offset =
                textSelection.getOffset();

        int length =
                textSelection.getLength();

        /*
         * Generate the C inline Assembly block.
         */
        String generatedCode =
                SiwaAssemblyCodeService
                        .buildInlineAssemblyBlock(
                                assemblyCode);

        try {

            /*
             * Preserve the indentation of the
             * current C source line.
             */
            String indentation =
                    detectIndentation(
                            document,
                            offset);

            String formattedCode =
                    applyIndentation(
                            generatedCode,
                            indentation);

            /*
             * Replace selected text or insert
             * Assembly at the current cursor position.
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
     * Creates a new standalone SIWA Assembly file.
     */
    private static void createAssemblyFile(
            ExecutionEvent event,
            IProject project,
            String fileName,
            String assemblyCode)
            throws ExecutionException {

        try {

            IFile file =
                    SiwaAssemblyCodeService
                            .createAssemblyFile(
                                    project,
                                    fileName,
                                    assemblyCode);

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
                    exception.getStatus()
                            .getMessage());
        }
    }

    /**
     * Resolves the Eclipse project associated
     * with the current selection or active editor.
     */
    private static IProject resolveProject(
            ISelection selection,
            ExecutionEvent event) {

        if (selection
                instanceof IStructuredSelection
                structuredSelection) {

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
        }

        /*
         * If nothing useful was selected in
         * Project Explorer, try the active editor.
         */
        IEditorPart editor =
                HandlerUtil.getActiveEditor(
                        event);

        IFile file =
                resolveEditorFile(editor);

        if (file != null) {

            return file.getProject();
        }

        return null;
    }

    /**
     * Resolves the Eclipse workspace file
     * associated with an editor.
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
     * Detects indentation before the current
     * editor cursor.
     */
    private static String detectIndentation(
            IDocument document,
            int offset)
            throws BadLocationException {

        int line =
                document.getLineOfOffset(
                        offset);

        int lineOffset =
                document.getLineOffset(
                        line);

        String prefix =
                document.get(
                        lineOffset,
                        offset - lineOffset);

        /*
         * If everything before the cursor on the
         * current line is whitespace, reuse it.
         */
        if (prefix.isBlank()) {

            return prefix;
        }

        return "";
    }

    /**
     * Applies indentation to every line after
     * the first generated line.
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