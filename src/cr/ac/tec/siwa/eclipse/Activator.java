/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse;

import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.BundleContext;

import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionBackendRegistry;
import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvBackend;

/**
 * Controla el ciclo de vida principal del complemento SIWA dentro
 * de Eclipse.
 *
 * <p>La clase es inicializada automáticamente por la plataforma
 * Eclipse/OSGi cuando el complemento es activado y permite realizar
 * las tareas de inicialización y liberación de recursos asociadas
 * al plugin.
 *
 * <p>Durante el inicio se registra el backend local
 * {@link SiwaMiniRvBackend} en el registro global de backends de
 * ejecución SIWA. Durante la detención del complemento, dicho
 * backend es eliminado del registro.
 *
 * <p>También mantiene la instancia activa del complemento para que
 * otros componentes puedan obtenerla mediante {@link #getDefault()}.
 */
public class Activator
        extends AbstractUIPlugin {

    /**
     * Identificador único del complemento SIWA dentro de Eclipse.
     *
     * <p>Debe coincidir con el identificador definido en la
     * configuración del plugin.
     */
    public static final String PLUGIN_ID =
            "cr.ac.tec.siwa.eclipse"; //$NON-NLS-1$

    /**
     * Instancia activa del complemento.
     *
     * <p>Se establece durante {@link #start(BundleContext)} y se
     * libera durante {@link #stop(BundleContext)}.
     */
    private static Activator plugin;

    /**
     * Construye el activador del complemento.
     *
     * <p>La plataforma Eclipse crea esta instancia automáticamente
     * durante el proceso de activación del plugin.
     */
    public Activator() {
    }

    /**
     * Inicia el complemento SIWA.
     *
     * <p>Además de ejecutar la inicialización proporcionada por
     * {@link AbstractUIPlugin}, este método registra el backend
     * local SIWA MiniRV cuando todavía no se encuentra disponible
     * en el registro de backends.
     *
     * @param context contexto OSGi asociado al complemento
     * @throws Exception si ocurre un error durante la inicialización
     *         del complemento
     */
    @Override
    public void start(
            BundleContext context)
            throws Exception {

        /*
         * Inicializa primero los servicios proporcionados por
         * AbstractUIPlugin.
         */
        super.start(
                context);

        /*
         * Conserva la instancia activa del complemento para que
         * pueda ser consultada desde otros componentes.
         */
        plugin =
                this;

        /*
         * Obtiene el registro central de backends de ejecución
         * disponibles para SIWA.
         */
        SiwaExecutionBackendRegistry registry =
                SiwaExecutionBackendRegistry
                        .getInstance();

        /*
         * Registra MiniRV únicamente si no existe previamente.
         * Esto evita registrar dos veces el mismo backend durante
         * el ciclo de vida del complemento.
         */
        if (!registry.contains(
                SiwaMiniRvBackend.ID)) {

            registry.register(
                    new SiwaMiniRvBackend());
        }
    }

    /**
     * Detiene el complemento SIWA.
     *
     * <p>El backend MiniRV es eliminado del registro antes de liberar
     * la instancia activa y delegar la finalización restante a
     * {@link AbstractUIPlugin}.
     *
     * @param context contexto OSGi asociado al complemento
     * @throws Exception si ocurre un error durante la detención
     *         del complemento
     */
    @Override
    public void stop(
            BundleContext context)
            throws Exception {

        /*
         * Elimina MiniRV del registro global para evitar conservar
         * referencias a un backend perteneciente a un plugin
         * detenido.
         */
        SiwaExecutionBackendRegistry
                .getInstance()
                .unregister(
                        SiwaMiniRvBackend.ID);

        /*
         * El complemento deja de estar disponible como instancia
         * activa.
         */
        plugin =
                null;

        /*
         * Completa el proceso estándar de detención del plugin.
         */
        super.stop(
                context);
    }

    /**
     * Obtiene la instancia actualmente activa del complemento SIWA.
     *
     * @return instancia activa del complemento, o {@code null} si
     *         todavía no ha sido iniciado o ya fue detenido
     */
    public static Activator getDefault() {

        return plugin;
    }
}