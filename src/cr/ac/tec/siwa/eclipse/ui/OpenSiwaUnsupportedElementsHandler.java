/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import org.eclipse.ui.PartInitException;
import org.eclipse.ui.handlers.HandlerUtil;

import cr.ac.tec.siwa.eclipse.compatibility.SiwaUnsupportedElementsView;

/**
 * Gestiona la apertura de la vista de elementos no reconocidos por SIWA.
 *
 * Permite consultar desde Eclipse los elementos identificados
 * por el subsistema de compatibilidad del complemento.
 */
public final class OpenSiwaUnsupportedElementsHandler
        extends AbstractHandler {

    /**
     * Solicita la apertura de la vista de elementos no reconocidos.
     *
     * @param event evento que proporciona el contexto de ejecución.
     * @return {@code null} al finalizar la operación.
     * @throws ExecutionException si la vista no puede inicializarse.
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        try {

            // Abre la vista mediante su identificador registrado en Eclipse.
            HandlerUtil
                    .getActiveWorkbenchWindow(event)
                    .getActivePage()
                    .showView(
                            SiwaUnsupportedElementsView.VIEW_ID);

        } catch (PartInitException exception) {

            throw new ExecutionException(
                    "Unable to open the SIWA "
                            + "Unrecognized Elements View.",
                    exception);
        }

        return null;
    }
}