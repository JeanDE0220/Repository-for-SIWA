/*Creat by: Jean Paul Dobrosky Espinoza*/

package cr.ac.tec.siwa.eclipse.model;

/* Represents an instruction supported by the SIWA architecture */
public class SiwaInstruction {

    private final String name;
    private final String operation;

    public SiwaInstruction(String name, String operation) {
        this.name = name;
        this.operation = operation;
    }

    public String getName() {
        return name;
    }

    public String getOperation() {
        return operation;
    }
}