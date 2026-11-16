/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution;

/**
 * Identifica los tipos de artefactos ejecutables asociados con una
 * construcción SIWA.
 *
 * <p>El archivo ELF constituye siempre el artefacto autoritativo. Los
 * demás elementos representan formatos derivados o metadatos producidos
 * a partir de la misma construcción.
 */
public enum SiwaArtifactKind {

    /**
     * Ejecutable ELF autoritativo utilizado como fuente principal de
     * información arquitectónica y de depuración.
     */
    ELF,

    /**
     * Imagen binaria plana derivada del archivo ELF.
     */
    BIN,

    /**
     * Representación hexadecimal opcional del ejecutable.
     *
     * <p>El formato concreto debe describirse mediante
     * {@link SiwaHexFormat}.
     */
    HEX,

    /**
     * Mapa generado por el enlazador GNU.
     */
    MAP,

    /**
     * Listado de código fuente y desensamblado generado mediante
     * {@code objdump}.
     */
    LISTING,

    /**
     * Metadatos legibles por máquina que describen el conjunto de
     * artefactos ejecutables.
     */
    MANIFEST
}