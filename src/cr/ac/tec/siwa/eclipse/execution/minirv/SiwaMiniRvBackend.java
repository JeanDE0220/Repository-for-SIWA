/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.minirv;

import java.nio.file.Files;
import java.nio.file.Path;

import java.util.EnumSet;
import java.util.Set;

import cr.ac.tec.siwa.eclipse.execution.SiwaBackendAvailability;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionBackend;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionCapability;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionException;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionRequest;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionSession;

/**
 * Eclipse-side backend for the native
 * SIWA MiniRV process.
 *
 * No CPU state is implemented in Java.
 *
 * All execution is delegated to:
 *
 * siwa-minirv --protocol
 */
public final class SiwaMiniRvBackend
        implements SiwaExecutionBackend {

    public static final String ID =
            "siwa-minirv";

    public static final String DISPLAY_NAME =
            "SIWA MiniRV";

    private static final Set<SiwaExecutionCapability>
            CAPABILITIES =
                    Set.copyOf(
                            EnumSet.of(
                                    SiwaExecutionCapability.PREPARE,
                                    SiwaExecutionCapability.RUN,
                                    SiwaExecutionCapability.RESET,
                                    SiwaExecutionCapability.STEP,
                                    SiwaExecutionCapability.READ_REGISTERS));

    @Override
    public String getId() {

        return ID;
    }

    @Override
    public String getDisplayName() {

        return DISPLAY_NAME;
    }

    @Override
    public Set<SiwaExecutionCapability>
            getCapabilities() {

        return CAPABILITIES;
    }

    @Override
    public SiwaBackendAvailability probe() {

        try {

            SiwaMiniRvExecutableLocator.Resolution
                    resolution =
                            SiwaMiniRvExecutableLocator
                                    .resolve();

            return SiwaBackendAvailability
                    .available(
                            "SIWA MiniRV disponible en "
                                    + resolution.executable()
                                    + " ("
                                    + resolution.source()
                                    + ").");

        } catch (SiwaExecutionException exception) {

            return SiwaBackendAvailability
                    .unavailable(
                            exception.getMessage());
        }
    }

    @Override
    public SiwaExecutionSession prepare(
            SiwaExecutionRequest request)
            throws SiwaExecutionException,
            InterruptedException {

        if (request == null) {

            throw new SiwaExecutionException(
                    "SIWA MiniRV requiere una "
                            + "solicitud de ejecución válida.");
        }

        if (request.hasBreakpointAddresses()) {

            throw new SiwaExecutionException(
                    "SIWA MiniRV todavía no soporta "
                            + "breakpoints de ejecución. "
                            + "Esta capacidad se implementará "
                            + "en 20.15-H.");
        }

        if (request.isTraceRequested()) {

            throw new SiwaExecutionException(
                    "SIWA MiniRV todavía no soporta "
                            + "trazas normalizadas.");
        }

        if (!request
                .getArtifacts()
                .hasBinFile()) {

            throw new SiwaExecutionException(
                    "SIWA MiniRV requiere program.bin "
                            + "derivado de program.elf.");
        }

        Path binary =
                request
                        .getArtifacts()
                        .getBinFile();

        if (!Files.isRegularFile(
                binary)) {

            throw new SiwaExecutionException(
                    "program.bin no existe: "
                            + binary);
        }

        SiwaMiniRvExecutableLocator.Resolution
                resolution =
                        SiwaMiniRvExecutableLocator
                                .resolve();

        SiwaMiniRvProtocolClient client =
                null;

        try {

            client =
                    SiwaMiniRvProtocolClient
                            .start(
                                    resolution.executable(),
                                    request.getWorkingDirectory());

            SiwaMiniRvProtocolClient.HelloInfo hello =
                    client.hello();

            client.load(
                    binary);

            return new SiwaMiniRvSession(
                    this,
                    request,
                    client,
                    resolution,
                    hello);

        } catch (SiwaExecutionException exception) {

            if (client != null) {

                try {

                    client.close();

                } catch (SiwaExecutionException ignored) {

                    /*
                     * Conservamos el error original
                     * de preparación.
                     */
                }
            }

            throw exception;
        }
    }
}