/* Created by: Jean Paul Dobrosky Espinoza */

/*
 * Proyecto: SIWA - complemento Eclipse.
 *
 * Correcciones:
 * OE1-H04: compatibilidad frente a disponibilidad real.
 * OE3: compatibilidad de proyectos multifichero.
 *
 * Responsabilidad:
 * Convertir funciones y bibliotecas no registradas
 * en diagnósticos SIWA.
 *
 * Consideraciones:
 *
 * 1. La compatibilidad puede provenir del perfil base.
 * 2. Puede provenir de registros específicos del proyecto.
 * 3. El registro no instala cabeceras.
 * 4. El registro no crea implementaciones.
 * 5. GCC comprueba declaraciones y compilación.
 * 6. El linker comprueba símbolos y referencias.
 *
 * Variables importantes:
 *
 * diagnostics:
 *   Acumula advertencias asociadas al archivo.
 *
 * projectDefinitions:
 *   Contiene nombres de funciones con definición externa
 *   dentro de los archivos C del proyecto.
 *
 * elements:
 *   Elementos que el analizador determinó que todavía
 *   no están registrados como compatibles.
 */

package cr.ac.tec.siwa.eclipse.validation;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IProject;

/**
 * Genera diagnósticos para funciones y bibliotecas
 * que no están registradas como compatibles con SIWA.
 *
 * La clase no sustituye la compilación ni el enlace.
 * Todos los diagnósticos emitidos conservan su
 * severidad WARNING.
 */
public final class UnsupportedElementValidator {

    /**
     * Constructor privado.
     */
    private UnsupportedElementValidator() {
        // Clase utilitaria.
    }

    /**
     * Conserva el método utilizado por consumidores
     * que no proporcionan contexto de proyecto.
     *
     * @param sourceCode código fuente
     * @param fileExtension extensión del archivo
     * @return diagnósticos SIWA
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode,
            String fileExtension) {

        return validate(
                sourceCode,
                fileExtension,
                null,
                null);
    }

    /**
     * Conserva la validación con contexto de proyecto.
     *
     * @param sourceCode código fuente
     * @param fileExtension extensión del archivo
     * @param project proyecto Eclipse
     * @return diagnósticos SIWA
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode,
            String fileExtension,
            IProject project) {

        return validate(
                sourceCode,
                fileExtension,
                project,
                null);
    }

    /**
     * OE3: valida la compatibilidad reutilizando las definiciones
     * externas que el builder obtuvo del proyecto.
     *
     * No se considera que un prototipo sea automáticamente
     * una implementación.
     *
     * @param sourceCode contenido C
     * @param fileExtension extensión del archivo
     * @param project proyecto Eclipse
     * @param projectDefinitions funciones externas implementadas;
     *        null indica que se debe utilizar la API anterior
     * @return advertencias de compatibilidad del archivo
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode,
            String fileExtension,
            IProject project,
            Set<String> projectDefinitions) {

        List<SiwaDiagnostic> diagnostics =
                new ArrayList<>();

        /*
         * Las reglas de compatibilidad se aplican
         * solamente a archivos C y H.
         */
        if (!isCFile(fileExtension)) {

            return diagnostics;
        }

        /*
         * Mantener el comportamiento de los consumidores
         * antiguos cuando no proporcionan un índice.
         *
         * En el flujo nuevo, el builder comparte
         * las definiciones externas entre archivos.
         */
        List<SiwaUnsupportedElement> elements;

        if (projectDefinitions == null) {

            elements =
                    UnsupportedElementAnalyzer.analyze(
                            sourceCode,
                            project);

        } else {

            elements =
                    UnsupportedElementAnalyzer.analyze(
                            sourceCode,
                            project,
                            projectDefinitions);
        }

        /*
         * Transformar los elementos detectados
         * en advertencias SIWA.
         */
        for (SiwaUnsupportedElement element : elements) {

            String message;

            switch (element.type()) {

                case LIBRARY:

                    /*
                     * Una biblioteca no registrada produce WARNING.
                     *
                     * Registrarla como compatible no hace que
                     * GCC encuentre automáticamente su cabecera.
                     */
                    message =
                            "SIWA: la cabecera local '"
                            + element.name()
                            + "' no está registrada como compatible. "
                            + "El registro SIWA no garantiza que GCC RISC-V "
                            + "encuentre la cabecera ni que exista código enlazable.";

                    break;

                case FUNCTION:

                    /*
                     * Una función no registrada produce WARNING.
                     *
                     * El registro no sustituye una declaración
                     * ni una implementación real.
                     */
                    message =
                            "SIWA: la función '"
                            + element.name()
                            + "' no está registrada como compatible. "
                            + "Registrarla no proporciona una declaración ni "
                            + "una implementación: GCC y el enlazador son "
                            + "los que verifican la disponibilidad real.";

                    break;

                default:

                    continue;
            }

            /*
             * Conservar la severidad original.
             *
             * Los errores reales de compilación y enlace
             * no se ocultan ni se transforman.
             */
            diagnostics.add(
                    new SiwaDiagnostic(
                            SiwaDiagnosticType.WARNING,
                            message,
                            element.line()));
        }

        return diagnostics;
    }

    /**
     * Determina si el archivo puede contener
     * funciones y bibliotecas C.
     *
     * @param extension extensión del archivo
     * @return true para C y H
     */
    private static boolean isCFile(
            String extension) {

        if (extension == null) {

            return false;
        }

        return extension.equalsIgnoreCase("c")
                || extension.equalsIgnoreCase("h");
    }
}