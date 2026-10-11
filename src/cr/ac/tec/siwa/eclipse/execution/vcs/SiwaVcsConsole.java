/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.vcs;

import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsole;
import org.eclipse.ui.console.IConsoleManager;
import org.eclipse.ui.console.MessageConsole;
import org.eclipse.ui.console.MessageConsoleStream;

/**
 * Console used by the manual VCS reference backend.
 */
public final class SiwaVcsConsole {

    private static final String CONSOLE_NAME =
            "SIWA VCS";

    private SiwaVcsConsole() {
    }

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

    public static MessageConsoleStream newStream() {

        return getConsole()
                .newMessageStream();
    }
}