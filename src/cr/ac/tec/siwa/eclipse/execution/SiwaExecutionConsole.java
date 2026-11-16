/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsole;
import org.eclipse.ui.console.IConsoleManager;
import org.eclipse.ui.console.MessageConsole;

/**
 * Administra la consola de Eclipse dedicada a la ejecución SIWA.
 *
 * <p>La clase reutiliza una consola existente con el mismo nombre cuando
 * está disponible; de lo contrario crea y registra una nueva instancia.
 */
public final class SiwaExecutionConsole {

    /** Nombre visible de la consola de ejecución SIWA. */
    public static final String CONSOLE_NAME =
            "SIWA Execution";

    /** Referencia compartida a la consola registrada en Eclipse. */
    private static MessageConsole console;

    /**
     * Impide crear instancias de la clase.
     */
    private SiwaExecutionConsole() {
    }

    /**
     * Obtiene la consola SIWA, reutilizando una instancia registrada
     * previamente cuando existe.
     *
     * @return consola de ejecución SIWA
     */
    public static synchronized MessageConsole
            getConsole() {

        if (console != null) {

            return console;
        }

        IConsoleManager manager =
                ConsolePlugin
                        .getDefault()
                        .getConsoleManager();

        for (IConsole existing
                : manager.getConsoles()) {

            if (existing
                    instanceof MessageConsole messageConsole
                    && CONSOLE_NAME.equals(
                            messageConsole.getName())) {

                console =
                        messageConsole;

                return console;
            }
        }

        console =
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
     * Prepara la consola para una nueva ejecución, limpiando su contenido
     * anterior y activándola en Eclipse.
     *
     * @return consola preparada
     */
    public static MessageConsole prepareForRun() {

        MessageConsole current =
                getConsole();

        current.clearConsole();

        current.activate();

        return current;
    }
}