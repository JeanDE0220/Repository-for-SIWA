/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

/**
 * Representa el resultado de comprobar si un backend de ejecución SIWA
 * puede utilizarse en el entorno actual.
 *
 * @param available indica si el backend está disponible
 * @param message mensaje descriptivo asociado con la comprobación
 */
public record SiwaBackendAvailability(
        boolean available,
        String message) {

    /**
     * Normaliza el mensaje asociado con el resultado de disponibilidad.
     */
    public SiwaBackendAvailability {

        message =
                message == null
                        ? ""
                        : message;
    }

    /**
     * Crea un resultado que indica que el backend está disponible.
     *
     * @param message mensaje descriptivo
     * @return resultado disponible
     */
    public static SiwaBackendAvailability available(
            String message) {

        return new SiwaBackendAvailability(
                true,
                message);
    }

    /**
     * Crea un resultado que indica que el backend no está disponible.
     *
     * @param message mensaje descriptivo
     * @return resultado no disponible
     */
    public static SiwaBackendAvailability unavailable(
            String message) {

        return new SiwaBackendAvailability(
                false,
                message);
    }
}