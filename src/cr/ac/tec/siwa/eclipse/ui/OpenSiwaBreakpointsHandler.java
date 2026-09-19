/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import org.eclipse.ui.PartInitException;
import org.eclipse.ui.handlers.HandlerUtil;

import cr.ac.tec.siwa.eclipse.breakpoints.SiwaBreakpointsView;

/**
 * Opens the SIWA Logical Breakpoints /
 * Test Points View.
 */
public final class OpenSiwaBreakpointsHandler
        extends AbstractHandler {

    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        try {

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