package cr.ac.tec.siwa.eclipse.validation;

public class SiwaDiagnostic {

    private final SiwaDiagnosticType type;
    private final String message;
    private final int line;

    public SiwaDiagnostic(
            SiwaDiagnosticType type,
            String message,
            int line) {

        this.type = type;
        this.message = message;
        this.line = line;
    }

    public SiwaDiagnosticType getType() {
        return type;
    }

    public String getMessage() {
        return message;
    }

    public int getLine() {
        return line;
    }
}