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

import cr.ac.tec.siwa.eclipse.core.SiwaProjectService;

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
 * Stage 20.13:
 *
 * Uses DWARF information to map project C source
 * lines to real executable PC addresses.
 *
 * Final result:
 *
 * ELF generation
 *      +
 * instruction validation
 *      +
 * memory-map validation
 *      +
 * DWARF source-to-PC mapping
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
                            // ETAPA 20.9
                            // GENERACIÓN DEL ELF
                            // =============================================

                            ProjectElfBuildResult result =
                                    SiwaGccExecutor
                                            .buildElf(
                                                    project);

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
                            // ETAPA 20.13
                            // MAPEO DWARF FUENTE -> PC
                            // =============================================

                            ProjectMappingResult dwarfMapping =
                                    null;

                            /*
                             * Las validaciones post-link solamente
                             * pueden ejecutarse cuando program.elf
                             * fue generado correctamente.
                             */
                            if (result.success()
                                    && result.runtimeFiles() != null
                                    && result
                                            .runtimeFiles()
                                            .elfFile() != null) {

                                instructionValidation =
                                        SiwaElfInstructionValidator
                                                .validate(
                                                        result.compiler(),
                                                        result
                                                                .runtimeFiles()
                                                                .elfFile());

                                memoryValidation =
                                        SiwaElfMemoryValidator
                                                .validate(
                                                        result.compiler(),
                                                        result
                                                                .runtimeFiles()
                                                                .elfFile());

                                /*
                                 * Stage 20.13-C:
                                 *
                                 * Decode DWARF and retain only source
                                 * mappings belonging to C files from
                                 * the current Eclipse project.
                                 */
                                dwarfMapping =
                                        SiwaDwarfProjectMapper
                                                .map(
                                                        project,
                                                        result.compiler(),
                                                        result
                                                                .runtimeFiles()
                                                                .elfFile());
                            }

                            /*
                             * Present all build and validation results.
                             */
                            writeResult(
                                    stream,
                                    result,
                                    instructionValidation,
                                    memoryValidation,
                                    dwarfMapping);

                            /*
                             * A program-level FAILED result is an
                             * expected validation outcome.
                             *
                             * It must not be treated as an internal
                             * Eclipse Job failure.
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
                "ISA, ABI, mapa de memoria y DWARF "
                        + "procesados mediante el flujo SIWA.");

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
            ValidationResult instructionValidation,
            SiwaElfMemoryValidator.ValidationResult memoryValidation,
            ProjectMappingResult dwarfMapping) {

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

            writeInstructionValidation(
                    stream,
                    instructionValidation);

            writeMemoryValidation(
                    stream,
                    memoryValidation);

            writeDwarfMapping(
                    stream,
                    dwarfMapping);

            writeSummary(
                    stream,
                    result,
                    instructionValidation,
                    memoryValidation,
                    dwarfMapping);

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
        // ETAPA 20.13
        // -----------------------------------------------------

        writeDwarfMapping(
                stream,
                dwarfMapping);

        // -----------------------------------------------------
        // RESUMEN FINAL
        // -----------------------------------------------------

        writeSummary(
                stream,
                result,
                instructionValidation,
                memoryValidation,
                dwarfMapping);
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
    // ETAPA 20.13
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
    // RESUMEN FINAL
    // =========================================================

    private void writeSummary(
            MessageConsoleStream stream,
            ProjectElfBuildResult result,
            ValidationResult instructionValidation,
            SiwaElfMemoryValidator.ValidationResult memoryValidation,
            ProjectMappingResult dwarfMapping) {

        boolean overallSuccess =
                result.success()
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

        } else if (instructionValidation == null
                || memoryValidation == null
                || dwarfMapping == null) {

            writeLine(
                    stream,
                    "Mensaje: El ELF fue generado, pero "
                            + "una o más validaciones post-link "
                            + "no pudieron ejecutarse.");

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
                    "Mensaje: El ELF fue generado y es "
                            + "compatible con SIWA, pero no fue "
                            + "posible obtener un mapeo DWARF "
                            + "utilizable para las fuentes C "
                            + "del proyecto.");

        } else {

            writeLine(
                    stream,
                    "Mensaje: El ELF SIWA fue generado "
                            + "correctamente, cumple con la ISA "
                            + "y el mapa de memoria, y contiene "
                            + "mapeo DWARF utilizable para "
                            + "relacionar líneas fuente con PCs.");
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
             * Cerrar la consola no debe modificar
             * el resultado de la construcción.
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