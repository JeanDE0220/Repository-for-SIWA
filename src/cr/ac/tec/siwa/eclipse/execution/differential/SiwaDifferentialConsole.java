/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsole;
import org.eclipse.ui.console.IConsoleManager;
import org.eclipse.ui.console.MessageConsole;
import org.eclipse.ui.console.MessageConsoleStream;

/**
 * Eclipse console used for SIWA backend comparisons.
 */
public final class SiwaDifferentialConsole {

    private static final String NAME =
            "SIWA Differential";

    private SiwaDifferentialConsole() {
    }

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

    public static MessageConsoleStream newStream() {

        return getConsole()
                .newMessageStream();
    }
}