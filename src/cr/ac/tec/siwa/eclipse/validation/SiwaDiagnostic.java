/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.validation;

/**
 * Representa un diagnóstico emitido durante la validación de código SIWA.
 * Conserva su tipo, el mensaje y el número de línea del código fuente.
 */
public class SiwaDiagnostic {

    // Categoría de gravedad asignada al diagnóstico.
    private final SiwaDiagnosticType type;

    // Descripción del problema o información encontrada.
    private final String message;

    // Línea de código fuente a la que corresponde el diagnóstico.
    private final int line;

    /**
     * Crea un diagnóstico con su gravedad, descripción y ubicación.
     *
     * @param type categoría del diagnóstico.
     * @param message descripción del diagnóstico.
     * @param line número de línea del código fuente.
     */
    public SiwaDiagnostic(
            SiwaDiagnosticType type,
            String message,
            int line) {

        this.type = type;
        this.message = message;
        this.line = line;
    }

    /**
     * @return categoría de gravedad del diagnóstico.
     */
    public SiwaDiagnosticType getType() {

        return type;
    }

    /**
     * @return mensaje asociado al diagnóstico.
     */
    public String getMessage() {

        return message;
    }

    /**
     * @return número de línea del código fuente.
     */
    public int getLine() {

        return line;
    }
}