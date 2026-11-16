/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.util.Set;

/**
 * Contrato común implementado por todos los backends de ejecución SIWA.
 *
 * <p>La interfaz desacopla la API general de ejecución de implementaciones
 * concretas como SIWA MiniRV o VCS. Un backend adicional puede implementar
 * el mismo contrato sin modificar a los consumidores de la capa de ejecución.
 *
 * <p>Cada backend debe anunciar únicamente las capacidades que realmente
 * implementa.
 */
public interface SiwaExecutionBackend {

    /**
     * Obtiene el identificador estable del backend.
     *
     * <p>El valor se utiliza para registro, selección y trazabilidad.
     *
     * @return identificador único del backend
     */
    String getId();

    /**
     * Obtiene el nombre legible del backend.
     *
     * @return nombre mostrado al usuario
     */
    String getDisplayName();

    /**
     * Obtiene las capacidades realmente implementadas por el backend.
     *
     * @return conjunto de capacidades soportadas
     */
    Set<SiwaExecutionCapability> getCapabilities();

    /**
     * Comprueba si el backend puede utilizarse en el entorno actual.
     *
     * @return resultado de disponibilidad
     */
    SiwaBackendAvailability probe();

    /**
     * Crea y prepara una nueva sesión de ejecución.
     *
     * @param request solicitud neutral de ejecución
     * @return sesión preparada
     * @throws SiwaExecutionException si el backend no puede preparar la sesión
     * @throws InterruptedException si la preparación es interrumpida
     */
    SiwaExecutionSession prepare(
            SiwaExecutionRequest request)
            throws SiwaExecutionException,
            InterruptedException;

    // =========================================================
    // UTILIDADES DE CAPACIDADES
    // =========================================================

    /**
     * Indica si el backend anuncia una capacidad concreta.
     *
     * @param capability capacidad consultada
     * @return {@code true} si está soportada
     */
    default boolean supports(
            SiwaExecutionCapability capability) {

        if (capability == null) {

            return false;
        }

        Set<SiwaExecutionCapability> capabilities =
                getCapabilities();

        return capabilities != null
                && capabilities.contains(
                        capability);
    }

    /**
     * Exige que el backend implemente una capacidad antes de continuar.
     *
     * @param capability capacidad requerida
     * @throws SiwaExecutionException si no está soportada
     */
    default void requireCapability(
            SiwaExecutionCapability capability)
            throws SiwaExecutionException {

        if (!supports(
                capability)) {

            throw new SiwaExecutionException(
                    "SIWA backend '"
                            + getDisplayName()
                            + "' does not support capability "
                            + capability
                            + ".");
        }
    }
}