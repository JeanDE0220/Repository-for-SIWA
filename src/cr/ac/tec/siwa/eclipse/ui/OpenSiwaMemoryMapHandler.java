/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import org.eclipse.ui.PartInitException;
import org.eclipse.ui.handlers.HandlerUtil;

import cr.ac.tec.siwa.eclipse.memory.SiwaMemoryMapView;

/**
 * Gestiona la apertura de la vista del mapa de memoria SIWA.
 *
 * Permite acceder desde la interfaz de Eclipse a la vista
 * encargada de presentar la organización de memoria del proyecto.
 */
public final class OpenSiwaMemoryMapHandler
        extends AbstractHandler {

    /**
     * Abre la vista del mapa de memoria en la página activa de Eclipse.
     *
     * @param event evento asociado al comando de apertura.
     * @return {@code null} al completar la solicitud.
     * @throws ExecutionException si ocurre un error al abrir la vista.
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        try {

            // Solicita la visualización de la vista del mapa de memoria.
            HandlerUtil
                    .getActiveWorkbenchWindow(event)
                    .getActivePage()
                    .showView(
                            SiwaMemoryMapView.VIEW_ID);

        } catch (PartInitException exception) {

            throw new ExecutionException(
                    "Unable to open the SIWA Memory Map View.",
                    exception);
        }

        return null;
    }
}