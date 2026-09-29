/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

import java.util.Set;

/**
 * Common contract implemented by every SIWA
 * execution backend.
 *
 * Stage 20.14-A.
 *
 * Planned implementations:
 *
 * - SiwaMiniRvBackend
 * - SiwaVcsBackend
 *
 * A future remote VCS backend can implement this
 * same interface without changing the general
 * execution API.
 */
public interface SiwaExecutionBackend {

    /**
     * Stable backend identifier.
     *
     * Future examples:
     *
     * siwa-minirv
     * siwa-vcs
     * siwa-vcs-remote
     */
    String getId();

    /**
     * Human-readable backend name.
     */
    String getDisplayName();

    /**
     * Returns the capabilities actually implemented
     * by this backend.
     */
    Set<SiwaExecutionCapability> getCapabilities();

    /**
     * Checks whether this backend can currently be
     * used.
     */
    SiwaBackendAvailability probe();

    /**
     * Creates and prepares a new execution session.
     */
    SiwaExecutionSession prepare(
            SiwaExecutionRequest request)
            throws SiwaExecutionException,
            InterruptedException;

    // =========================================================
    // CAPABILITY HELPERS
    // =========================================================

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