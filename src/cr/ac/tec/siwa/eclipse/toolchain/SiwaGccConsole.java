/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.toolchain;

import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsole;
import org.eclipse.ui.console.IConsoleManager;
import org.eclipse.ui.console.MessageConsole;

/**
 * Proporciona la consola de Eclipse utilizada por la integración GCC de SIWA.
 *
 * Se reutiliza una única consola denominada "SIWA GCC" para las
 * ejecuciones del compilador.
 */
public final class SiwaGccConsole {

    /**
     * Nombre único con el que la consola GCC de SIWA se registra en Eclipse.
     */
    public static final String CONSOLE_NAME =
            "SIWA GCC";

    /**
     * Referencia reutilizable a la consola registrada actualmente.
     */
    private static MessageConsole console;

    private SiwaGccConsole() {
        // Clase utilitaria; no debe instanciarse.
    }

    /**
     * Obtiene la consola SIWA GCC.
     *
     * Si ya existe, se reutiliza; de lo contrario se crea y registra una
     * nueva MessageConsole de Eclipse.
     *
     * @return consola SIWA GCC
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
         * Primero busca una consola existente, lo cual permite reutilizarla después de restaurar vistas o recargar el complemento.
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
         * No se encontró una consola SIWA GCC existente.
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
     * Prepara la consola para una nueva ejecución de GCC.
     *
     * Se limpia la salida anterior para que cada ejecución muestre únicamente
     * sus propios diagnósticos.
     *
     * @return consola preparada
     */
    public static MessageConsole prepareForRun() {

        MessageConsole currentConsole =
                getConsole();

        currentConsole.clearConsole();

        /*
         * Activa la vista Console de Eclipse y selecciona esta consola.
         */
        currentConsole.activate();

        return currentConsole;
    }

    /**
     * Hace visible la consola SIWA GCC existente sin borrar su contenido.
     */
    public static void show() {

        getConsole()
                .activate();
    }
}