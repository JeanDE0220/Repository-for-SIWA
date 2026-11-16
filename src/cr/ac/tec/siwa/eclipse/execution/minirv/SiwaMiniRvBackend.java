/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Backend de SIWA MiniRV implementado del lado de Eclipse.
 *
 * <p>El proceso nativo continúa declarando
 * {@code pause/continue/breakpoints=false}. Estas capacidades se construyen
 * en la capa Java mediante las operaciones {@code step/state} del protocolo
 * versión 1, manteniendo explícita la separación entre las capacidades del
 * proceso nativo y las capacidades compuestas expuestas por Eclipse.
 */
public final class SiwaMiniRvBackend implements SiwaExecutionBackend {

    /** Identificador estable utilizado para registrar el backend. */
    public static final String ID = "siwa-minirv";

    /** Nombre legible mostrado al usuario. */
    public static final String DISPLAY_NAME = "SIWA MiniRV";

    /** Capacidades realmente expuestas por la integración de Eclipse. */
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

    /** {@inheritDoc} */
    @Override
    public String getId() {
        return ID;
    }

    /** {@inheritDoc} */
    @Override
    public String getDisplayName() {
        return DISPLAY_NAME;
    }

    /** {@inheritDoc} */
    @Override
    public Set<SiwaExecutionCapability> getCapabilities() {
        return CAPABILITIES;
    }

    /**
     * Comprueba si el ejecutable nativo de SIWA MiniRV puede resolverse
     * en el entorno actual.
     *
     * @return disponibilidad del backend y ubicación resuelta
     */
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

    /**
     * Prepara una sesión persistente de MiniRV, valida el BIN requerido,
     * inicia el proceso nativo, realiza el saludo del protocolo y carga
     * {@code program.bin}.
     *
     * @param request solicitud neutral de ejecución
     * @return sesión MiniRV preparada
     * @throws SiwaExecutionException si la preparación no puede completarse
     * @throws InterruptedException si la preparación es interrumpida
     */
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
                    // Se conserva la falla original de preparación.
                }
            }

            throw exception;
        }
    }

    /**
     * Valida que un breakpoint pertenezca al rango FETCH local y esté
     * alineado a cuatro bytes.
     */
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