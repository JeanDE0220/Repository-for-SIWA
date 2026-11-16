/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.compatibility;

import org.eclipse.core.resources.IProject;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;

/**
 * Determina si una función o biblioteca se considera compatible con SIWA.
 *
 * <p>La compatibilidad puede provenir de dos fuentes:
 * <ul>
 *   <li>La configuración base de la arquitectura SIWA.</li>
 *   <li>Los registros de compatibilidad específicos del proyecto.</li>
 * </ul>
 *
 * <p>La configuración base se consulta mediante {@link SiwaArchitecture},
 * mientras que las extensiones definidas por el usuario se consultan
 * mediante {@link SiwaCompatibilityStore}.
 */
public final class SiwaCompatibilityService {

    private SiwaCompatibilityService() {
        // Clase de utilidad.
    }

    /**
     * Comprueba si una función es compatible con SIWA.
     *
     * @param project proyecto Eclipse utilizado para consultar registros locales
     * @param functionName nombre de la función
     * @return {@code true} si la función pertenece a la configuración base
     *         o está registrada como compatible en el proyecto
     */
    public static boolean isFunctionCompatible(
            IProject project,
            String functionName) {

        if (functionName == null
                || functionName.isBlank()) {

            return false;
        }

        /*
         * Configuración base de SIWA.
         */
        if (SiwaArchitecture
                .getInstance()
                .getFunctionByName(
                        functionName) != null) {

            return true;
        }

        /*
         * Registro específico del proyecto.
         */
        return SiwaCompatibilityStore
                .isFunctionRegistered(
                        project,
                        functionName);
    }

    /**
     * Comprueba si una biblioteca es compatible con SIWA.
     *
     * @param project proyecto Eclipse utilizado para consultar registros locales
     * @param libraryName nombre de la biblioteca
     * @return {@code true} si la biblioteca pertenece a la configuración base
     *         o está registrada como compatible en el proyecto
     */
    public static boolean isLibraryCompatible(
            IProject project,
            String libraryName) {

        if (libraryName == null
                || libraryName.isBlank()) {

            return false;
        }

        /*
         * Configuración base de SIWA.
         */
        if (SiwaArchitecture
                .getInstance()
                .getLibraryByName(
                        libraryName) != null) {

            return true;
        }

        /*
         * Registro específico del proyecto.
         */
        return SiwaCompatibilityStore
                .isLibraryRegistered(
                        project,
                        libraryName);
    }
}