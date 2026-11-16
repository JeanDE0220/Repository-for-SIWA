/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.compatibility;

import cr.ac.tec.siwa.eclipse.validation.SiwaUnsupportedElementType;

/**
 * Representa una función o biblioteca registrada como compatible
 * con SIWA dentro del proyecto actual.
 *
 * <p>El registro conserva el tipo del elemento, el nombre utilizado
 * para identificarlo y una descripción opcional. La persistencia de
 * estos datos es administrada por {@link SiwaCompatibilityStore}.
 *
 * @param type tipo del elemento registrado
 * @param name nombre registrado
 * @param description descripción opcional
 */
public record SiwaRegisteredElement(
        SiwaUnsupportedElementType type,
        String name,
        String description) {
}