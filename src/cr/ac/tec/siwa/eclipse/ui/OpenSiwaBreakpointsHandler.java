/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import org.eclipse.ui.PartInitException;
import org.eclipse.ui.handlers.HandlerUtil;

import cr.ac.tec.siwa.eclipse.breakpoints.SiwaBreakpointsView;

/**
 * Gestiona la apertura de la vista de puntos de interrupción
 * lógicos y puntos de prueba del complemento SIWA.
 *
 * Utiliza el identificador registrado de la vista para solicitar
 * su visualización en la página activa de Eclipse.
 */
public final class OpenSiwaBreakpointsHandler
        extends AbstractHandler {

    /**
     * Abre la vista de puntos de interrupción lógicos SIWA.
     *
     * @param event evento que contiene el contexto del comando.
     * @return {@code null} después de solicitar la apertura.
     * @throws ExecutionException si Eclipse no puede iniciar la vista.
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        try {

            // Solicita la apertura de la vista registrada de breakpoints.
            HandlerUtil
                    .getActiveWorkbenchWindowChecked(
                            event)
                    .getActivePage()
                    .showView(
                            SiwaBreakpointsView.VIEW_ID);

        } catch (PartInitException exception) {

            throw new ExecutionException(
                    "Unable to open SIWA Logical "
                            + "Breakpoints View.",
                    exception);
        }

        return null;
    }
}