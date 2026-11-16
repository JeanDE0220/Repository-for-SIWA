/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsole;
import org.eclipse.ui.console.IConsoleManager;
import org.eclipse.ui.console.MessageConsole;
import org.eclipse.ui.console.MessageConsoleStream;

/**
 * Administra la consola de Eclipse utilizada para mostrar resultados de las
 * comparaciones diferenciales entre backends SIWA.
 */
public final class SiwaDifferentialConsole {

    /** Nombre visible de la consola diferencial. */
    private static final String NAME =
            "SIWA Differential";

    private SiwaDifferentialConsole() {
    }

    /**
     * Obtiene la consola diferencial existente o crea una nueva cuando aún
     * no se encuentra registrada en Eclipse.
     *
     * @return consola diferencial de SIWA
     */
    public static MessageConsole getConsole() {

        IConsoleManager manager =
                ConsolePlugin
                        .getDefault()
                        .getConsoleManager();

        for (IConsole console
                : manager.getConsoles()) {

            if (NAME.equals(
                    console.getName())
                    && console
                            instanceof MessageConsole messageConsole) {

                return messageConsole;
            }
        }

        MessageConsole console =
                new MessageConsole(
                        NAME,
                        null);

        manager.addConsoles(
                new IConsole[] {
                        console
                });

        return console;
    }

    /**
     * Crea un nuevo flujo de escritura asociado con la consola diferencial.
     *
     * @return flujo de salida de la consola
     */
    public static MessageConsoleStream newStream() {

        return getConsole()
                .newMessageStream();
    }
}