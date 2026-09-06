/*Creat by: Jean Paul Dobrosky Espinoza*/

package cr.ac.tec.siwa.eclipse.model;

/* Represents a Control and Status Register (CSR)
   implemented by the SIWA architecture */
public class SiwaCSR {

    private final String name;
    private final int address;

    public SiwaCSR(String name, int address) {
        this.name = name;
        this.address = address;
    }

    public String getName() {
        return name;
    }

    public int getAddress() {
        return address;
    }
}