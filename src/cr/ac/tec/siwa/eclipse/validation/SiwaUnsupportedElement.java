/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.validation;

/**
 * Represents one source-code element that is not
 * currently registered as compatible with SIWA.
 *
 * @param type element type
 * @param name element name
 * @param line source-code line
 */
public record SiwaUnsupportedElement(
        SiwaUnsupportedElementType type,
        String name,
        int line) {
}