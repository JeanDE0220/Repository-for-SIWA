/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

/**
 * Represents an execution-backend failure.
 *
 * Stage 20.14-A.
 *
 * This exception is independent from Eclipse and
 * from any specific simulator implementation.
 */
public final class SiwaExecutionException
        extends Exception {

    private static final long serialVersionUID =
            1L;

    public SiwaExecutionException(
            String message) {

        super(
                message);
    }

    public SiwaExecutionException(
            String message,
            Throwable cause) {

        super(
                message,
                cause);
    }
}
