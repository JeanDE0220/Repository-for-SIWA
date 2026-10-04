package cr.ac.tec.siwa.eclipse;

import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.BundleContext;

import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionBackendRegistry;
import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvBackend;

/**
 * The activator class controls the plug-in life cycle.
 */
public class Activator
        extends AbstractUIPlugin {

    public static final String PLUGIN_ID =
            "cr.ac.tec.siwa.eclipse"; //$NON-NLS-1$

    private static Activator plugin;

    public Activator() {
    }

    @Override
    public void start(
            BundleContext context)
            throws Exception {

        super.start(
                context);

        plugin =
                this;

        SiwaExecutionBackendRegistry registry =
                SiwaExecutionBackendRegistry
                        .getInstance();

        if (!registry.contains(
                SiwaMiniRvBackend.ID)) {

            registry.register(
                    new SiwaMiniRvBackend());
        }
    }

    @Override
    public void stop(
            BundleContext context)
            throws Exception {

        SiwaExecutionBackendRegistry
                .getInstance()
                .unregister(
                        SiwaMiniRvBackend.ID);

        plugin =
                null;

        super.stop(
                context);
    }

    public static Activator getDefault() {

        return plugin;
    }
}
