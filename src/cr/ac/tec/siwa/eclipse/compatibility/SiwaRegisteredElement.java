/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.compatibility;

import cr.ac.tec.siwa.eclipse.validation.SiwaUnsupportedElementType;

/**
 * Represents a function or library registered
 * as SIWA-compatible by the current project.
 *
 * @param type element type
 * @param name registered name
 * @param description optional description
 */
public record SiwaRegisteredElement(
        SiwaUnsupportedElementType type,
        String name,
        String description) {
}