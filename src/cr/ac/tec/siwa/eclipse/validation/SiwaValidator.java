/* Creado por: Jean Paul Dobrosky Espinoza */

/*
 * Proyecto: SIWA - complemento Eclipse.
 *
 * Responsabilidad:
 * Coordinar los validadores de código fuente y consolidar los diagnósticos.
 *
 * Validaciones integradas:
 * - Mapa de memoria.
 * - Registros CSR.
 * - Funciones y bibliotecas compatibles.
 * - Multiplicación, división y residuo.
 * - Instrucciones assembly.
 *
 * Las sobrecargas validate conservan la API para consumidores sin
 * proyecto, con contexto de proyecto o con definiciones compartidas.
 */

package cr.ac.tec.siwa.eclipse.validation;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IProject;

import cr.ac.tec.siwa.eclipse.assembly.SiwaAssemblyValidator;

/**
 * Coordina las validaciones de código fuente SIWA.
 * Recopila diagnósticos sin compilar objetos ni enlazar archivos ELF.
 */
public final class SiwaValidator {

    /** Constructor privado de clase utilitaria. */
    private SiwaValidator() {
        // Clase utilitaria.
    }

    /**
     * Valida código fuente sin contexto de proyecto.
     *
     * @param sourceCode código fuente.
     * @param fileExtension extensión del archivo.
     * @return lista de diagnósticos SIWA.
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
     * La firma permanece disponible para los consumidores existentes.
     *
     * @param sourceCode código fuente.
     * @param fileExtension extensión del archivo.
     * @param project proyecto Eclipse.
     * @return lista de diagnósticos SIWA.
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
     * Valida una unidad fuente utilizando las definiciones compartidas.
     * Permite identificar funciones implementadas en otros archivos C.
     *
     * @param sourceCode código fuente.
     * @param fileExtension extensión del archivo.
     * @param project proyecto Eclipse.
     * @param projectDefinitions nombres de funciones externas implementadas
     *        en el proyecto; {@code null} mantiene el comportamiento anterior.
     * @return lista completa de diagnósticos SIWA.
     */
    public static List<SiwaDiagnostic> validate(
            String sourceCode,
            String fileExtension,
            IProject project,
            Set<String> projectDefinitions) {

        // Acumula los diagnósticos de todas las reglas aplicadas al archivo.
        List<SiwaDiagnostic> diagnostics =
                new ArrayList<>();

        /* Verifica las restricciones del mapa de memoria. */
        diagnostics.addAll(
                MemoryValidator.validate(
                        sourceCode));

        /* Comprueba accesos a registros de control y estado. */
        diagnostics.addAll(
                CSRValidator.validate(
                        sourceCode));

        /* Comprueba funciones y bibliotecas considerando definiciones compartidas. */
        diagnostics.addAll(
                UnsupportedElementValidator.validate(
                        sourceCode,
                        fileExtension,
                        project,
                        projectDefinitions));

        /* Comprueba las operaciones aritméticas implementadas por software. */
        diagnostics.addAll(
                SoftwareArithmeticValidator.validate(
                        sourceCode,
                        fileExtension));

        /* Comprueba la compatibilidad de instrucciones assembly. */
        diagnostics.addAll(
                SiwaAssemblyValidator.validate(
                        sourceCode,
                        fileExtension));

        return diagnostics;
    }
}