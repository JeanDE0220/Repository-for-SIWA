/* Created by: Jean Paul Dobrosky Espinoza */

/*
 * Proyecto: SIWA - complemento Eclipse.
 * Objetivo: OE3 - compatibilidad multifichero.
 *
 * Responsabilidad:
 * Coordinar los validadores de código fuente SIWA.
 *
 * Validaciones conservadas:
 * - Mapa de memoria.
 * - Registros CSR.
 * - Funciones y bibliotecas compatibles.
 * - Multiplicación, división y residuo.
 * - Instrucciones assembly.
 *
 * Importancia de los métodos:
 *
 * validate(sourceCode, fileExtension):
 *   Conserva la API para consumidores sin proyecto.
 *
 * validate(sourceCode, fileExtension, project):
 *   Conserva la API de validación por proyecto.
 *
 * validate(sourceCode, fileExtension, project, projectDefinitions):
 *   Comparte las definiciones externas de todos los archivos C,
 *   sin tener que reconstruir esa información para cada archivo.
 */

package cr.ac.tec.siwa.eclipse.validation;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IProject;

import cr.ac.tec.siwa.eclipse.assembly.SiwaAssemblyValidator;

/**
 * Coordinador principal de las validaciones de código fuente SIWA.
 *
 * Esta clase no construye objetos ni enlaza archivos ELF.
 * Su responsabilidad es recopilar diagnósticos del código fuente.
 */
public final class SiwaValidator {

    /**
     * Constructor privado.
     *
     * No se requieren instancias de esta clase.
     */
    private SiwaValidator() {
        // Clase utilitaria.
    }

    /**
     * Valida código fuente sin contexto de proyecto.
     *
     * Se conserva para mantener los consumidores originales.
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
     * Valida código fuente utilizando el proyecto Eclipse.
     *
     * Esta firma se conserva para mantener compatibilidad
     * con las etapas anteriores del plugin.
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
     * Valida una unidad fuente utilizando un índice compartido.
     *
     * OE3:
     * Las definiciones externas identificadas en los archivos
     * .c del proyecto se proporcionan al analizador.
     *
     * Esto permite distinguir entre:
     *
     * 1. Funciones implementadas en el proyecto.
     * 2. Funciones con prototipo pero sin implementación.
     * 3. Funciones no declaradas.
     * 4. Funciones registradas como compatibles.
     *
     * @param sourceCode código fuente
     * @param fileExtension extensión del archivo
     * @param project proyecto Eclipse
     * @param projectDefinitions nombres de funciones externas
     *        implementadas en archivos C del proyecto;
     *        null conserva el comportamiento de la API anterior
     * @return lista completa de diagnósticos SIWA
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode,
            String fileExtension,
            IProject project,
            Set<String> projectDefinitions) {

        /*
         * diagnostics:
         * Acumula todos los diagnósticos correspondientes
         * al archivo analizado.
         */
        List<SiwaDiagnostic> diagnostics =
                new ArrayList<>();

        /*
         * 1. Validación del mapa de memoria.
         *
         * Se conserva la implementación corregida de OE1.
         */
        diagnostics.addAll(
                MemoryValidator.validate(
                        sourceCode));

        /*
         * 2. Validación de registros CSR.
         *
         * No se modifican las reglas de la arquitectura.
         */
        diagnostics.addAll(
                CSRValidator.validate(
                        sourceCode));

        /*
         * 3. Validación de compatibilidad.
         *
         * OE3:
         * Se incorpora el índice compartido de definiciones.
         *
         * El registro de compatibilidad sigue siendo diferente
         * de la existencia de una implementación enlazable.
         */
        diagnostics.addAll(
                UnsupportedElementValidator.validate(
                        sourceCode,
                        fileExtension,
                        project,
                        projectDefinitions));

        /*
         * 4. Validación de aritmética software.
         *
         * Se mantienen las advertencias informativas para:
         *
         * - Multiplicación.
         * - División.
         * - Residuo.
         *
         * Estas operaciones son válidas en C, aunque la
         * arquitectura SIWA no implemente la extensión RV32M.
         */
        diagnostics.addAll(
                SoftwareArithmeticValidator.validate(
                        sourceCode,
                        fileExtension));

        /*
         * 5. Validación de assembly.
         *
         * Las instrucciones hardware incompatibles
         * continúan siendo rechazadas.
         */
        diagnostics.addAll(
                SiwaAssemblyValidator.validate(
                        sourceCode,
                        fileExtension));

        return diagnostics;
    }
}