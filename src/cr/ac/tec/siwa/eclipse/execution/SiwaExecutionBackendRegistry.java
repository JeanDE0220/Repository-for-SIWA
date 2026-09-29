/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registry of available SIWA execution backends.
 *
 * Stage 20.14-A.
 *
 * The registry is independent from Eclipse UI.
 */
public final class SiwaExecutionBackendRegistry {

    private static final SiwaExecutionBackendRegistry INSTANCE =
            new SiwaExecutionBackendRegistry();

    private final Map<String, SiwaExecutionBackend> backends =
            new LinkedHashMap<>();

    private SiwaExecutionBackendRegistry() {
        // Singleton.
    }

    public static SiwaExecutionBackendRegistry
            getInstance() {

        return INSTANCE;
    }

    // =========================================================
    // REGISTRATION
    // =========================================================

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
    // QUERY
    // =========================================================

    public synchronized SiwaExecutionBackend getBackend(
            String backendId) {

        if (backendId == null
                || backendId.isBlank()) {

            return null;
        }

        return backends.get(
                backendId.trim());
    }

    public synchronized boolean contains(
            String backendId) {

        return getBackend(
                backendId) != null;
    }

    public synchronized List<SiwaExecutionBackend>
            getBackends() {

        return Collections.unmodifiableList(
                new ArrayList<>(
                        backends.values()));
    }

    public synchronized int size() {

        return backends.size();
    }

    public synchronized void clear() {

        backends.clear();
    }

    // =========================================================
    // VALIDATION
    // =========================================================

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
