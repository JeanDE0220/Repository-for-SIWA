/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.model;

/**
 * Representa una instrucción soportada por la arquitectura SIWA.
 */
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