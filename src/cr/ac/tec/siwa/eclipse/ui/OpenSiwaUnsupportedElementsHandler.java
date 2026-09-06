/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import org.eclipse.ui.PartInitException;
import org.eclipse.ui.handlers.HandlerUtil;

import cr.ac.tec.siwa.eclipse.compatibility.SiwaUnsupportedElementsView;

/**
 * Opens the SIWA Unrecognized Elements View.
 */
public final class OpenSiwaUnsupportedElementsHandler
        extends AbstractHandler {

    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        try {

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