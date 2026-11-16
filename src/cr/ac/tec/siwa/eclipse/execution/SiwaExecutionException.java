/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

/**
 * Representa un fallo producido por la capa de ejecución o por un backend
 * SIWA.
 *
 * <p>La excepción es independiente de Eclipse y de cualquier simulador
 * concreto, lo que permite utilizarla en el contrato común de ejecución.
 */
public final class SiwaExecutionException
        extends Exception {

    /** Identificador de serialización de la excepción. */
    private static final long serialVersionUID =
            1L;

    /**
     * Crea una excepción con un mensaje descriptivo.
     *
     * @param message descripción del fallo
     */
    public SiwaExecutionException(
            String message) {

        super(
                message);
    }

    /**
     * Crea una excepción con mensaje y causa original.
     *
     * @param message descripción del fallo
     * @param cause causa que originó la excepción
     */
    public SiwaExecutionException(
            String message,
            Throwable cause) {

        super(
                message,
                cause);
    }
}