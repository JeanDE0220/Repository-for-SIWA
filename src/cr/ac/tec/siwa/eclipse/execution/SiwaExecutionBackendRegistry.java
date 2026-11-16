/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registro central de backends de ejecución SIWA disponibles.
 *
 * <p>La clase mantiene una instancia singleton independiente de la interfaz
 * gráfica de Eclipse. Los backends se almacenan por identificador estable
 * y conservan el orden de registro.
 */
public final class SiwaExecutionBackendRegistry {

    private static final SiwaExecutionBackendRegistry INSTANCE =
            new SiwaExecutionBackendRegistry();

    private final Map<String, SiwaExecutionBackend> backends =
            new LinkedHashMap<>();

    private SiwaExecutionBackendRegistry() {
        // Singleton; una sola instancia compartida.
    }

    /**
     * Obtiene la instancia única del registro.
     *
     * @return registro compartido
     */
    public static SiwaExecutionBackendRegistry
            getInstance() {

        return INSTANCE;
    }

    // =========================================================
    // REGISTRO
    // =========================================================

    /**
     * Registra un backend utilizando su identificador estable.
     *
     * @param backend backend que se desea registrar
     * @throws IllegalArgumentException si es nulo, su ID es inválido o ya existe
     */
    public synchronized void register(
            SiwaExecutionBackend backend) {

        if (backend == null) {

            throw new IllegalArgumentException(
                    "SIWA execution backend cannot be null.");
        }

        String id =
                normalizeBackendId(
                        backend.getId());

        if (backends.containsKey(
                id)) {

            throw new IllegalArgumentException(
                    "A SIWA execution backend with ID '"
                            + id
                            + "' is already registered.");
        }

        backends.put(
                id,
                backend);
    }

    /**
     * Elimina un backend registrado por identificador.
     *
     * @param backendId identificador del backend
     */
    public synchronized void unregister(
            String backendId) {

        if (backendId == null
                || backendId.isBlank()) {

            return;
        }

        backends.remove(
                backendId.trim());
    }

    // =========================================================
    // CONSULTA
    // =========================================================

    /**
     * Obtiene un backend por identificador.
     *
     * @param backendId identificador consultado
     * @return backend registrado o {@code null}
     */
    public synchronized SiwaExecutionBackend getBackend(
            String backendId) {

        if (backendId == null
                || backendId.isBlank()) {

            return null;
        }

        return backends.get(
                backendId.trim());
    }

    /**
     * Indica si existe un backend registrado con el identificador recibido.
     *
     * @param backendId identificador consultado
     * @return {@code true} si existe
     */
    public synchronized boolean contains(
            String backendId) {

        return getBackend(
                backendId) != null;
    }

    /**
     * Obtiene los backends registrados en su orden de inserción.
     *
     * @return lista no modificable de backends
     */
    public synchronized List<SiwaExecutionBackend>
            getBackends() {

        return Collections.unmodifiableList(
                new ArrayList<>(
                        backends.values()));
    }

    /**
     * Obtiene la cantidad de backends registrados.
     *
     * @return cantidad de elementos
     */
    public synchronized int size() {

        return backends.size();
    }

    /**
     * Elimina todos los backends del registro.
     */
    public synchronized void clear() {

        backends.clear();
    }

    // =========================================================
    // VALIDACIÓN
    // =========================================================

    /**
     * Valida y normaliza un identificador de backend.
     *
     * @param backendId identificador recibido
     * @return identificador sin espacios exteriores
     */
    private static String normalizeBackendId(
            String backendId) {

        if (backendId == null
                || backendId.isBlank()) {

            throw new IllegalArgumentException(
                    "SIWA execution backend ID "
                            + "cannot be empty.");
        }

        return backendId.trim();
    }
}