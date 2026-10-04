/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsole;
import org.eclipse.ui.console.IConsoleManager;
import org.eclipse.ui.console.MessageConsole;

/**
 * Eclipse console dedicated to SIWA execution.
 */
public final class SiwaExecutionConsole {

    public static final String CONSOLE_NAME =
            "SIWA Execution";

    private static MessageConsole console;

    private SiwaExecutionConsole() {
    }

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

    public static MessageConsole prepareForRun() {

        MessageConsole current =
                getConsole();

        current.clearConsole();

        current.activate();

        return current;
    }
}