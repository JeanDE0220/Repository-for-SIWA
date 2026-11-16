/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.model;

/**
 * Representa una función registrada como compatible con SIWA.
 */
public class SiwaFunction {

    private final String name;
    private final String description;

    public SiwaFunction(String name, String description) {
        this.name = name;
        this.description = description;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }
}