/*Creat by: Jean Paul Dobrosky Espinoza*/

package cr.ac.tec.siwa.eclipse.model;

/* Represents a function registered as compatible with SIWA */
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