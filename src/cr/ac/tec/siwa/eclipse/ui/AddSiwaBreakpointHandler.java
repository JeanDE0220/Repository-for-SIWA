/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import org.eclipse.core.resources.IFile;

import org.eclipse.core.runtime.CoreException;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.text.ITextSelection;

import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.texteditor.ITextEditor;

import cr.ac.tec.siwa.eclipse.breakpoints.SiwaBreakpointManager;
import cr.ac.tec.siwa.eclipse.breakpoints.SiwaBreakpointsView;

import cr.ac.tec.siwa.eclipse.core.SiwaProjectService;

/**
 * Agrega un breakpoint lógico o punto de prueba SIWA en la línea actual
 * del editor de código fuente.
 *
 * <p>El punto resultante se almacena como un marcador asociado al código
 * fuente y no implica por sí mismo una capacidad de detención en hardware.
 */
public final class AddSiwaBreakpointHandler
        extends AbstractHandler {

    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        IEditorPart editorPart =
                HandlerUtil.getActiveEditor(
                        event);

        if (!(editorPart
                instanceof ITextEditor editor)) {

            MessageDialog.openWarning(
                    HandlerUtil
                            .getActiveShell(
                                    event),
                    "SIWA Logical Breakpoints",
                    "Open a C or assembly source file first.");

            return null;
        }

        if (!(editor
                .getEditorInput()
                instanceof IFileEditorInput input)) {

            return null;
        }

        IFile file =
                input.getFile();

        try {

            if (!SiwaProjectService
                    .isSiwaProject(
                            file.getProject())) {

                MessageDialog.openWarning(
                        HandlerUtil
                                .getActiveShell(
                                        event),
                        "SIWA Logical Breakpoints",
                        "SIWA support is not enabled "
                                + "for this project.");

                return null;
            }

            if (!(editor
                    .getSelectionProvider()
                    .getSelection()
                    instanceof ITextSelection selection)) {

                return null;
            }

            int lineNumber =
                    selection.getStartLine()
                            + 1;

            SiwaBreakpointManager
                    .addBreakpoint(
                            file,
                            lineNumber);

            /*
             * Abrir la vista para que el usuario pueda observar
             * inmediatamente el nuevo punto lógico.
             */
            try {

                HandlerUtil
                        .getActiveWorkbenchWindowChecked(
                                event)
                        .getActivePage()
                        .showView(
                                SiwaBreakpointsView.VIEW_ID);

            } catch (PartInitException exception) {

                throw new ExecutionException(
                        "Logical breakpoint / test point "
                                + "was created, but the "
                                + "SIWA Logical Breakpoints View "
                                + "could not be opened.",
                        exception);
            }

        } catch (CoreException exception) {

            throw new ExecutionException(
                    "Unable to add SIWA logical "
                            + "breakpoint / test point.",
                    exception);
        }

        return null;
    }
}