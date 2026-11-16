/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.nio.file.Path;

import java.util.Map;

/**
 * Representa una sesión preparada de ejecución SIWA.
 *
 * <p>La misma abstracción permite implementar un proceso local persistente
 * de SIWA MiniRV, un flujo manual de exportación/importación para VCS o
 * backends adicionales sin alterar la API general.
 *
 * <p>Las operaciones predeterminadas verifican primero que el backend
 * anuncie la capacidad correspondiente y luego informan explícitamente
 * cuando la operación todavía no cuenta con implementación.
 */
public interface SiwaExecutionSession
        extends AutoCloseable {

    /** @return identificador estable de la sesión */
    String getId();

    /** @return backend asociado con la sesión */
    SiwaExecutionBackend getBackend();

    /** @return solicitud que originó la sesión */
    SiwaExecutionRequest getRequest();

    /** @return estado actual de la sesión */
    SiwaExecutionState getState();

    // =========================================================
    // EJECUCIÓN DIRECTA
    // =========================================================

    /**
     * Ejecuta el programa cuando el backend soporta ejecución directa.
     *
     * @return resultado de ejecución
     * @throws SiwaExecutionException si la operación no está disponible o falla
     * @throws InterruptedException si la ejecución es interrumpida
     */
    default SiwaExecutionResult run()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.RUN);

        throw notImplemented(
                "run");
    }

    /**
     * Restablece el estado arquitectónico de la sesión.
     *
     * @throws SiwaExecutionException si la operación no está disponible o falla
     * @throws InterruptedException si es interrumpida
     */
    default void reset()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.RESET);

        throw notImplemented(
                "reset");
    }

    /**
     * Detiene explícitamente la ejecución.
     *
     * @throws SiwaExecutionException si la operación no está disponible o falla
     * @throws InterruptedException si es interrumpida
     */
    default void stop()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.STOP);

        throw notImplemented(
                "stop");
    }

    /**
     * Pausa una ejecución en curso.
     *
     * @throws SiwaExecutionException si la operación no está disponible o falla
     * @throws InterruptedException si es interrumpida
     */
    default void pause()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.PAUSE);

        throw notImplemented(
                "pause");
    }

    /**
     * Continúa una ejecución previamente pausada.
     *
     * @throws SiwaExecutionException si la operación no está disponible o falla
     * @throws InterruptedException si es interrumpida
     */
    default void continueExecution()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.CONTINUE);

        throw notImplemented(
                "continue");
    }

    /**
     * Ejecuta un paso arquitectónico.
     *
     * @throws SiwaExecutionException si la operación no está disponible o falla
     * @throws InterruptedException si es interrumpida
     */
    default void step()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.STEP);

        throw notImplemented(
                "step");
    }

    // =========================================================
    // ESTADO ARQUITECTÓNICO
    // =========================================================

    /**
     * Lee el banco de registros de propósito general.
     *
     * @return valores de los registros por índice
     * @throws SiwaExecutionException si la operación no está disponible o falla
     * @throws InterruptedException si es interrumpida
     */
    default Map<Integer, Long> readRegisters()
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.READ_REGISTERS);

        throw notImplemented(
                "readRegisters");
    }

    /**
     * Lee un bloque de memoria del objetivo.
     *
     * @param address dirección inicial
     * @param length cantidad de bytes
     * @return bytes leídos
     * @throws SiwaExecutionException si la operación no está disponible o falla
     * @throws InterruptedException si es interrumpida
     */
    default byte[] readMemory(
            long address,
            int length)
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.READ_MEMORY);

        throw notImplemented(
                "readMemory");
    }

    /**
     * Escribe un bloque de memoria del objetivo.
     *
     * @param address dirección inicial
     * @param data bytes que se desean escribir
     * @throws SiwaExecutionException si la operación no está disponible o falla
     * @throws InterruptedException si es interrumpida
     */
    default void writeMemory(
            long address,
            byte[] data)
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.WRITE_MEMORY);

        throw notImplemented(
                "writeMemory");
    }

    // =========================================================
    // BREAKPOINTS
    // =========================================================

    /**
     * Instala un breakpoint expresado como dirección PC.
     *
     * @param address dirección PC
     * @throws SiwaExecutionException si la operación no está disponible o falla
     * @throws InterruptedException si es interrumpida
     */
    default void setBreakpoint(
            long address)
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.PC_BREAKPOINTS);

        throw notImplemented(
                "setBreakpoint");
    }

    /**
     * Elimina un breakpoint expresado como dirección PC.
     *
     * @param address dirección PC
     * @throws SiwaExecutionException si la operación no está disponible o falla
     * @throws InterruptedException si es interrumpida
     */
    default void removeBreakpoint(
            long address)
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.PC_BREAKPOINTS);

        throw notImplemented(
                "removeBreakpoint");
    }

    // =========================================================
    // BACKEND EXTERNO
    // =========================================================

    /**
     * Exporta un paquete de ejecución preparado.
     *
     * <p>La operación está destinada a backends cuyo flujo se ejecuta
     * fuera del proceso local, como una integración VCS basada en
     * exportación manual.
     *
     * @param destinationDirectory directorio de destino
     * @return ruta del paquete exportado
     * @throws SiwaExecutionException si la operación falla
     * @throws InterruptedException si la operación es interrumpida
     */
    default Path exportPackage(
            Path destinationDirectory)
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.EXPORT_PACKAGE);

        throw notImplemented(
                "exportPackage");
    }

    /**
     * Importa resultados producidos por un entorno de ejecución externo.
     *
     * @param sourceDirectory directorio que contiene los resultados
     * @return resultado normalizado de la ejecución
     * @throws SiwaExecutionException si la importación falla
     * @throws InterruptedException si la operación es interrumpida
     */
    default SiwaExecutionResult importResults(
            Path sourceDirectory)
            throws SiwaExecutionException,
            InterruptedException {

        requireCapability(
                SiwaExecutionCapability.IMPORT_RESULTS);

        throw notImplemented(
                "importResults");
    }

    // =========================================================
    // COMPROBACIÓN DE CAPACIDADES
    // =========================================================

    /**
     * Verifica que el backend asociado anuncie una capacidad.
     *
     * @param capability capacidad requerida
     */
    private void requireCapability(
            SiwaExecutionCapability capability)
            throws SiwaExecutionException {

        SiwaExecutionBackend backend =
                getBackend();

        if (backend == null) {

            throw new SiwaExecutionException(
                    "The SIWA execution session is not "
                            + "associated with a backend.");
        }

        backend.requireCapability(
                capability);
    }

    /**
     * Construye una excepción para una operación anunciada por el backend
     * pero no implementada por la sesión.
     *
     * @param operation nombre de la operación
     * @return excepción descriptiva
     */
    private SiwaExecutionException notImplemented(
            String operation) {

        String backendName =
                getBackend() == null
                        ? "<unknown>"
                        : getBackend()
                                .getDisplayName();

        return new SiwaExecutionException(
                "Backend '"
                        + backendName
                        + "' advertises the required capability, "
                        + "but operation '"
                        + operation
                        + "' has not been implemented.");
    }

    // =========================================================
    // CICLO DE VIDA
    // =========================================================

    /**
     * Cierra la sesión y libera los recursos asociados.
     *
     * @throws SiwaExecutionException si el cierre falla
     */
    @Override
    void close()
            throws SiwaExecutionException;
}