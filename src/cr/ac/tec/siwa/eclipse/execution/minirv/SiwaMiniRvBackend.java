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
 * Eclipse-side SIWA MiniRV backend.
 *
 * Stage 20.15-H.
 *
 * The native process still advertises pause/continue/breakpoints=false.
 * Those capabilities are implemented by this Eclipse backend on top of
 * the already validated protocol-v1 step/state operations. This keeps
 * the distinction between native protocol capabilities and composite
 * Eclipse-backend capabilities explicit.
 */
public final class SiwaMiniRvBackend implements SiwaExecutionBackend {

    public static final String ID = "siwa-minirv";
    public static final String DISPLAY_NAME = "SIWA MiniRV";

    private static final Set<SiwaExecutionCapability> CAPABILITIES =
            Set.copyOf(EnumSet.of(
                    SiwaExecutionCapability.PREPARE,
                    SiwaExecutionCapability.RUN,
                    SiwaExecutionCapability.RESET,
                    SiwaExecutionCapability.STOP,
                    SiwaExecutionCapability.PAUSE,
                    SiwaExecutionCapability.CONTINUE,
                    SiwaExecutionCapability.STEP,
                    SiwaExecutionCapability.READ_REGISTERS,
                    SiwaExecutionCapability.PC_BREAKPOINTS));

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getDisplayName() {
        return DISPLAY_NAME;
    }

    @Override
    public Set<SiwaExecutionCapability> getCapabilities() {
        return CAPABILITIES;
    }

    @Override
    public SiwaBackendAvailability probe() {

        try {

            SiwaMiniRvExecutableLocator.Resolution resolution =
                    SiwaMiniRvExecutableLocator.resolve();

            return SiwaBackendAvailability.available(
                    "SIWA MiniRV disponible en "
                            + resolution.executable()
                            + " ("
                            + resolution.source()
                            + ").");

        } catch (SiwaExecutionException exception) {

            return SiwaBackendAvailability.unavailable(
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
                    "SIWA MiniRV requiere una solicitud de ejecución válida.");
        }

        if (request.isTraceRequested()) {

            throw new SiwaExecutionException(
                    "SIWA MiniRV todavía no soporta trazas normalizadas.");
        }

        if (!request
                .getArtifacts()
                .hasBinFile()) {

            throw new SiwaExecutionException(
                    "SIWA MiniRV requiere program.bin derivado del "
                            + "program.elf autoritativo.");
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

        for (long address
                : request.getBreakpointAddresses()) {

            validateBreakpointAddress(
                    address);
        }

        SiwaMiniRvExecutableLocator.Resolution resolution =
                SiwaMiniRvExecutableLocator.resolve();

        SiwaMiniRvProtocolClient client =
                null;

        try {

            client =
                    SiwaMiniRvProtocolClient.start(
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
                    // Preserve the original preparation failure.
                }
            }

            throw exception;
        }
    }

    private static void validateBreakpointAddress(
            long address)
            throws SiwaExecutionException {

        if (address < 0L
                || address > 0x000007FCL
                || (address & 0x3L) != 0L) {

            throw new SiwaExecutionException(
                    String.format(
                            "Breakpoint PC inválido para FETCH local SIWA: "
                                    + "0x%08X. Debe estar alineado a 4 bytes "
                                    + "entre 0x00000000 y 0x000007FC.",
                            address & 0xFFFFFFFFL));
        }
    }
}