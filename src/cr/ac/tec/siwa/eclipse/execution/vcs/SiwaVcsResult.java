/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.vcs;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Representa un resultado arquitectónico normalizado importado desde el
 * entorno externo VCS/RTL.
 *
 * <p>Los campos que el flujo VCS todavía no puede producir pueden permanecer
 * en {@code null}. Los mapas de CSR y registros se copian y se exponen como
 * estructuras inmutables para evitar modificaciones posteriores.
 */
public final class SiwaVcsResult {

    private final String backend;

    private final String project;

    private final String executionId;

    private final String status;

    private final String stopReason;

    private final Long pc;

    private final Long lastInstruction;

    private final Long retiredInstructions;

    private final Long mtime;

    private final Boolean trapPending;

    private final Map<String, Long> csrs;

    private final Map<String, Long> registers;

    /**
     * Construye un resultado VCS normalizado con los valores arquitectónicos
     * disponibles.
     *
     * @param backend identificador del backend
     * @param project nombre del proyecto
     * @param executionId identificador de ejecución
     * @param status estado reportado por VCS
     * @param stopReason razón de parada
     * @param pc contador de programa o {@code null}
     * @param lastInstruction última instrucción o {@code null}
     * @param retiredInstructions instrucciones retiradas o {@code null}
     * @param mtime valor temporal reportado o {@code null}
     * @param trapPending estado de trampa pendiente o {@code null}
     * @param csrs CSR normalizados
     * @param registers registros normalizados
     */
    SiwaVcsResult(
            String backend,
            String project,
            String executionId,
            String status,
            String stopReason,
            Long pc,
            Long lastInstruction,
            Long retiredInstructions,
            Long mtime,
            Boolean trapPending,
            Map<String, Long> csrs,
            Map<String, Long> registers) {

        this.backend =
                backend;

        this.project =
                project;

        this.executionId =
                executionId;

        this.status =
                status;

        this.stopReason =
                stopReason;

        this.pc =
                pc;

        this.lastInstruction =
                lastInstruction;

        this.retiredInstructions =
                retiredInstructions;

        this.mtime =
                mtime;

        this.trapPending =
                trapPending;

        this.csrs =
                Collections.unmodifiableMap(
                        new LinkedHashMap<>(
                                csrs));

        this.registers =
                Collections.unmodifiableMap(
                        new LinkedHashMap<>(
                                registers));
    }

    /**
     * Obtiene el identificador del backend que produjo el resultado.
     *
     * @return identificador del backend
     */
    public String getBackend() {

        return backend;
    }

    /**
     * Obtiene el nombre del proyecto asociado con el resultado.
     *
     * @return nombre del proyecto
     */
    public String getProject() {

        return project;
    }

    /**
     * Obtiene el identificador de la ejecución VCS.
     *
     * @return identificador de ejecución
     */
    public String getExecutionId() {

        return executionId;
    }

    /**
     * Obtiene el estado textual importado.
     *
     * @return estado importado
     */
    public String getStatus() {

        return status;
    }

    /**
     * Obtiene la razón de parada importada.
     *
     * @return razón de parada
     */
    public String getStopReason() {

        return stopReason;
    }

    /**
     * Obtiene el PC arquitectónico capturado.
     *
     * @return PC o {@code null}
     */
    public Long getPc() {

        return pc;
    }

    /**
     * Obtiene la última instrucción reportada.
     *
     * @return instrucción o {@code null}
     */
    public Long getLastInstruction() {

        return lastInstruction;
    }

    /**
     * Obtiene la cantidad de instrucciones retiradas.
     *
     * @return cantidad o {@code null}
     */
    public Long getRetiredInstructions() {

        return retiredInstructions;
    }

    /**
     * Obtiene el valor de mtime reportado por VCS.
     *
     * @return valor o {@code null}
     */
    public Long getMtime() {

        return mtime;
    }

    /**
     * Indica si el resultado reporta una trampa pendiente.
     *
     * @return estado o {@code null}
     */
    public Boolean getTrapPending() {

        return trapPending;
    }

    /**
     * Obtiene el mapa inmutable de CSR disponibles.
     *
     * @return mapa de CSR
     */
    public Map<String, Long> getCsrs() {

        return csrs;
    }

    /**
     * Obtiene el mapa inmutable de registros disponibles.
     *
     * @return mapa de registros
     */
    public Map<String, Long> getRegisters() {

        return registers;
    }
}