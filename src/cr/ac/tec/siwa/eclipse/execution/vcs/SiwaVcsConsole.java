/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.vcs;

import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsole;
import org.eclipse.ui.console.IConsoleManager;
import org.eclipse.ui.console.MessageConsole;
import org.eclipse.ui.console.MessageConsoleStream;

/**
 * Administra la consola de Eclipse utilizada por el backend de referencia VCS.
 *
 * <p>La consola se reutiliza cuando ya existe una instancia registrada con el
 * mismo nombre. El flujo permanece orientado a la ejecución manual de VCS y
 * no implica conexión remota ni automatización por SSH.
 */
public final class SiwaVcsConsole {

    private static final String CONSOLE_NAME =
            "SIWA VCS";

    private SiwaVcsConsole() {
    }

    /**
     * Obtiene la consola VCS existente o crea una nueva cuando todavía no se
     * encuentra registrada en Eclipse.
     *
     * @return consola compartida para el flujo VCS
     */
    public static MessageConsole getConsole() {

        IConsoleManager manager =
                ConsolePlugin
                        .getDefault()
                        .getConsoleManager();

        for (IConsole console
                : manager.getConsoles()) {

            if (CONSOLE_NAME.equals(
                    console.getName())
                    && console instanceof MessageConsole messageConsole) {

                return messageConsole;
            }
        }

        MessageConsole console =
                new MessageConsole(
                        CONSOLE_NAME,
                        null);

        manager.addConsoles(
                new IConsole[] {
                        console
                });

        return console;
    }

    /**
     * Crea un nuevo flujo de escritura asociado con la consola VCS.
     *
     * @return flujo de salida de la consola
     */
    public static MessageConsoleStream newStream() {

        return getConsole()
                .newMessageStream();
    }
}