/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.model;

/**
 * Representa una biblioteca registrada como compatible con SIWA.
 */
public class SiwaLibrary {

    private final String name;

    public SiwaLibrary(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}