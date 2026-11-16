/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import java.io.IOException;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import java.util.List;
import java.util.Map;

import java.util.stream.Collectors;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;

import org.eclipse.core.runtime.jobs.Job;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;

import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

import org.eclipse.ui.console.MessageConsole;
import org.eclipse.ui.console.MessageConsoleStream;

import org.eclipse.ui.handlers.HandlerUtil;

import cr.ac.tec.siwa.eclipse.breakpoints
        .SiwaBreakpointDwarfResolver;

import cr.ac.tec.siwa.eclipse.breakpoints
        .SiwaBreakpointDwarfResolver.BreakpointResolution;

import cr.ac.tec.siwa.eclipse.breakpoints
        .SiwaBreakpointDwarfResolver.ProjectResolutionResult;

import cr.ac.tec.siwa.eclipse.core
        .SiwaProjectService;

import cr.ac.tec.siwa.eclipse.execution
        .SiwaExecutableArtifacts;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaBareMetalRuntimeGenerator.RuntimeFiles;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaDwarfLineMapper;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaDwarfProjectMapper;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaDwarfProjectMapper.ProjectMappingResult;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaDwarfProjectMapper.ProjectSourceMapping;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaElfInstructionValidator;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaElfInstructionValidator.UnsupportedInstruction;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaElfInstructionValidator.ValidationResult;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaElfMemoryValidator;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaElfMemoryValidator.MemoryIssue;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaExecutableArtifactGenerator;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaExecutableArtifactGenerator.ArtifactGenerationResult;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaExecutableArtifactGenerator.ToolGenerationResult;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaGccConsole;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaGccExecutor;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaGccExecutor.ProjectElfBuildResult;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaGccExecutor.StartupBuildResult;

/**
 * Genera y valida un ELF bare-metal completo para SIWA.
 *
 * <p>El flujo construye los objetos de usuario, el runtime generado,
 * {@code startup.o}, {@code linker.ld}, {@code program.elf} y
 * {@code program.map}.
 *
 * <p>Después del enlace se valida que las instrucciones del ELF sean
 * compatibles con el perfil de instrucciones de SIWA y que su distribución
 * real de memoria corresponda con la arquitectura configurada.
 *
 * <p>La información DWARF del ELF se utiliza para relacionar líneas de código
 * fuente C con direcciones de PC ejecutables y para resolver los breakpoints
 * lógicos persistentes contra el ELF actual.
 *
 * <p>También se generan artefactos ejecutables independientes del backend:
 * {@code program.bin}, {@code program.lst}, {@code program.map} y
 * {@code manifest.json}. {@code program.elf} permanece como el artefacto
 * ejecutable autoritativo.
 *
 * <p>El archivo hexadecimal específico para VCS no se genera mientras su
 * representación no forme parte del contrato confirmado del backend VCS.
 *
 * <p>La resolución de breakpoints proporciona correspondencia entre una
 * ubicación fuente y una dirección de PC del ELF. No implementa por sí misma
 * una capacidad de detención de hardware.
 */
public final class BuildSiwaElfHandler
        extends AbstractHandler {

    /**
     * Formato utilizado para registrar las marcas temporales de inicio
     * y finalización en la consola de construcción SIWA.
     */
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern(
                    "yyyy-MM-dd HH:mm:ss");

    /**
     * Ejecuta la construcción completa del ELF SIWA para el proyecto
     * seleccionado.
     *
     * <p>La operación se realiza mediante un {@link Job} de Eclipse para no
     * bloquear la interfaz gráfica durante las invocaciones de GCC y las
     * validaciones posteriores al enlace.
     *
     * @param event evento asociado con el comando de Eclipse
     * @return siempre {@code null}
     * @throws ExecutionException si no puede inspeccionarse el proyecto
     */
    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        /*
         * Proyecto seleccionado en el entorno de Eclipse.
         */
        IProject project =
                resolveSelectedProject(
                        event);

        /*
         * Shell activo utilizado para mostrar mensajes al usuario.
         */
        Shell shell =
                HandlerUtil.getActiveShell(
                        event);

        if (project == null) {

            MessageDialog.openWarning(
                    shell,
                    "Construcción ELF SIWA",
                    "Seleccione primero un proyecto SIWA.");

            return null;
        }

        try {

            /*
             * El proyecto debe tener habilitado el soporte SIWA antes
             * de iniciar cualquier operación de construcción.
             */
            if (!SiwaProjectService
                    .isSiwaProject(
                            project)) {

                MessageDialog.openWarning(
                        shell,
                        "Construcción ELF SIWA",
                        "El soporte SIWA no está habilitado "
                                + "para este proyecto.");

                return null;
            }

        } catch (CoreException exception) {

            throw new ExecutionException(
                    "No fue posible inspeccionar "
                            + "el proyecto seleccionado.",
                    exception);
        }

        /*
         * Consola compartida utilizada por las operaciones GCC de SIWA.
         */
        MessageConsole console =
                SiwaGccConsole
                        .prepareForRun();

        /*
         * Flujo de salida correspondiente a esta ejecución.
         */
        MessageConsoleStream stream =
                console
                        .newMessageStream();

        writeHeader(
                stream,
                project);

        /*
         * La construcción se ejecuta en segundo plano para mantener
         * receptiva la interfaz de Eclipse.
         */
        Job job =
                new Job(
                        "Construcción ELF SIWA - "
                                + project.getName()) {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        if (monitor.isCanceled()) {

                            writeLine(
                                    stream,
                                    "");

                            writeLine(
                                    stream,
                                    "[CANCELADO] Construcción ELF cancelada.");

                            closeStream(
                                    stream);

                            return Status.CANCEL_STATUS;
                        }

                        try {

                            // =============================================
                            // INVALIDACIÓN DE LA RESOLUCIÓN DEL ELF ANTERIOR
                            // =============================================

                            /*
                             * Las direcciones PC almacenadas en los markers
                             * pertenecen a un ELF concreto.
                             *
                             * Antes de generar un nuevo ELF se invalidan para
                             * evitar presentar direcciones pertenecientes a
                             * una construcción anterior como si fueran actuales.
                             */
                            SiwaBreakpointDwarfResolver
                                    .invalidate(
                                            project,
                                            "Esperando una nueva "
                                                    + "construcción ELF SIWA "
                                                    + "válida.");

                            // =============================================
                            // GENERACIÓN DEL ELF
                            // =============================================

                            /*
                             * Resultado principal de la construcción:
                             * objetos, startup, enlace, ELF y mapa.
                             */
                            ProjectElfBuildResult result =
                                    SiwaGccExecutor
                                            .buildElf(
                                                    project);

                            // =============================================
                            // ARTEFACTOS DERIVADOS DEL ELF
                            // =============================================

                            /*
                             * Resultado de generar los artefactos ejecutables
                             * derivados del ELF autoritativo.
                             */
                            ArtifactGenerationResult artifactGeneration =
                                    null;

                            /*
                             * Los artefactos derivados solo pueden generarse
                             * a partir de un ELF construido correctamente.
                             */
                            if (result.success()
                                    && result.runtimeFiles() != null
                                    && result
                                            .runtimeFiles()
                                            .elfFile() != null) {

                                artifactGeneration =
                                        SiwaExecutableArtifactGenerator
                                                .generate(
                                                        project.getName(),
                                                        result.compiler(),
                                                        result
                                                                .runtimeFiles()
                                                                .elfFile(),
                                                        result
                                                                .runtimeFiles()
                                                                .mapFile());

                                /*
                                 * program.bin, program.lst y manifest.json se
                                 * generan directamente en el sistema de archivos.
                                 * Se actualizan los recursos del proyecto para
                                 * que Eclipse refleje los archivos creados.
                                 */
                                project.refreshLocal(
                                        IResource.DEPTH_INFINITE,
                                        null);
                            }

                            // =============================================
                            // VALIDACIÓN DE INSTRUCCIONES
                            // =============================================

                            /*
                             * Resultado de validar las instrucciones presentes
                             * en el ELF contra el perfil admitido por SIWA.
                             */
                            ValidationResult instructionValidation =
                                    null;

                            // =============================================
                            // VALIDACIÓN DEL MAPA DE MEMORIA
                            // =============================================

                            /*
                             * Resultado de validar la distribución real de
                             * secciones y símbolos del ELF.
                             */
                            SiwaElfMemoryValidator.ValidationResult
                                    memoryValidation =
                                            null;

                            // =============================================
                            // MAPEO DWARF FUENTE -> PC
                            // =============================================

                            /*
                             * Correspondencia entre líneas fuente del proyecto
                             * y direcciones ejecutables del ELF.
                             */
                            ProjectMappingResult dwarfMapping =
                                    null;

                            // =============================================
                            // RESOLUCIÓN BREAKPOINT -> PC
                            // =============================================

                            /*
                             * Resultado de resolver los breakpoints lógicos
                             * persistentes utilizando el mapeo DWARF actual.
                             */
                            ProjectResolutionResult breakpointResolution =
                                    null;

                            /*
                             * Las validaciones posteriores al enlace solo son
                             * posibles cuando existe un ELF válido.
                             */
                            if (result.success()
                                    && result.runtimeFiles() != null
                                    && result
                                            .runtimeFiles()
                                            .elfFile() != null) {

                                /*
                                 * Validar las instrucciones reales contenidas
                                 * en el ejecutable final.
                                 */
                                instructionValidation =
                                        SiwaElfInstructionValidator
                                                .validate(
                                                        result.compiler(),
                                                        result
                                                                .runtimeFiles()
                                                                .elfFile());

                                /*
                                 * Validar el uso real de las regiones de memoria
                                 * definido por secciones y símbolos del ELF.
                                 */
                                memoryValidation =
                                        SiwaElfMemoryValidator
                                                .validate(
                                                        result.compiler(),
                                                        result
                                                                .runtimeFiles()
                                                                .elfFile());

                                /*
                                 * Obtener el mapeo DWARF entre líneas fuente
                                 * y direcciones de PC.
                                 */
                                dwarfMapping =
                                        SiwaDwarfProjectMapper
                                                .map(
                                                        project,
                                                        result.compiler(),
                                                        result
                                                                .runtimeFiles()
                                                                .elfFile());

                                /*
                                 * Los breakpoints solo pueden resolverse cuando
                                 * el mapeo DWARF fue obtenido correctamente.
                                 */
                                if (dwarfMapping != null
                                        && dwarfMapping.success()) {

                                    breakpointResolution =
                                            SiwaBreakpointDwarfResolver
                                                    .resolve(
                                                            project,
                                                            dwarfMapping,
                                                            result
                                                                    .runtimeFiles()
                                                                    .elfFile());
                                }
                            }

                            /*
                             * Presentar en la consola el resultado de la
                             * construcción, los artefactos generados y las
                             * validaciones posteriores al enlace.
                             */
                            writeResult(
                                    stream,
                                    result,
                                    artifactGeneration,
                                    instructionValidation,
                                    memoryValidation,
                                    dwarfMapping,
                                    breakpointResolution);

                            /*
                             * Un resultado FAILED producido por una validación
                             * del programa es un resultado normal del análisis
                             * SIWA y no constituye un fallo interno del Job.
                             */
                            return Status.OK_STATUS;

                        } catch (InterruptedException exception) {

                            Thread.currentThread()
                                    .interrupt();

                            writeLine(
                                    stream,
                                    "");

                            writeLine(
                                    stream,
                                    "[CANCELADO] Construcción ELF interrumpida.");

                            return Status.CANCEL_STATUS;

                        } catch (CoreException exception) {

                            /*
                             * Mensaje legible que se mostrará tanto en consola
                             * como mediante diálogo.
                             */
                            String message =
                                    safeMessage(
                                            exception);

                            writeLine(
                                    stream,
                                    "");

                            writeLine(
                                    stream,
                                    "[ERROR SIWA] "
                                            + message);

                            showFatalError(
                                    shell,
                                    message);

                            return Status.error(
                                    "La construcción ELF SIWA falló.",
                                    exception);

                        } catch (RuntimeException exception) {

                            /*
                             * Manejo de fallos inesperados del flujo interno.
                             */
                            String message =
                                    safeMessage(
                                            exception);

                            writeLine(
                                    stream,
                                    "");

                            writeLine(
                                    stream,
                                    "[ERROR SIWA] "
                                            + message);

                            showFatalError(
                                    shell,
                                    message);

                            return Status.error(
                                    "Fallo inesperado durante "
                                            + "la construcción ELF SIWA.",
                                    exception);

                        } finally {

                            closeStream(
                                    stream);
                        }
                    }
                };

        /*
         * Mostrar el Job en la interfaz de progreso de Eclipse.
         */
        job.setUser(
                true);

        job.schedule();

        return null;
    }

    // =========================================================
    // PROYECTO
    // =========================================================

    /**
     * Resuelve el proyecto Eclipse asociado con la selección actual.
     *
     * @param event evento de ejecución
     * @return proyecto seleccionado o {@code null}
     */
    private IProject resolveSelectedProject(
            ExecutionEvent event) {

        if (!(HandlerUtil
                .getCurrentSelection(
                        event)
                instanceof IStructuredSelection selection)) {

            return null;
        }

        /*
         * Primer elemento seleccionado en Project Explorer.
         */
        Object selected =
                selection.getFirstElement();

        if (selected
                instanceof IProject project) {

            return project;
        }

        if (selected
                instanceof IResource resource) {

            return resource.getProject();
        }

        return null;
    }

    // =========================================================
    // ENCABEZADO
    // =========================================================

    /**
     * Escribe el encabezado de la construcción en la consola SIWA GCC.
     *
     * @param stream flujo de consola
     * @param project proyecto que se construirá
     */
    private void writeHeader(
            MessageConsoleStream stream,
            IProject project) {

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "CONSTRUCCIÓN ELF SIWA");

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "Proyecto: "
                        + project.getName());

        writeLine(
                stream,
                "Inicio: "
                        + LocalDateTime
                                .now()
                                .format(
                                        TIME_FORMAT));

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Generando ELF bare-metal para SIWA...");

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "ISA, ABI, artefactos ejecutables, mapa de memoria, "
                        + "DWARF y breakpoints lógicos procesados "
                        + "mediante el flujo SIWA.");

        writeLine(
                stream,
                "");
    }

    // =========================================================
    // RESULTADO GENERAL
    // =========================================================

    /**
     * Presenta el resultado completo del flujo de construcción y análisis.
     *
     * @param stream consola de salida
     * @param result resultado del enlace ELF
     * @param artifactGeneration generación de artefactos derivados
     * @param instructionValidation validación de instrucciones
     * @param memoryValidation validación del mapa de memoria
     * @param dwarfMapping mapeo fuente-PC
     * @param breakpointResolution resolución de breakpoints lógicos
     */
    private void writeResult(
            MessageConsoleStream stream,
            ProjectElfBuildResult result,
            ArtifactGenerationResult artifactGeneration,
            ValidationResult instructionValidation,
            SiwaElfMemoryValidator.ValidationResult memoryValidation,
            ProjectMappingResult dwarfMapping,
            ProjectResolutionResult breakpointResolution) {

        // -----------------------------------------------------
        // TOOLCHAIN
        // -----------------------------------------------------

        writeLine(
                stream,
                "------------------------------------------------------------");

        writeLine(
                stream,
                "TOOLCHAIN");

        writeLine(
                stream,
                "------------------------------------------------------------");

        writeLine(
                stream,
                "Compilador: "
                        + (result.compiler() == null
                                ? "no disponible"
                                : result.compiler()));

        /*
         * Cuando GCC no pudo ejecutarse, las fases posteriores se muestran
         * igualmente para dejar explícito que no fueron ejecutadas.
         */
        if (!result.executed()) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "[NO EJECUTADO] "
                            + result.message());

            writeExecutableArtifacts(
                    stream,
                    artifactGeneration);

            writeInstructionValidation(
                    stream,
                    instructionValidation);

            writeMemoryValidation(
                    stream,
                    memoryValidation);

            writeDwarfMapping(
                    stream,
                    dwarfMapping);

            writeBreakpointResolution(
                    stream,
                    breakpointResolution);

            writeSummary(
                    stream,
                    result,
                    artifactGeneration,
                    instructionValidation,
                    memoryValidation,
                    dwarfMapping,
                    breakpointResolution);

            return;
        }

        /*
         * Archivos generados para el runtime bare-metal.
         */
        RuntimeFiles runtime =
                result.runtimeFiles();

        // -----------------------------------------------------
        // RUNTIME GENERADO
        // -----------------------------------------------------

        if (runtime != null) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "------------------------------------------------------------");

            writeLine(
                    stream,
                    "RUNTIME GENERADO");

            writeLine(
                    stream,
                    "------------------------------------------------------------");

            writeLine(
                    stream,
                    "Startup:");

            writeLine(
                    stream,
                    "  "
                            + runtime.startupSource());

            writeLine(
                    stream,
                    "Linker script:");

            writeLine(
                    stream,
                    "  "
                            + runtime.linkerScript());

            writeLine(
                    stream,
                    "Reserva de stack:");

            writeLine(
                    stream,
                    "  "
                            + runtime.stackSizeBytes()
                            + " bytes");
        }

        // -----------------------------------------------------
        // OBJETO DE STARTUP
        // -----------------------------------------------------

        /*
         * Resultado específico de compilar startup.S.
         */
        StartupBuildResult startup =
                result.startupBuild();

        if (startup != null) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "------------------------------------------------------------");

            writeLine(
                    stream,
                    "OBJETO DE STARTUP");

            writeLine(
                    stream,
                    "------------------------------------------------------------");

            writeLine(
                    stream,
                    startup.success()
                            ? "Resultado: SUCCESS"
                            : "Resultado: ERROR");

            writeLine(
                    stream,
                    "Código de salida: "
                            + startup.exitCode());

            writeLine(
                    stream,
                    "Objeto:");

            writeLine(
                    stream,
                    "  "
                            + startup.objectFile());

            writeLine(
                    stream,
                    "Comando:");

            writeLine(
                    stream,
                    "  "
                            + formatCommand(
                                    startup.command()));

            writeLine(
                    stream,
                    "Salida:");

            writeIndentedOutput(
                    stream,
                    startup.output());
        }

        // -----------------------------------------------------
        // ENLAZADO
        // -----------------------------------------------------

        if (result.linkCommand() != null
                && !result.linkCommand().isEmpty()) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "------------------------------------------------------------");

            writeLine(
                    stream,
                    "ENLAZADO");

            writeLine(
                    stream,
                    "------------------------------------------------------------");

            writeLine(
                    stream,
                    result.success()
                            ? "Resultado: SUCCESS"
                            : "Resultado: ERROR");

            writeLine(
                    stream,
                    "Código de salida: "
                            + result.linkExitCode());

            writeLine(
                    stream,
                    "Comando:");

            writeLine(
                    stream,
                    "  "
                            + formatCommand(
                                    result.linkCommand()));

            writeLine(
                    stream,
                    "Salida:");

            writeIndentedOutput(
                    stream,
                    result.linkOutput());

            if (runtime != null) {

                writeLine(
                        stream,
                        "ELF:");

                writeLine(
                        stream,
                        "  "
                                + runtime.elfFile());

                writeLine(
                        stream,
                        "Mapa:");

                writeLine(
                        stream,
                        "  "
                                + runtime.mapFile());
            }
        }

        // -----------------------------------------------------
        // ARTEFACTOS EJECUTABLES
        // -----------------------------------------------------

        writeExecutableArtifacts(
                stream,
                artifactGeneration);

        // -----------------------------------------------------
        // VALIDACIÓN DE INSTRUCCIONES
        // -----------------------------------------------------

        writeInstructionValidation(
                stream,
                instructionValidation);

        // -----------------------------------------------------
        // VALIDACIÓN DEL MAPA DE MEMORIA
        // -----------------------------------------------------

        writeMemoryValidation(
                stream,
                memoryValidation);

        // -----------------------------------------------------
        // MAPEO DWARF
        // -----------------------------------------------------

        writeDwarfMapping(
                stream,
                dwarfMapping);

        // -----------------------------------------------------
        // RESOLUCIÓN DE BREAKPOINTS
        // -----------------------------------------------------

        writeBreakpointResolution(
                stream,
                breakpointResolution);

        // -----------------------------------------------------
        // RESUMEN FINAL
        // -----------------------------------------------------

        writeSummary(
                stream,
                result,
                artifactGeneration,
                instructionValidation,
                memoryValidation,
                dwarfMapping,
                breakpointResolution);
    }

    // =========================================================
    // ARTEFACTOS EJECUTABLES
    // =========================================================

    /**
     * Escribe el resultado de la generación de artefactos derivados.
     *
     * @param stream consola de salida
     * @param result resultado de generación de artefactos
     */
    private void writeExecutableArtifacts(
            MessageConsoleStream stream,
            ArtifactGenerationResult result) {

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "------------------------------------------------------------");

        writeLine(
                stream,
                "ARTEFACTOS EJECUTABLES SIWA");

        writeLine(
                stream,
                "------------------------------------------------------------");

        if (result == null) {

            writeLine(
                    stream,
                    "Resultado: NO EJECUTADO");

            writeLine(
                    stream,
                    "Los artefactos derivados no se generaron "
                            + "porque no existe un ELF válido.");

            return;
        }

        if (!result.executed()) {

            writeLine(
                    stream,
                    "Resultado: NO EJECUTADO");

            writeLine(
                    stream,
                    "Mensaje: "
                            + result.message());

            return;
        }

        writeLine(
                stream,
                "Resultado: "
                        + (result.success()
                                ? "SUCCESS"
                                : "FAILED"));

        writeLine(
                stream,
                "");

        writeArtifactToolResult(
                stream,
                "BINARIO PLANO",
                result.binaryResult());

        writeLine(
                stream,
                "");

        writeArtifactToolResult(
                stream,
                "LISTADO / DISASSEMBLY",
                result.listingResult());

        /*
         * Representación central de los artefactos producidos.
         */
        SiwaExecutableArtifacts artifacts =
                result.artifacts();

        if (artifacts != null) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "ARCHIVOS:");

            writeLine(
                    stream,
                    "  ELF autoritativo:");

            writeLine(
                    stream,
                    "    "
                            + artifacts.getElfFile());

            writeLine(
                    stream,
                    "  BIN:");

            writeLine(
                    stream,
                    "    "
                            + (artifacts.hasBinFile()
                                    ? artifacts.getBinFile()
                                    : "<no generado>"));

            writeLine(
                    stream,
                    "  MAP:");

            writeLine(
                    stream,
                    "    "
                            + (artifacts.hasMapFile()
                                    ? artifacts.getMapFile()
                                    : "<no disponible>"));

            writeLine(
                    stream,
                    "  LST:");

            writeLine(
                    stream,
                    "    "
                            + (artifacts.hasListingFile()
                                    ? artifacts.getListingFile()
                                    : "<no generado>"));

            writeLine(
                    stream,
                    "  Manifest:");

            writeLine(
                    stream,
                    "    "
                            + (artifacts.hasManifestFile()
                                    ? artifacts.getManifestFile()
                                    : "<no generado>"));

            writeLine(
                    stream,
                    "  HEX:");

            writeLine(
                    stream,
                    "    NO GENERADO");

            writeLine(
                    stream,
                    "    Formato VCS SIWA pendiente "
                            + "de confirmación.");
        }

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Mensaje: "
                        + result.message());
    }

    /**
     * Escribe el resultado de una herramienta utilizada para producir
     * un artefacto derivado.
     *
     * @param stream consola de salida
     * @param title nombre visible del artefacto
     * @param result resultado de la herramienta
     */
    private void writeArtifactToolResult(
            MessageConsoleStream stream,
            String title,
            ToolGenerationResult result) {

        writeLine(
                stream,
                title
                        + ":");

        if (result == null) {

            writeLine(
                    stream,
                    "  Resultado: NO EJECUTADO");

            return;
        }

        writeLine(
                stream,
                "  Resultado: "
                        + (result.success()
                                ? "SUCCESS"
                                : "FAILED"));

        if (result.tool() != null) {

            writeLine(
                    stream,
                    "  Herramienta:");

            writeLine(
                    stream,
                    "    "
                            + result.tool());
        }

        if (result.command() != null
                && !result.command().isEmpty()) {

            writeLine(
                    stream,
                    "  Comando:");

            writeLine(
                    stream,
                    "    "
                            + formatCommand(
                                    result.command()));
        }

        writeLine(
                stream,
                "  Código de salida: "
                        + result.exitCode());

        if (result.output() != null
                && !result.output().isBlank()) {

            writeLine(
                    stream,
                    "  Mensaje:");

            writeLine(
                    stream,
                    "    "
                            + result.output());
        }
    }

    // =========================================================
    // VALIDACIÓN DE INSTRUCCIONES
    // =========================================================

    /**
     * Escribe el resultado de validar las instrucciones presentes en el ELF.
     *
     * @param stream consola de salida
     * @param result resultado de la validación
     */
    private void writeInstructionValidation(
            MessageConsoleStream stream,
            ValidationResult result) {

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "------------------------------------------------------------");

        writeLine(
                stream,
                "VALIDACIÓN DE INSTRUCCIONES ELF SIWA");

        writeLine(
                stream,
                "------------------------------------------------------------");

        if (result == null) {

            writeLine(
                    stream,
                    "Resultado: NO EJECUTADO");

            writeLine(
                    stream,
                    "La validación no se ejecutó porque "
                            + "el ELF no fue generado correctamente.");

            return;
        }

        writeLine(
                stream,
                "Resultado: "
                        + (result.success()
                                ? "SUCCESS"
                                : "FAILED"));

        writeLine(
                stream,
                "objdump: "
                        + (result.objdump() == null
                                ? "no disponible"
                                : result.objdump()));

        if (result.command() != null
                && !result.command().isEmpty()) {

            writeLine(
                    stream,
                    "Comando:");

            writeLine(
                    stream,
                    "  "
                            + formatCommand(
                                    result.command()));
        }

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Instrucciones analizadas: "
                        + result.totalInstructions());

        writeLine(
                stream,
                "Instrucciones soportadas: "
                        + result.supportedInstructions());

        writeLine(
                stream,
                "Instrucciones no soportadas: "
                        + result.unsupportedInstructionCount());

        if (result.unsupportedInstructions() != null
                && !result
                        .unsupportedInstructions()
                        .isEmpty()) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "INSTRUCCIONES NO SOPORTADAS:");

            for (UnsupportedInstruction unsupported
                    : result.unsupportedInstructions()) {

                String symbol =
                        unsupported.symbol() == null
                                || unsupported
                                        .symbol()
                                        .isBlank()
                                                ? "<símbolo desconocido>"
                                                : unsupported.symbol();

                writeLine(
                        stream,
                        "  "
                                + unsupported.formattedAddress()
                                + "  "
                                + unsupported.mnemonic()
                                + "  ["
                                + symbol
                                + "]");

                if (unsupported.disassemblyLine() != null
                        && !unsupported
                                .disassemblyLine()
                                .isBlank()) {

                    writeLine(
                            stream,
                            "      "
                                    + unsupported
                                            .disassemblyLine());
                }
            }
        }

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Mensaje: "
                        + result.message());

        if ((result.exitCode() != 0
                || !result.executed())
                && result.rawOutput() != null
                && !result.rawOutput().isBlank()) {

            writeLine(
                    stream,
                    "Salida:");

            writeIndentedOutput(
                    stream,
                    result.rawOutput());
        }
    }

    // =========================================================
    // VALIDACIÓN DEL MAPA DE MEMORIA
    // =========================================================

    /**
     * Escribe el resultado de validar la ubicación real del ELF
     * contra el mapa arquitectónico de memoria SIWA.
     *
     * @param stream consola de salida
     * @param result resultado de la validación
     */
    private void writeMemoryValidation(
            MessageConsoleStream stream,
            SiwaElfMemoryValidator.ValidationResult result) {

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "------------------------------------------------------------");

        writeLine(
                stream,
                "VALIDACIÓN DEL MAPA DE MEMORIA ELF SIWA");

        writeLine(
                stream,
                "------------------------------------------------------------");

        if (result == null) {

            writeLine(
                    stream,
                    "Resultado: NO EJECUTADO");

            writeLine(
                    stream,
                    "La validación no se ejecutó porque "
                            + "el ELF no fue generado correctamente.");

            return;
        }

        writeLine(
                stream,
                "Resultado: "
                        + (result.success()
                                ? "SUCCESS"
                                : "FAILED"));

        writeLine(
                stream,
                "readelf: "
                        + (result.readelf() == null
                                ? "no disponible"
                                : result.readelf()));

        writeLine(
                stream,
                "nm: "
                        + (result.nm() == null
                                ? "no disponible"
                                : result.nm()));

        if (result.headerCommand() != null
                && !result.headerCommand().isEmpty()) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "Comando de cabecera:");

            writeLine(
                    stream,
                    "  "
                            + formatCommand(
                                    result.headerCommand()));
        }

        if (result.sectionsCommand() != null
                && !result.sectionsCommand().isEmpty()) {

            writeLine(
                    stream,
                    "Comando de secciones:");

            writeLine(
                    stream,
                    "  "
                            + formatCommand(
                                    result.sectionsCommand()));
        }

        if (result.symbolsCommand() != null
                && !result.symbolsCommand().isEmpty()) {

            writeLine(
                    stream,
                    "Comando de símbolos:");

            writeLine(
                    stream,
                    "  "
                            + formatCommand(
                                    result.symbolsCommand()));
        }

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Entry point: "
                        + result.formattedEntryPoint());

        writeLine(
                stream,
                "Secciones allocables analizadas: "
                        + result.allocatedSections());

        writeLine(
                stream,
                "Secciones allocables válidas: "
                        + result.validAllocatedSections());

        writeLine(
                stream,
                "Problemas detectados: "
                        + result.issueCount());

        writeLine(
                stream,
                "Errores detectados: "
                        + result.errorCount());

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "SÍMBOLOS CRÍTICOS:");

        writeCriticalSymbol(
                stream,
                result,
                "_start");

        writeCriticalSymbol(
                stream,
                result,
                "__bss_start");

        writeCriticalSymbol(
                stream,
                result,
                "__bss_end");

        writeCriticalSymbol(
                stream,
                result,
                "__stack_size");

        writeCriticalSymbol(
                stream,
                result,
                "__stack_limit");

        writeCriticalSymbol(
                stream,
                result,
                "__stack_top");

        if (result.sections() != null
                && !result.sections().isEmpty()) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "SECCIONES ALLOCABLES:");

            result.sections()
                    .stream()
                    .filter(
                            SiwaElfMemoryValidator
                                    .ElfSection::isAllocated)
                    .forEach(
                            section -> {

                                writeLine(
                                        stream,
                                        "  "
                                                + section.name()
                                                + "  "
                                                + section.formattedStart()
                                                + " - "
                                                + section.formattedEnd()
                                                + "  flags="
                                                + section.flags()
                                                + "  size="
                                                + formatHex(
                                                        section.size()));
                            });
        }

        if (result.issues() != null
                && !result.issues().isEmpty()) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "PROBLEMAS DEL MAPA DE MEMORIA:");

            for (MemoryIssue issue
                    : result.issues()) {

                writeLine(
                        stream,
                        "  ["
                                + issue.severity()
                                + "] "
                                + issue.category()
                                + " / "
                                + issue.element());

                writeLine(
                        stream,
                        "      Dirección actual: "
                                + issue.formattedActualAddress());

                writeLine(
                        stream,
                        "      Dirección esperada: "
                                + issue.formattedExpectedAddress());

                writeLine(
                        stream,
                        "      "
                                + issue.message());
            }
        }

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Mensaje: "
                        + result.message());
    }

    /**
     * Escribe la dirección obtenida para un símbolo crítico del ELF.
     *
     * @param stream consola de salida
     * @param result resultado del análisis de memoria
     * @param symbolName nombre del símbolo
     */
    private void writeCriticalSymbol(
            MessageConsoleStream stream,
            SiwaElfMemoryValidator.ValidationResult result,
            String symbolName) {

        /*
         * Símbolo encontrado en la tabla del ELF.
         */
        SiwaElfMemoryValidator.ElfSymbol symbol =
                result.symbols() == null
                        ? null
                        : result
                                .symbols()
                                .get(
                                        symbolName);

        if (symbol == null) {

            writeLine(
                    stream,
                    "  "
                            + symbolName
                            + " = <no encontrado>");

            return;
        }

        writeLine(
                stream,
                "  "
                        + symbolName
                        + " = "
                        + symbol.formattedAddress());
    }

    // =========================================================
    // MAPEO DWARF FUENTE -> PC
    // =========================================================

    /**
     * Escribe el mapeo obtenido entre las líneas fuente del proyecto
     * y las direcciones ejecutables del ELF.
     *
     * @param stream consola de salida
     * @param result resultado del mapeo DWARF
     */
    private void writeDwarfMapping(
            MessageConsoleStream stream,
            ProjectMappingResult result) {

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "------------------------------------------------------------");

        writeLine(
                stream,
                "MAPEO DWARF DE LÍNEAS FUENTE A PC");

        writeLine(
                stream,
                "------------------------------------------------------------");

        if (result == null) {

            writeLine(
                    stream,
                    "Resultado: NO EJECUTADO");

            writeLine(
                    stream,
                    "El mapeo DWARF no se ejecutó porque "
                            + "el ELF no fue generado correctamente.");

            return;
        }

        writeLine(
                stream,
                "Resultado: "
                        + (result.success()
                                ? "SUCCESS"
                                : "FAILED"));

        if (result.dwarfResult() != null) {

            writeLine(
                    stream,
                    "readelf: "
                            + (result
                                    .dwarfResult()
                                    .readelf() == null
                                            ? "no disponible"
                                            : result
                                                    .dwarfResult()
                                                    .readelf()));

            if (result
                    .dwarfResult()
                    .command() != null
                    && !result
                            .dwarfResult()
                            .command()
                            .isEmpty()) {

                writeLine(
                        stream,
                        "Comando:");

                writeLine(
                        stream,
                        "  "
                                + formatCommand(
                                        result
                                                .dwarfResult()
                                                .command()));
            }

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "Entradas DWARF decodificadas: "
                            + result
                                    .dwarfResult()
                                    .entryCount());

            writeLine(
                    stream,
                    "Líneas DWARF únicas: "
                            + result
                                    .dwarfResult()
                                    .sourceLineCount());
        }

        writeLine(
                stream,
                "Archivos C del proyecto: "
                        + result.projectSourceCount());

        writeLine(
                stream,
                "Archivos C con mapeo: "
                        + result.mappedProjectSourceCount());

        writeLine(
                stream,
                "Líneas C mapeadas: "
                        + result.totalMappedLines());

        writeLine(
                stream,
                "Direcciones PC asociadas: "
                        + result.totalAddresses());

        if (result.sourceMappings() != null
                && !result
                        .sourceMappings()
                        .isEmpty()) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "MAPEO DEL PROYECTO:");

            for (ProjectSourceMapping source
                    : result.sourceMappings()) {

                writeLine(
                        stream,
                        "");

                writeLine(
                        stream,
                        "  Archivo: "
                                + source.projectRelativePath());

                if (!source.hasMappings()) {

                    writeLine(
                            stream,
                            "    <sin líneas ejecutables mapeadas>");

                    continue;
                }

                for (Map.Entry<
                        Integer,
                        List<Long>> entry
                        : source
                                .lineMappings()
                                .entrySet()) {

                    /*
                     * Línea fuente del proyecto.
                     */
                    int lineNumber =
                            entry.getKey();

                    /*
                     * Direcciones PC asociadas con esa línea.
                     */
                    List<Long> addresses =
                            entry.getValue();

                    /*
                     * Representación hexadecimal legible de todas
                     * las direcciones relacionadas con la línea.
                     */
                    String formattedAddresses =
                            addresses
                                    .stream()
                                    .map(
                                            SiwaDwarfLineMapper
                                                    ::formatAddress)
                                    .collect(
                                            Collectors.joining(
                                                    ", "));

                    writeLine(
                            stream,
                            "    línea "
                                    + lineNumber
                                    + " -> "
                                    + formattedAddresses);
                }
            }
        }

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Mensaje: "
                        + result.message());
    }

    // =========================================================
    // RESOLUCIÓN DWARF DE BREAKPOINTS LÓGICOS
    // =========================================================

    /**
     * Escribe el resultado de resolver los breakpoints lógicos persistentes
     * contra el ELF y el mapeo DWARF actuales.
     *
     * @param stream consola de salida
     * @param result resultado de resolución de breakpoints
     */
    private void writeBreakpointResolution(
            MessageConsoleStream stream,
            ProjectResolutionResult result) {

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "------------------------------------------------------------");

        writeLine(
                stream,
                "RESOLUCIÓN DWARF DE BREAKPOINTS LÓGICOS SIWA");

        writeLine(
                stream,
                "------------------------------------------------------------");

        if (result == null) {

            writeLine(
                    stream,
                    "Resultado: NO EJECUTADO");

            writeLine(
                    stream,
                    "La resolución de breakpoints lógicos no "
                            + "se ejecutó porque no existe un "
                            + "mapeo DWARF utilizable.");

            return;
        }

        if (!result.executed()) {

            writeLine(
                    stream,
                    "Resultado: NO EJECUTADO");

            writeLine(
                    stream,
                    "Mensaje: "
                            + result.message());

            return;
        }

        writeLine(
                stream,
                "Resultado del resolver: "
                        + (result.success()
                                ? "SUCCESS"
                                : "FAILED"));

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Breakpoints totales: "
                        + result.totalBreakpoints());

        writeLine(
                stream,
                "Breakpoints resueltos: "
                        + result.resolvedBreakpoints());

        writeLine(
                stream,
                "Breakpoints no resueltos: "
                        + result.unresolvedBreakpoints());

        if (result.resolutions() != null
                && !result.resolutions().isEmpty()) {

            writeLine(
                    stream,
                    "");

            writeLine(
                    stream,
                    "PUNTOS LÓGICOS:");

            for (BreakpointResolution resolution
                    : result.resolutions()) {

                writeLine(
                        stream,
                        "");

                writeLine(
                        stream,
                        "  "
                                + resolution.sourceFile()
                                + ":"
                                + resolution.lineNumber());

                writeLine(
                        stream,
                        "    Estado: "
                                + resolution.status());

                writeLine(
                        stream,
                        "    PC: "
                                + resolution.formattedAddresses());

                writeLine(
                        stream,
                        "    Mensaje: "
                                + resolution.message());
            }
        }

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Nota: las direcciones PC representan "
                        + "resolución ELF/DWARF. No existe "
                        + "halt hardware asociado actualmente.");

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Mensaje: "
                        + result.message());
    }

    // =========================================================
    // RESUMEN FINAL
    // =========================================================

    /**
     * Resume el estado de la construcción completa.
     *
     * <p>La validez general requiere un ELF correcto, los artefactos
     * ejecutables derivados y las validaciones de instrucciones, memoria
     * y DWARF. La resolución de breakpoints permanece informativa y no
     * invalida el ELF cuando una línea fuente no tiene una instrucción
     * ejecutable asociada.
     *
     * @param stream consola de salida
     * @param result resultado de construcción ELF
     * @param artifactGeneration resultado de los artefactos derivados
     * @param instructionValidation validación de instrucciones
     * @param memoryValidation validación del mapa de memoria
     * @param dwarfMapping mapeo DWARF
     * @param breakpointResolution resolución de breakpoints
     */
    private void writeSummary(
            MessageConsoleStream stream,
            ProjectElfBuildResult result,
            ArtifactGenerationResult artifactGeneration,
            ValidationResult instructionValidation,
            SiwaElfMemoryValidator.ValidationResult memoryValidation,
            ProjectMappingResult dwarfMapping,
            ProjectResolutionResult breakpointResolution) {

        /*
         * El flujo completo incluye la generación de artefactos ejecutables
         * porque estos archivos forman el contrato de entrada de los backends.
         *
         * La resolución de breakpoints permanece informativa. Una línea fuente
         * puede no contener una instrucción ejecutable y permanecer UNRESOLVED
         * sin invalidar el programa.
         */
        boolean overallSuccess =
                result.success()
                        && artifactGeneration != null
                        && artifactGeneration.success()
                        && instructionValidation != null
                        && instructionValidation.success()
                        && memoryValidation != null
                        && memoryValidation.success()
                        && dwarfMapping != null
                        && dwarfMapping.success();

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "RESUMEN FINAL");

        writeLine(
                stream,
                "============================================================");

        writeLine(
                stream,
                "Generación del ELF: "
                        + (result.success()
                                ? "SUCCESS"
                                : "FAILED"));

        if (artifactGeneration == null) {

            writeLine(
                    stream,
                    "Generación de artefactos ejecutables: "
                            + "NO EJECUTADA");

        } else {

            writeLine(
                    stream,
                    "Generación de artefactos ejecutables: "
                            + (artifactGeneration.success()
                                    ? "SUCCESS"
                                    : "FAILED"));
        }

        if (instructionValidation == null) {

            writeLine(
                    stream,
                    "Validación de instrucciones: NO EJECUTADA");

        } else {

            writeLine(
                    stream,
                    "Validación de instrucciones: "
                            + (instructionValidation.success()
                                    ? "SUCCESS"
                                    : "FAILED"));
        }

        if (memoryValidation == null) {

            writeLine(
                    stream,
                    "Validación del mapa de memoria: NO EJECUTADA");

        } else {

            writeLine(
                    stream,
                    "Validación del mapa de memoria: "
                            + (memoryValidation.success()
                                    ? "SUCCESS"
                                    : "FAILED"));
        }

        if (dwarfMapping == null) {

            writeLine(
                    stream,
                    "Mapeo DWARF fuente -> PC: NO EJECUTADO");

        } else {

            writeLine(
                    stream,
                    "Mapeo DWARF fuente -> PC: "
                            + (dwarfMapping.success()
                                    ? "SUCCESS"
                                    : "FAILED"));
        }

        /*
         * La resolución de breakpoints no determina por sí sola
         * la validez del ELF.
         */
        if (breakpointResolution == null
                || !breakpointResolution.executed()) {

            writeLine(
                    stream,
                    "Resolución de breakpoints lógicos: "
                            + "NO EJECUTADA");

        } else {

            writeLine(
                    stream,
                    "Resolución de breakpoints lógicos: "
                            + (breakpointResolution.success()
                                    ? "SUCCESS"
                                    : "FAILED")
                            + " ("
                            + breakpointResolution
                                    .resolvedBreakpoints()
                            + "/"
                            + breakpointResolution
                                    .totalBreakpoints()
                            + " RESOLVED, "
                            + breakpointResolution
                                    .unresolvedBreakpoints()
                            + " UNRESOLVED)");
        }

        writeLine(
                stream,
                "");

        writeLine(
                stream,
                "Resultado final: "
                        + (overallSuccess
                                ? "SUCCESS"
                                : "FAILED"));

        if (!result.success()) {

            writeLine(
                    stream,
                    "Mensaje: La generación del ELF falló. "
                            + result.message());

        } else if (artifactGeneration == null
                || !artifactGeneration.success()) {

            writeLine(
                    stream,
                    "Mensaje: El ELF fue generado, pero no fue "
                            + "posible completar los artefactos "
                            + "ejecutables requeridos por el flujo "
                            + "multibackend SIWA.");

        } else if (instructionValidation == null
                || memoryValidation == null
                || dwarfMapping == null) {

            writeLine(
                    stream,
                    "Mensaje: El ELF y sus artefactos fueron "
                            + "generados, pero una o más validaciones "
                            + "post-link no pudieron ejecutarse.");

        } else if (!instructionValidation.success()) {

            writeLine(
                    stream,
                    "Mensaje: El ELF fue generado, pero "
                            + "contiene instrucciones no compatibles "
                            + "con SIWA.");

        } else if (!memoryValidation.success()) {

            writeLine(
                    stream,
                    "Mensaje: El ELF fue generado, pero "
                            + "su distribución de memoria no es "
                            + "compatible con SIWA.");

        } else if (!dwarfMapping.success()) {

            writeLine(
                    stream,
                    "Mensaje: El ELF fue generado y sus "
                            + "artefactos derivados están disponibles, "
                            + "pero no fue posible obtener un mapeo "
                            + "DWARF utilizable para las fuentes C "
                            + "del proyecto.");

        } else if (breakpointResolution != null
                && breakpointResolution.executed()
                && breakpointResolution
                        .unresolvedBreakpoints() > 0) {

            writeLine(
                    stream,
                    "Mensaje: El ELF SIWA y sus artefactos "
                            + "ejecutables fueron generados "
                            + "correctamente, cumplen con la ISA "
                            + "y el mapa de memoria, y contienen "
                            + "mapeo DWARF utilizable. "
                            + breakpointResolution
                                    .unresolvedBreakpoints()
                            + " breakpoint(s) lógico(s) permanecen "
                            + "UNRESOLVED sin invalidar el ELF.");

        } else {

            writeLine(
                    stream,
                    "Mensaje: El ELF SIWA y sus artefactos "
                            + "ejecutables fueron generados "
                            + "correctamente, cumplen con la ISA "
                            + "y el mapa de memoria, contienen "
                            + "mapeo DWARF utilizable y los "
                            + "breakpoints lógicos fueron procesados "
                            + "contra el ELF actual.");
        }

        if (result.runtimeFiles() != null) {

            writeLine(
                    stream,
                    "ELF: "
                            + result
                                    .runtimeFiles()
                                    .elfFile());

            writeLine(
                    stream,
                    "Mapa: "
                            + result
                                    .runtimeFiles()
                                    .mapFile());
        }

        if (artifactGeneration != null
                && artifactGeneration.artifacts() != null) {

            /*
             * Artefactos disponibles tras completar la generación.
             */
            SiwaExecutableArtifacts artifacts =
                    artifactGeneration.artifacts();

            if (artifacts.hasBinFile()) {

                writeLine(
                        stream,
                        "BIN: "
                                + artifacts.getBinFile());
            }

            if (artifacts.hasListingFile()) {

                writeLine(
                        stream,
                        "LST: "
                                + artifacts.getListingFile());
            }

            if (artifacts.hasManifestFile()) {

                writeLine(
                        stream,
                        "Manifest: "
                                + artifacts.getManifestFile());
            }

            writeLine(
                    stream,
                    "HEX VCS: NO GENERADO "
                            + "(formato pendiente de confirmación)");
        }

        writeLine(
                stream,
                "Finalizado: "
                        + LocalDateTime
                                .now()
                                .format(
                                        TIME_FORMAT));

        writeLine(
                stream,
                "============================================================");
    }

    // =========================================================
    // FORMATO DE COMANDOS
    // =========================================================

    /**
     * Convierte la lista de argumentos utilizada por ProcessBuilder
     * en una representación legible.
     *
     * @param command argumentos del comando
     * @return comando formateado
     */
    private String formatCommand(
            List<String> command) {

        return command
                .stream()
                .map(
                        this::quoteIfRequired)
                .collect(
                        Collectors.joining(
                                " "));
    }

    /**
     * Agrega comillas a argumentos que contienen espacios o tabulaciones.
     *
     * @param argument argumento individual
     * @return argumento preparado para presentación
     */
    private String quoteIfRequired(
            String argument) {

        if (argument == null) {

            return "";
        }

        if (argument.contains(" ")
                || argument.contains("\t")) {

            return "\""
                    + argument.replace(
                            "\"",
                            "\\\"")
                    + "\"";
        }

        return argument;
    }

    // =========================================================
    // FORMATO
    // =========================================================

    /**
     * Formatea un valor numérico como hexadecimal.
     *
     * @param value valor que se representará
     * @return representación hexadecimal
     */
    private String formatHex(
            long value) {

        return String.format(
                "0x%X",
                value);
    }

    // =========================================================
    // SALIDA
    // =========================================================

    /**
     * Escribe una salida de varias líneas aplicando sangría.
     *
     * @param stream consola de salida
     * @param output texto que se mostrará
     */
    private void writeIndentedOutput(
            MessageConsoleStream stream,
            String output) {

        if (output == null
                || output.isBlank()) {

            writeLine(
                    stream,
                    "  <sin salida>");

            return;
        }

        for (String line
                : output.split(
                        "\\R",
                        -1)) {

            writeLine(
                    stream,
                    "  "
                            + line);
        }
    }

    /**
     * Escribe una línea en la consola SIWA.
     *
     * @param stream flujo de consola
     * @param text texto que se escribirá
     */
    private void writeLine(
            MessageConsoleStream stream,
            String text) {

        if (stream != null) {

            stream.println(
                    text == null
                            ? ""
                            : text);
        }
    }

    /**
     * Cierra el flujo de consola sin alterar el resultado de la construcción
     * si se produce un error durante el cierre.
     *
     * @param stream flujo que se cerrará
     */
    private void closeStream(
            MessageConsoleStream stream) {

        if (stream == null) {

            return;
        }

        try {

            stream.close();

        } catch (IOException exception) {

            /*
             * Un fallo al cerrar la consola no modifica
             * el resultado de la construcción.
             */
        }
    }

    // =========================================================
    // ERRORES INTERNOS
    // =========================================================

    /**
     * Muestra un error interno de construcción en el hilo de interfaz SWT.
     *
     * @param shell ventana activa
     * @param message mensaje que se mostrará
     */
    private void showFatalError(
            Shell shell,
            String message) {

        Display.getDefault()
                .asyncExec(
                        () -> {

                            if (shell == null
                                    || shell.isDisposed()) {

                                return;
                            }

                            MessageDialog.openError(
                                    shell,
                                    "Construcción ELF SIWA",
                                    message);
                        });
    }

    /**
     * Obtiene un mensaje utilizable a partir de una excepción.
     *
     * @param throwable excepción recibida
     * @return mensaje disponible o nombre del tipo de excepción
     */
    private String safeMessage(
            Throwable throwable) {

        if (throwable == null) {

            return "Error desconocido.";
        }

        String message =
                throwable.getMessage();

        if (message == null
                || message.isBlank()) {

            return throwable
                    .getClass()
                    .getSimpleName();
        }

        return message;
    }
}