/* Creado por: Jean Paul Dobrosky Espinoza */

/*
 * Proyecto: SIWA - complemento Eclipse.
 *
 * Responsabilidad:
 * Ejecutar las validaciones SIWA sobre los archivos fuente
 * del proyecto Eclipse y administrar los marcadores generados
 * a partir de los diagnósticos obtenidos.
 *
 * Operaciones principales:
 *
 * build:
 *   Determina si corresponde ejecutar una construcción completa
 *   o incremental según la solicitud recibida desde Eclipse.
 *
 * fullBuild:
 *   Recorre los archivos compatibles del proyecto utilizando un
 *   índice compartido de funciones implementadas.
 *
 * incrementalBuild:
 *   Actualiza los diagnósticos cuando cambian recursos. Si cambia
 *   un archivo C o H, revalida el proyecto porque otros archivos
 *   pueden depender de las definiciones modificadas.
 *
 * validateFile:
 *   Ejecuta los validadores y crea marcadores asociados con el
 *   archivo y las líneas donde se detectan diagnósticos.
 *
 * readFile:
 *   Lee el contenido fuente en UTF-8 sin modificar el recurso.
 *
 * clean:
 *   Elimina exclusivamente los marcadores administrados por SIWA.
 *
 * Datos relevantes:
 *
 * definitions:
 *   Nombres de funciones con definición externa disponibles
 *   dentro del proyecto.
 *
 * diagnostics:
 *   Resultados individuales producidos por la validación.
 *
 * monitor:
 *   Permite cancelar el procesamiento desde Eclipse.
 *
 * Restricciones de responsabilidad:
 * - No modifica GCC.
 * - No modifica el linker.
 * - No modifica MiniRV.
 * - No modifica RTL/VCS.
 * - No oculta advertencias auténticas.
 */

package cr.ac.tec.siwa.eclipse.build;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

import java.nio.charset.StandardCharsets;

import java.util.List;
import java.util.Map;
import java.util.Set;

import java.util.stream.Collectors;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.resources.IResourceDeltaVisitor;
import org.eclipse.core.resources.IResourceVisitor;
import org.eclipse.core.resources.IncrementalProjectBuilder;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Status;

import cr.ac.tec.siwa.eclipse.markers.SiwaMarkerManager;

import cr.ac.tec.siwa.eclipse.validation.SiwaDiagnostic;
import cr.ac.tec.siwa.eclipse.validation.SiwaValidator;
import cr.ac.tec.siwa.eclipse.validation.UnsupportedElementAnalyzer;

/**
 * Builder incremental encargado de ejecutar las validaciones
 * de código fuente SIWA dentro de un proyecto Eclipse.
 *
 * <p>Durante una construcción completa obtiene una sola vez
 * las definiciones de funciones disponibles en el proyecto y
 * comparte ese conjunto entre los archivos que se validan.
 *
 * <p>Cuando cambia un archivo C o H se actualizan las validaciones
 * de todo el proyecto para evitar marcadores obsoletos en archivos
 * que dependan de funciones declaradas o implementadas en otros
 * recursos.
 *
 * <p>Este builder administra diagnósticos y marcadores SIWA; no
 * sustituye al proceso de compilación o enlace del toolchain.
 */
public class SiwaBuilder
        extends IncrementalProjectBuilder {

    /**
     * Identificador del builder registrado en Eclipse.
     *
     * Se conserva para no afectar plugin.xml
     * ni los proyectos existentes.
     */
    public static final String BUILDER_ID =
            "cr.ac.tec.siwa.eclipse.siwaBuilder";

    /**
     * Punto de entrada del builder Eclipse.
     *
     * @param kind tipo de construcción
     * @param args argumentos de Eclipse
     * @param monitor monitor de progreso
     * @return proyectos dependientes o {@code null}
     * @throws CoreException si falla la validación
     */
    @Override
    protected IProject[] build(
            int kind,
            Map<String, String> args,
            IProgressMonitor monitor)
            throws CoreException {

        /*
         * Conservar la ejecución completa
         * cuando Eclipse solicita FULL_BUILD.
         */
        if (kind == FULL_BUILD) {

            fullBuild(monitor);

        } else {

            /*
             * Revisar los cambios detectados
             * por Eclipse.
             */
            IResourceDelta delta =
                    getDelta(getProject());

            if (delta == null) {

                fullBuild(monitor);

            } else {

                incrementalBuild(
                        delta,
                        monitor);
            }
        }

        return null;
    }

    /**
     * Valida todos los archivos compatibles del proyecto.
     *
     * <p>El índice de definiciones externas se obtiene una única
     * vez antes de recorrer los recursos. De esta manera, una
     * implementación ubicada en un archivo puede reconocerse al
     * validar otro archivo que utilice la misma función.
     *
     * @param monitor monitor de progreso de Eclipse
     * @throws CoreException si falla el acceso a los recursos
     */
    private void fullBuild(
            IProgressMonitor monitor)
            throws CoreException {

        /*
         * Identificar implementaciones externas de C.
         *
         * No se consideran implementaciones:
         * - Prototipos terminados en punto y coma.
         * - Declaraciones extern sin cuerpo.
         * - Funciones static de otros archivos.
         */
        Set<String> definitions =
                UnsupportedElementAnalyzer
                        .collectProjectFunctionDefinitions(
                                getProject(),
                                null,
                                null);

        /*
         * Analizar los archivos del proyecto.
         *
         * Los diagnósticos siguen asociados
         * individualmente con cada recurso.
         */
        getProject().accept(
                new IResourceVisitor() {

                    @Override
                    public boolean visit(
                            IResource resource)
                            throws CoreException {

                        if (monitor != null
                                && monitor.isCanceled()) {

                            return false;
                        }

                        if (resource instanceof IFile file) {

                            validateFile(
                                    file,
                                    definitions);
                        }

                        return true;
                    }
                });
    }

    /**
     * Ejecuta una construcción incremental.
     *
     * Una modificación en C/H puede alterar
     * la compatibilidad de otros archivos.
     *
     * Ejemplo:
     *
     * Si controlador.c deja de implementar procesar(),
     * main.c debe actualizar su diagnóstico.
     *
     * Para cambios no relacionados con C/H se mantiene
     * el procesamiento incremental.
     *
     * @param delta cambios del proyecto
     * @param monitor monitor de Eclipse
     * @throws CoreException si falla la validación
     */
    private void incrementalBuild(
            IResourceDelta delta,
            IProgressMonitor monitor)
            throws CoreException {

        /*
         * affectsCProject:
         * Indica si cambió un archivo que puede afectar
         * la resolución de funciones del proyecto.
         */
        final boolean[] affectsCProject = {
                false
        };

        /*
         * Detectar cambios C o H.
         */
        delta.accept(
                resourceDelta -> {

                    if (resourceDelta.getResource()
                            instanceof IFile file
                            && isCOrHeader(file)) {

                        affectsCProject[0] = true;
                    }

                    return !affectsCProject[0];
                });

        /*
         * Una modificación C/H exige actualizar
         * los diagnósticos de otros archivos.
         *
         * No se trata de reconstruir el ELF.
         * Se ejecuta exclusivamente la validación SIWA.
         */
        if (affectsCProject[0]) {

            fullBuild(monitor);
            return;
        }

        /*
         * Para otros cambios, mantener el
         * procesamiento incremental original.
         */
        Set<String> definitions =
                UnsupportedElementAnalyzer
                        .collectProjectFunctionDefinitions(
                                getProject(),
                                null,
                                null);

        delta.accept(
                new IResourceDeltaVisitor() {

                    @Override
                    public boolean visit(
                            IResourceDelta resourceDelta)
                            throws CoreException {

                        if (monitor != null
                                && monitor.isCanceled()) {

                            return false;
                        }

                        IResource resource =
                                resourceDelta.getResource();

                        if (resource instanceof IFile file) {

                            switch (resourceDelta.getKind()) {

                                case IResourceDelta.ADDED:
                                case IResourceDelta.CHANGED:

                                    validateFile(
                                            file,
                                            definitions);

                                    break;

                                case IResourceDelta.REMOVED:

                                    /*
                                     * El archivo ya no existe.
                                     * Los marcadores de su recurso
                                     * los administra Eclipse.
                                     */
                                    break;

                                default:

                                    break;
                            }
                        }

                        return true;
                    }
                });
    }

    /**
     * Comprueba si un archivo puede afectar
     * el índice de funciones C del proyecto.
     *
     * @param file recurso Eclipse
     * @return {@code true} para archivos C o H
     */
    private static boolean isCOrHeader(
            IFile file) {

        String extension =
                file.getFileExtension();

        return extension != null
                && (extension.equalsIgnoreCase("c")
                || extension.equalsIgnoreCase("h"));
    }

    /**
     * Ejecuta los validadores SIWA para un archivo compatible.
     *
     * <p>Cada recurso conserva sus propios marcadores, por lo que
     * las ocurrencias detectadas mantienen su ubicación específica
     * dentro del código fuente aunque compartan información global
     * del proyecto.
     *
     * @param file archivo del proyecto que se desea validar
     * @param definitions definiciones externas compartidas
     * @throws CoreException si falla la validación
     */
    private void validateFile(
            IFile file,
            Set<String> definitions)
            throws CoreException {

        if (!isSupportedSourceFile(file)) {

            return;
        }

        /*
         * Eliminar únicamente los marcadores SIWA
         * anteriores de este archivo.
         */
        SiwaMarkerManager.clearMarkers(
                file);

        String sourceCode;

        try {

            sourceCode =
                    readFile(file);

        } catch (IOException exception) {

            throw new CoreException(
                    Status.error(
                            "No se pudo leer el archivo: "
                                    + file.getFullPath(),
                            exception));
        }

        /*
         * Compartir las implementaciones externas disponibles
         * durante la validación de compatibilidad.
         *
         * Las demás validaciones conservan sus procedimientos
         * y reglas correspondientes.
         */
        List<SiwaDiagnostic> diagnostics =
                SiwaValidator.validate(
                        sourceCode,
                        file.getFileExtension(),
                        file.getProject(),
                        definitions);

        /*
         * Crear un marcador por diagnóstico,
         * asociado al recurso y línea originales.
         */
        for (SiwaDiagnostic diagnostic : diagnostics) {

            SiwaMarkerManager.createMarker(
                    file,
                    diagnostic);
        }
    }

    /**
     * Comprueba si corresponde validar un archivo.
     *
     * Se conservan las extensiones anteriores:
     *
     * - C.
     * - H.
     * - Assembly S.
     *
     * @param file archivo Eclipse
     * @return {@code true} si requiere validación SIWA
     */
    private boolean isSupportedSourceFile(
            IFile file) {

        String extension =
                file.getFileExtension();

        if (extension == null) {

            return false;
        }

        return extension.equalsIgnoreCase("c")
                || extension.equalsIgnoreCase("h")
                || extension.equalsIgnoreCase("s");
    }

    /**
     * Lee el contenido de un archivo Eclipse
     * mediante UTF-8.
     *
     * No modifica el recurso ni sus contenidos.
     *
     * @param file archivo fuente
     * @return contenido del archivo
     * @throws CoreException error del recurso
     * @throws IOException error de lectura
     */
    private String readFile(
            IFile file)
            throws CoreException,
            IOException {

        try (
            InputStream input = file.getContents();

            BufferedReader reader =
                    new BufferedReader(
                            new InputStreamReader(
                                    input,
                                    StandardCharsets.UTF_8))
        ) {

            return reader.lines()
                    .collect(
                            Collectors.joining(
                                    System.lineSeparator()));
        }
    }

    /**
     * Elimina exclusivamente los marcadores SIWA
     * durante la limpieza del proyecto.
     *
     * No elimina marcadores CDT ni diagnósticos GCC.
     */
    @Override
    protected void clean(
            IProgressMonitor monitor)
            throws CoreException {

        getProject().deleteMarkers(
                SiwaMarkerManager.MARKER_ID,
                true,
                IResource.DEPTH_INFINITE);
    }
}