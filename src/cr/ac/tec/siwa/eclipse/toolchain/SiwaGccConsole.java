/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.toolchain;

import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsole;
import org.eclipse.ui.console.IConsoleManager;
import org.eclipse.ui.console.MessageConsole;

/**
 * Provides the Eclipse Console used by
 * the SIWA GCC integration.
 *
 * Stage 20.6:
 *
 * A single console named "SIWA GCC" is reused
 * for compiler executions.
 */
public final class SiwaGccConsole {

    public static final String CONSOLE_NAME =
            "SIWA GCC";

    private static MessageConsole console;

    private SiwaGccConsole() {
        // Utility class.
    }

    /**
     * Returns the SIWA GCC console.
     *
     * If the console already exists, it is reused.
     * Otherwise, a new Eclipse MessageConsole is
     * created and registered.
     *
     * @return SIWA GCC console
     */
    public static synchronized MessageConsole
            getConsole() {

        if (console != null) {

            return console;
        }

        ConsolePlugin consolePlugin =
                ConsolePlugin.getDefault();

        IConsoleManager consoleManager =
                consolePlugin
                        .getConsoleManager();

        /*
         * Search for an existing console first.
         *
         * This is important after view restoration
         * or plugin reloads.
         */
        for (IConsole existing
                : consoleManager.getConsoles()) {

            if (existing
                    instanceof MessageConsole
                            messageConsole
                    && CONSOLE_NAME.equals(
                            messageConsole.getName())) {

                console =
                        messageConsole;

                return console;
            }
        }

        /*
         * No existing SIWA GCC console was found.
         */
        console =
                new MessageConsole(
                        CONSOLE_NAME,
                        null);

        consoleManager.addConsoles(
                new IConsole[] {
                        console
                });

        return console;
    }

    /**
     * Prepares the console for a new GCC run.
     *
     * The previous execution output is cleared so
     * each run displays only its own diagnostics.
     *
     * @return prepared console
     */
    public static MessageConsole prepareForRun() {

        MessageConsole currentConsole =
                getConsole();

        currentConsole.clearConsole();

        /*
         * Activates the Eclipse Console view and
         * selects this console.
         */
        currentConsole.activate();

        return currentConsole;
    }

    /**
     * Makes the existing SIWA GCC console visible
     * without clearing its contents.
     */
    public static void show() {

        getConsole()
                .activate();
    }
}