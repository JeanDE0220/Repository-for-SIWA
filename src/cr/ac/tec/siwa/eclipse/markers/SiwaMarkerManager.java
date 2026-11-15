/* Created by: Jean Paul Dobrosky Espinoza */

/*
 * Proyecto: SIWA - complemento Eclipse.
 *
 * Correcciones OE1-H01 y OE1-H02.
 *
 * Responsabilidad:
 * Crear y eliminar exclusivamente los marcadores
 * de problemas generados por el plugin SIWA.
 *
 * Los marcadores de CDT y de otros componentes
 * de Eclipse no deben modificarse.
 *
 * La propiedad SOURCE_ID permite identificar
 * explícitamente los diagnósticos propios.
 */

package cr.ac.tec.siwa.eclipse.markers;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;

import cr.ac.tec.siwa.eclipse.validation.SiwaDiagnostic;
import cr.ac.tec.siwa.eclipse.validation.SiwaDiagnosticType;

/**
 * Administra los marcadores de diagnóstico
 * generados por el validador SIWA.
 *
 * No administra marcadores producidos
 * por el indexador CDT ni por GCC.
 */
public final class SiwaMarkerManager {

    /**
     * Identificador del tipo de marcador SIWA
     * declarado en plugin.xml.
     */
    public static final String MARKER_ID =
            "cr.ac.tec.siwa.eclipse.problem";

    /**
     * Identificador del origen de los marcadores.
     *
     * Permite distinguir los diagnósticos SIWA
     * de otros problemas mostrados en Eclipse.
     */
    public static final String SOURCE_ID =
            "cr.ac.tec.siwa.eclipse";

    /**
     * Constructor privado de la clase utilitaria.
     */
    private SiwaMarkerManager() {
        // No se crean instancias.
    }

    /**
     * Elimina los marcadores SIWA asociados
     * a un archivo.
     *
     * No elimina los problemas del indexador CDT.
     *
     * @param file archivo Eclipse
     * @throws CoreException si Eclipse no puede
     *         modificar los marcadores
     */
    public static void clearMarkers(
            IFile file)
            throws CoreException {

        file.deleteMarkers(
                MARKER_ID,
                true,
                IResource.DEPTH_ZERO);
    }

    /**
     * Crea un marcador Eclipse a partir
     * de un diagnóstico del validador SIWA.
     *
     * @param file archivo asociado al problema
     * @param diagnostic diagnóstico SIWA
     * @throws CoreException si no puede crearse
     *         el marcador
     */
    public static void createMarker(
            IFile file,
            SiwaDiagnostic diagnostic)
            throws CoreException {

        /*
         * Crear exclusivamente un marcador
         * del tipo propio de SIWA.
         */
        IMarker marker =
                file.createMarker(
                        MARKER_ID);

        /*
         * Corrección H01/H02.
         *
         * Identificar explícitamente el productor
         * sin modificar el diagnóstico original.
         */
        marker.setAttribute(
                IMarker.SOURCE_ID,
                SOURCE_ID);

        /*
         * Conservar el mensaje del validador.
         */
        marker.setAttribute(
                IMarker.MESSAGE,
                diagnostic.getMessage());

        /*
         * Mantener la severidad real.
         *
         * ERROR continúa siendo ERROR.
         * WARNING continúa siendo WARNING.
         * INFO continúa siendo INFO.
         */
        marker.setAttribute(
                IMarker.SEVERITY,
                toMarkerSeverity(
                        diagnostic.getType()));

        /*
         * Asociar el diagnóstico con su línea,
         * cuando esta información está disponible.
         */
        if (diagnostic.getLine() > 0) {

            marker.setAttribute(
                    IMarker.LINE_NUMBER,
                    diagnostic.getLine());
        }
    }

    /**
     * Convierte la severidad interna SIWA
     * en una severidad reconocida por Eclipse.
     *
     * @param type tipo de diagnóstico SIWA
     * @return severidad IMarker equivalente
     */
    private static int toMarkerSeverity(
            SiwaDiagnosticType type) {

        return switch (type) {

            case ERROR ->
                IMarker.SEVERITY_ERROR;

            case WARNING ->
                IMarker.SEVERITY_WARNING;

            case INFO ->
                IMarker.SEVERITY_INFO;
        };
    }
}