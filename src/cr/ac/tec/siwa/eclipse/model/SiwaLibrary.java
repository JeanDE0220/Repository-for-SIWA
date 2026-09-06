/*Creat by: Jean Paul Dobrosky Espinoza*/

package cr.ac.tec.siwa.eclipse.model;

/* Represents a library registered as compatible with SIWA */
public class SiwaLibrary {

    private final String name;

    public SiwaLibrary(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}