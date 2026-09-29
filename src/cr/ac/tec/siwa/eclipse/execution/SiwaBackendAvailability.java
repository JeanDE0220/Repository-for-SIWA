/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

/**
 * Result returned when probing whether a SIWA
 * execution backend is currently usable.
 *
 * Stage 20.14-A.
 */
public record SiwaBackendAvailability(
        boolean available,
        String message) {

    public SiwaBackendAvailability {

        message =
                message == null
                        ? ""
                        : message;
    }

    public static SiwaBackendAvailability available(
            String message) {

        return new SiwaBackendAvailability(
                true,
                message);
    }

    public static SiwaBackendAvailability unavailable(
            String message) {

        return new SiwaBackendAvailability(
                false,
                message);
    }
}