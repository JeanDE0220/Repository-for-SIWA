/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.validation;

/**
 * Representa un elemento del código fuente que no está registrado
 * como compatible con la configuración actual de SIWA.
 *
 * @param type categoría del elemento encontrado.
 * @param name nombre del elemento.
 * @param line número de línea donde se identificó.
 */
public record SiwaUnsupportedElement(
        SiwaUnsupportedElementType type,
        String name,
        int line) {

}