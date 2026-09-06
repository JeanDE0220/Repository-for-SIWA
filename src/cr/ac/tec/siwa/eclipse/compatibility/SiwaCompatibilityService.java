/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.compatibility;

import org.eclipse.core.resources.IProject;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;

/**
 * Resolves whether functions and libraries are
 * currently considered SIWA-compatible.
 *
 * Compatibility can come from:
 *
 * 1. The base SIWA JSON configuration.
 * 2. Project-specific registrations.
 */
public final class SiwaCompatibilityService {

    private SiwaCompatibilityService() {
        // Utility class.
    }

    /**
     * Checks function compatibility.
     */
    public static boolean isFunctionCompatible(
            IProject project,
            String functionName) {

        if (functionName == null
                || functionName.isBlank()) {

            return false;
        }

        /*
         * Base SIWA configuration.
         */
        if (SiwaArchitecture
                .getInstance()
                .getFunctionByName(
                        functionName) != null) {

            return true;
        }

        /*
         * Project-specific registration.
         */
        return SiwaCompatibilityStore
                .isFunctionRegistered(
                        project,
                        functionName);
    }

    /**
     * Checks library compatibility.
     */
    public static boolean isLibraryCompatible(
            IProject project,
            String libraryName) {

        if (libraryName == null
                || libraryName.isBlank()) {

            return false;
        }

        /*
         * Base SIWA configuration.
         */
        if (SiwaArchitecture
                .getInstance()
                .getLibraryByName(
                        libraryName) != null) {

            return true;
        }

        /*
         * Project-specific registration.
         */
        return SiwaCompatibilityStore
                .isLibraryRegistered(
                        project,
                        libraryName);
    }
}