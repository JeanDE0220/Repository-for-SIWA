/* Created by: Jean Paul Dobrosky Espinoza */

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
 * Generates and validates a complete bare-metal
 * SIWA ELF.
 *
 * Stage 20.9:
 *
 * Generates:
 *
 * - C objects
 * - startup.o
 * - linker.ld
 * - program.elf
 * - program.map
 *
 * Stage 20.11:
 *
 * Validates final ELF instructions against the
 * SIWA hardware instruction profile.
 *
 * Stage 20.12:
 *
 * Validates the real final ELF memory layout
 * against the SIWA memory architecture.
 *
 * Stage 20.13-A/B/C:
 *
 * Uses DWARF information to map project C source
 * lines to real executable PC addresses.
 *
 * Stage 20.13-D:
 *
 * Resolves persistent SIWA logical breakpoint /
 * test-point markers against the DWARF mapping
 * of the current ELF.
 *
 * Stage 20.14-B:
 *
 * Generates backend-independent executable
 * artifacts derived from the authoritative ELF:
 *
 * - program.bin
 * - program.lst
 * - program.map
 * - manifest.json
 *
 * program.elf remains the authoritative artifact.
 *
 * A VCS-specific HEX file is deliberately NOT
 * generated until the real SIWA VCS hexadecimal
 * representation is confirmed.
 *
 * IMPORTANT:
 *
 * Breakpoint resolution does NOT provide hardware
 * halt functionality.
 */
public final class BuildSiwaElfHandler
        extends AbstractHandler {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern(
                    "yyyy-MM-dd HH:mm:ss");

    @Override
    public Object execute(
            ExecutionEvent event)
            throws ExecutionException {

        IProject project =
                resolveSelectedProject(
                        event);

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

        MessageConsole console =
                SiwaGccConsole
                        .prepareForRun();

        MessageConsoleStream stream =
                console
                        .newMessageStream();

        writeHeader(
                stream,
                project);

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
                            // ETAPA 20.13-D
                            // INVALIDAR RESOLUCIÓN DEL ELF ANTERIOR
                            // =============================================

                            /*
                             * Las direcciones PC almacenadas en los
                             * markers pertenecen a un ELF concreto.
                             *
                             * Antes de generar un nuevo ELF se invalidan
                             * para no presentar direcciones de un ELF
                             * anterior como si fueran actuales.
                             */
                            SiwaBreakpointDwarfResolver
                                    .invalidate(
                                            project,
                                            "Esperando una nueva "
                                                    + "construcción ELF SIWA "
                                                    + "válida.");

                            // =============================================
                            // ETAPA 20.9
                            // GENERACIÓN DEL ELF
                            // =============================================

                            ProjectElfBuildResult result =
                                    SiwaGccExecutor
                                            .buildElf(
                                                    project);

                            // =============================================
                            // ETAPA 20.14-B
                            // ARTEFACTOS DERIVADOS DEL ELF
                            // =============================================

                            ArtifactGenerationResult artifactGeneration =
                                    null;

                            /*
                             * Derived artifacts are created only from a
                             * successfully generated authoritative ELF.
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
                                 * program.bin, program.lst and
                                 * manifest.json are generated directly
                                 * in the filesystem.
                                 */
                                project.refreshLocal(
                                        IResource.DEPTH_INFINITE,
                                        null);
                            }

                            // =============================================
                            // ETAPA 20.11
                            // VALIDACIÓN ISA
                            // =============================================

                            ValidationResult instructionValidation =
                                    null;

                            // =============================================
                            // ETAPA 20.12
                            // VALIDACIÓN DEL MAPA DE MEMORIA
                            // =============================================

                            SiwaElfMemoryValidator.ValidationResult
                                    memoryValidation =
                                            null;

                            // =============================================
                            // ETAPA 20.13-C
                            // MAPEO DWARF FUENTE -> PC
                            // =============================================

                            ProjectMappingResult dwarfMapping =
                                    null;

                            // =============================================
                            // ETAPA 20.13-D
                            // BREAKPOINT -> PC
                            // =============================================

                            ProjectResolutionResult breakpointResolution =
                                    null;

                            /*
                             * Post-link validation is possible only
                             * after a valid ELF exists.
                             */
                            if (result.success()
                                    && result.runtimeFiles() != null
                                    && result
                                            .runtimeFiles()
                                            .elfFile() != null) {

                                // -----------------------------------------
                                // 20.11
                                // -----------------------------------------

                                instructionValidation =
                                        SiwaElfInstructionValidator
                                                .validate(
                                                        result.compiler(),
                                                        result
                                                                .runtimeFiles()
                                                                .elfFile());

                                // -----------------------------------------
                                // 20.12
                                // -----------------------------------------

                                memoryValidation =
                                        SiwaElfMemoryValidator
                                                .validate(
                                                        result.compiler(),
                                                        result
                                                                .runtimeFiles()
                                                                .elfFile());

                                // -----------------------------------------
                                // 20.13-C
                                // -----------------------------------------

                                dwarfMapping =
                                        SiwaDwarfProjectMapper
                                                .map(
                                                        project,
                                                        result.compiler(),
                                                        result
                                                                .runtimeFiles()
                                                                .elfFile());

                                // -----------------------------------------
                                // 20.13-D
                                // -----------------------------------------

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
                             * Present build, artifact-generation and
                             * post-link validation results.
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
                             * A program-level validation FAILED result
                             * is an expected SIWA validation outcome.
                             *
                             * It must not become an Eclipse internal
                             * Job failure.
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

        job.setUser(
                true);

        job.schedule();

        return null;
    }

    // =========================================================
    // PROYECTO
    // =========================================================

    private IProject resolveSelectedProject(
            ExecutionEvent event) {

        if (!(HandlerUtil
                .getCurrentSelection(
                        event)
                instanceof IStructuredSelection selection)) {

            return null;
        }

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
        // ETAPA 20.14-B
        // -----------------------------------------------------

        writeExecutableArtifacts(
                stream,
                artifactGeneration);

        // -----------------------------------------------------
        // ETAPA 20.11
        // -----------------------------------------------------

        writeInstructionValidation(
                stream,
                instructionValidation);

        // -----------------------------------------------------
        // ETAPA 20.12
        // -----------------------------------------------------

        writeMemoryValidation(
                stream,
                memoryValidation);

        // -----------------------------------------------------
        // ETAPA 20.13-C
        // -----------------------------------------------------

        writeDwarfMapping(
                stream,
                dwarfMapping);

        // -----------------------------------------------------
        // ETAPA 20.13-D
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
    // ETAPA 20.14-B
    // ARTEFACTOS EJECUTABLES
    // =========================================================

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
    // ETAPA 20.11
    // VALIDACIÓN DE INSTRUCCIONES
    // =========================================================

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
    // ETAPA 20.12
    // VALIDACIÓN DEL MAPA DE MEMORIA
    // =========================================================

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

    private void writeCriticalSymbol(
            MessageConsoleStream stream,
            SiwaElfMemoryValidator.ValidationResult result,
            String symbolName) {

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
    // ETAPA 20.13-C
    // MAPEO DWARF FUENTE -> PC
    // =========================================================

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

                    int lineNumber =
                            entry.getKey();

                    List<Long> addresses =
                            entry.getValue();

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
    // ETAPA 20.13-D
    // RESOLUCIÓN DWARF DE BREAKPOINTS LÓGICOS
    // =========================================================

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

    private void writeSummary(
            MessageConsoleStream stream,
            ProjectElfBuildResult result,
            ArtifactGenerationResult artifactGeneration,
            ValidationResult instructionValidation,
            SiwaElfMemoryValidator.ValidationResult memoryValidation,
            ProjectMappingResult dwarfMapping,
            ProjectResolutionResult breakpointResolution) {

        /*
         * The complete pipeline now includes executable
         * artifact generation because these files are the
         * input contract for the execution backends.
         *
         * Breakpoint resolution remains informative only.
         *
         * A source line may legitimately have no executable
         * instruction and therefore remain UNRESOLVED without
         * making the program invalid.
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
         * Breakpoint resolution does not determine ELF
         * validity.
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

    private String formatHex(
            long value) {

        return String.format(
                "0x%X",
                value);
    }

    // =========================================================
    // SALIDA
    // =========================================================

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

    private void closeStream(
            MessageConsoleStream stream) {

        if (stream == null) {

            return;
        }

        try {

            stream.close();

        } catch (IOException exception) {

            /*
             * Closing the console must not change the
             * build result.
             */
        }
    }

    // =========================================================
    // ERRORES INTERNOS
    // =========================================================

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