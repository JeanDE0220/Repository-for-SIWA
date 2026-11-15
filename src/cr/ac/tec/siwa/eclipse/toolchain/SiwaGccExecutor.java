/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.toolchain;

import java.io.IOException;
import java.io.InputStream;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;

import cr.ac.tec.siwa.eclipse.toolchain
        .SiwaBareMetalRuntimeGenerator.RuntimeFiles;

/**
 * Executes the configured RISC-V GCC toolchain
 * for SIWA projects.
 *
 * Stage 20.5:
 *
 * Performs real GCC syntax checking.
 *
 * Stage 20.7:
 *
 * Generates object files from C source files.
 *
 * Stage 20.8:
 *
 * Applies the GCC ISA and ABI defined by the
 * central SIWA architecture profile.
 *
 * Stage 20.9:
 *
 * Generates a complete SIWA bare-metal ELF using:
 *
 * - C object files
 * - generated startup.S
 * - generated linker.ld
 *
 * Stage 20.10:
 *
 * Links libgcc explicitly so integer multiplication,
 * division and remainder can be implemented by
 * software when the SIWA hardware profile does not
 * provide the RISC-V M extension.
 *
 * Stage 20.13:
 *
 * Generates DWARF debugging information for:
 *
 * - C object files
 * - generated startup.S
 *
 * This information remains as metadata in the final
 * ELF and will later be used to map:
 *
 * source file + source line -> one or more PC addresses
 *
 * DWARF sections are not part of the runtime image
 * unless they are explicitly marked allocable, which
 * is not the normal GCC behavior.
 *
 * Architecture configuration is NOT hardcoded here.
 *
 * It is obtained from:
 *
 * resources/siwa/architecture.json
 *              ↓
 * SiwaArchitecture
 *              ↓
 * SiwaGccExecutor
 *
 * Current verified SIWA target resolves to:
 *
 * -march=rv32i_zicsr
 * -mabi=ilp32
 */
public final class SiwaGccExecutor {

    private static final long COMMAND_TIMEOUT_SECONDS =
            30;

    private static final long OUTPUT_TIMEOUT_SECONDS =
            5;

    private SiwaGccExecutor() {
        // Utility class.
    }

    // =========================================================
    // STAGE 20.8 - SIWA GCC TARGET
    // =========================================================

    /**
     * Returns the GCC -march argument defined by the
     * central SIWA architecture profile.
     *
     * The architecture value itself is not duplicated
     * in this class.
     *
     * Example current result:
     *
     * -march=rv32i_zicsr
     *
     * @return GCC march command-line argument
     */
    private static String getGccMarchFlag() {

        if (SiwaArchitecture
                .getInstance()
                .getProfile() == null) {

            throw new IllegalStateException(
                    "The SIWA architecture profile "
                            + "is not available.");
        }

        if (SiwaArchitecture
                .getInstance()
                .getProfile()
                .getIsa() == null) {

            throw new IllegalStateException(
                    "The SIWA architecture profile "
                            + "does not define an ISA profile.");
        }

        String march =
                SiwaArchitecture
                        .getInstance()
                        .getProfile()
                        .getIsa()
                        .getGccMarch();

        if (march == null
                || march.isBlank()) {

            throw new IllegalStateException(
                    "The SIWA architecture profile "
                            + "does not define GCC march.");
        }

        return "-march="
                + march.trim();
    }

    /**
     * Returns the GCC -mabi argument defined by the
     * central SIWA architecture profile.
     *
     * architecture.json currently stores:
     *
     * ILP32
     *
     * GCC expects:
     *
     * -mabi=ilp32
     *
     * @return GCC ABI command-line argument
     */
    private static String getGccAbiFlag() {

        if (SiwaArchitecture
                .getInstance()
                .getProfile() == null) {

            throw new IllegalStateException(
                    "The SIWA architecture profile "
                            + "is not available.");
        }

        String abi =
                SiwaArchitecture
                        .getInstance()
                        .getProfile()
                        .getAbi();

        if (abi == null
                || abi.isBlank()) {

            throw new IllegalStateException(
                    "The SIWA architecture profile "
                            + "does not define a GCC ABI.");
        }

        return "-mabi="
                + abi
                        .trim()
                        .toLowerCase(
                                Locale.ROOT);
    }

    // =========================================================
    // STAGE 20.5 / 20.8 - GCC SYNTAX CHECK
    // =========================================================

    /**
     * Executes GCC syntax checking for every
     * C source file contained in the project.
     *
     * No object files are generated.
     *
     * The check uses the same target ISA and ABI
     * used later for object generation and linking.
     */
    public static ProjectCheckResult checkProject(
            IProject project)
            throws CoreException,
            InterruptedException {

        validateProject(
                project);

        SiwaToolchainConfiguration configuration =
                SiwaToolchainStore
                        .loadOrCreate(
                                project);

        Path compiler =
                configuration
                        .getCompilerExecutable();

        if (compiler == null) {

            return new ProjectCheckResult(
                    false,
                    false,
                    null,
                    List.of(),
                    "RISC-V GCC is not currently available.");
        }

        if (!configuration
                .isExecutableAvailable()) {

            return new ProjectCheckResult(
                    false,
                    false,
                    compiler,
                    List.of(),
                    "The configured RISC-V GCC executable "
                            + "is not available.");
        }

        List<IFile> cFiles =
                collectCFiles(
                        project);

        if (cFiles.isEmpty()) {

            return new ProjectCheckResult(
                    false,
                    false,
                    compiler,
                    List.of(),
                    "No C source files were found "
                            + "in the project.");
        }

        List<FileCheckResult> results =
                new ArrayList<>();

        for (IFile file : cFiles) {

            if (Thread.currentThread()
                    .isInterrupted()) {

                throw new InterruptedException(
                        "SIWA GCC check interrupted.");
            }

            results.add(
                    checkFile(
                            project,
                            compiler,
                            file));
        }

        boolean success =
                results.stream()
                        .allMatch(
                                FileCheckResult::success);

        String message =
                success
                        ? "GCC check completed successfully."
                        : "GCC check completed with errors.";

        return new ProjectCheckResult(
                true,
                success,
                compiler,
                Collections.unmodifiableList(
                        results),
                message);
    }

    /**
     * Executes -fsyntax-only for one C file.
     */
    private static FileCheckResult checkFile(
            IProject project,
            Path compiler,
            IFile file)
            throws InterruptedException {

        Path source =
                resolveFileLocation(
                        file);

        Path projectDirectory =
                resolveProjectLocation(
                        project);

        if (source == null) {

            return new FileCheckResult(
                    file,
                    false,
                    -1,
                    List.of(),
                    "Unable to resolve the source file location.");
        }

        if (projectDirectory == null) {

            return new FileCheckResult(
                    file,
                    false,
                    -1,
                    List.of(),
                    "Unable to resolve the project "
                            + "filesystem location.");
        }

        String marchFlag =
                getGccMarchFlag();

        String abiFlag =
                getGccAbiFlag();

        List<String> command =
                List.of(
                        compiler.toString(),
                        "-std=gnu11",
                        "-ffreestanding",
                        marchFlag,
                        abiFlag,
                        "-fsyntax-only",
                        "-I",
                        projectDirectory.toString(),
                        source.toString());

        ProcessExecutionResult execution =
                executeCommand(
                        command,
                        projectDirectory);

        String output =
                execution.output();

        if (execution.exitCode() == 0
                && output.isBlank()) {

            output =
                    "GCC completed without diagnostics.";
        }

        return new FileCheckResult(
                file,
                execution.exitCode() == 0,
                execution.exitCode(),
                command,
                output);
    }

    // =========================================================
    // STAGE 20.7 / 20.8 / 20.13
    // OBJECT FILE GENERATION
    // =========================================================

    /**
     * Compiles every C source file in the project
     * into a corresponding object file.
     *
     * Stage 20.13 adds DWARF information through -g.
     *
     * Example:
     *
     * main.c -> main.o
     *
     * Object files are generated next to their
     * corresponding source files.
     *
     * @param project SIWA Eclipse project
     * @return object build result
     */
    public static ProjectObjectBuildResult
            buildObjectFiles(
                    IProject project)
                    throws CoreException,
                    InterruptedException {

        validateProject(
                project);

        SiwaToolchainConfiguration configuration =
                SiwaToolchainStore
                        .loadOrCreate(
                                project);

        Path compiler =
                configuration
                        .getCompilerExecutable();

        if (compiler == null) {

            return new ProjectObjectBuildResult(
                    false,
                    false,
                    null,
                    List.of(),
                    "RISC-V GCC is not currently available.");
        }

        if (!configuration
                .isExecutableAvailable()) {

            return new ProjectObjectBuildResult(
                    false,
                    false,
                    compiler,
                    List.of(),
                    "The configured RISC-V GCC executable "
                            + "is not available.");
        }

        /*
         * OE6-H02: both C and external Assembly are build inputs.
         * GCC Check remains C-only; this method builds object files.
         * The generated .siwa/build/startup.S is excluded by the
         * collector and is compiled separately during ELF generation.
         */
        List<IFile> sourceFiles =
                collectObjectSourceFiles(
                        project);

        if (sourceFiles.isEmpty()) {

            return new ProjectObjectBuildResult(
                    false,
                    false,
                    compiler,
                    List.of(),
                    "No C or Assembly source files were found "
                            + "in the project.");
        }

        List<ObjectBuildResult> results =
                new ArrayList<>();

        for (IFile file : sourceFiles) {

            if (Thread.currentThread()
                    .isInterrupted()) {

                throw new InterruptedException(
                        "SIWA object build interrupted.");
            }

            results.add(
                    buildObjectFile(
                            project,
                            compiler,
                            file));
        }

        /*
         * GCC creates files directly on disk.
         *
         * Eclipse must refresh its resource model
         * so generated .o files become visible in
         * Project Explorer.
         */
        project.refreshLocal(
                IResource.DEPTH_INFINITE,
                null);

        boolean success =
                results.stream()
                        .allMatch(
                                ObjectBuildResult::success);

        String message =
                success
                        ? "Object files generated successfully."
                        : "Object file generation completed with errors.";

        return new ProjectObjectBuildResult(
                true,
                success,
                compiler,
                Collections.unmodifiableList(
                        results),
                message);
    }

    /**
     * Compiles one C or Assembly source into one object file.
     *
     * Stage 20.13:
     *
     * -g is enabled so GCC emits DWARF metadata.
     *
     * The generated machine code still uses the
     * architecture profile defined by -march/-mabi.
     */
    private static ObjectBuildResult buildObjectFile(
            IProject project,
            Path compiler,
            IFile file)
            throws InterruptedException {

        Path source =
                resolveFileLocation(
                        file);

        Path projectDirectory =
                resolveProjectLocation(
                        project);

        if (source == null) {

            return new ObjectBuildResult(
                    file,
                    null,
                    false,
                    -1,
                    List.of(),
                    "Unable to resolve source file location.");
        }

        if (projectDirectory == null) {

            return new ObjectBuildResult(
                    file,
                    null,
                    false,
                    -1,
                    List.of(),
                    "Unable to resolve project location.");
        }

        Path objectFile =
                createObjectPath(
                        source);

        /*
         * Remove a previous object first.
         *
         * This prevents a stale .o from remaining
         * visible when a later compilation fails.
         */
        try {

            Files.deleteIfExists(
                    objectFile);

        } catch (IOException exception) {

            return new ObjectBuildResult(
                    file,
                    objectFile,
                    false,
                    -1,
                    List.of(),
                    "Unable to remove previous object file: "
                            + exception.getMessage());
        }

        String marchFlag =
                getGccMarchFlag();

        String abiFlag =
                getGccAbiFlag();

        /*
         * C-specific options must not be passed to assembler sources.
         * GCC chooses assembler-with-cpp for .S and assembler for .s.
         * Preserve -g, ISA, ABI, source includes, and output naming.
         */
        List<String> command =
                new ArrayList<>();

        command.add(
                compiler.toString());

        if (isCSourceFile(file)) {

            command.add(
                    "-std=gnu11");

            command.add(
                    "-ffreestanding");
        }

        command.add(
                "-g");

        command.add(
                marchFlag);

        command.add(
                abiFlag);

        command.add(
                "-I");

        command.add(
                projectDirectory.toString());

        command.add(
                "-c");

        command.add(
                source.toString());

        command.add(
                "-o");

        command.add(
                objectFile.toString());

        ProcessExecutionResult execution =
                executeCommand(
                        command,
                        projectDirectory);

        boolean generated =
                execution.exitCode() == 0
                        && Files.isRegularFile(
                                objectFile);

        String output =
                execution.output();

        if (generated
                && output.isBlank()) {

            output =
                    "Object file generated successfully.";
        }

        /*
         * A failed build must never leave behind
         * an object file that could be mistaken for
         * a valid current build.
         */
        if (!generated) {

            try {

                Files.deleteIfExists(
                        objectFile);

            } catch (IOException exception) {

                output =
                        appendMessage(
                                output,
                                "Unable to remove incomplete "
                                        + "object file: "
                                        + exception.getMessage());
            }
        }

        return new ObjectBuildResult(
                file,
                objectFile,
                generated,
                execution.exitCode(),
                command,
                output);
    }

    /**
     * Creates the output object path.
     *
     * Example:
     *
     * main.c -> main.o
     */
    private static Path createObjectPath(
            Path source) {

        String filename =
                source
                        .getFileName()
                        .toString();

        int extensionIndex =
                filename.lastIndexOf(
                        '.');

        String baseName =
                extensionIndex > 0
                        ? filename.substring(
                                0,
                                extensionIndex)
                        : filename;

        return source
                .resolveSibling(
                        baseName + ".o")
                .toAbsolutePath()
                .normalize();
    }

    // =========================================================
    // STAGE 20.9 / 20.10 / 20.13
    // SIWA ELF GENERATION
    // =========================================================

    /**
     * Builds a complete bare-metal SIWA ELF.
     *
     * Flow:
     *
     * C source
     *    ->
     * C object files with DWARF
     *
     * generated startup.S
     *    ->
     * startup.o with DWARF
     *
     * C objects + startup.o + linker.ld + libgcc
     *    ->
     * program.elf
     *
     * program.map is also generated for later
     * inspection and debug support.
     *
     * Stage 20.10:
     *
     * libgcc is linked explicitly because integer
     * multiplication, division and remainder may
     * require software helpers when compiling for
     * rv32i without the RISC-V M extension.
     *
     * Stage 20.13:
     *
     * Debug information generated in the input
     * objects is preserved in the final ELF.
     *
     * @param project SIWA Eclipse project
     * @return complete ELF build result
     */
    public static ProjectElfBuildResult buildElf(
            IProject project)
            throws CoreException,
            InterruptedException {

        validateProject(
                project);

        SiwaToolchainConfiguration configuration =
                SiwaToolchainStore
                        .loadOrCreate(
                                project);

        Path compiler =
                configuration
                        .getCompilerExecutable();

        if (compiler == null) {

            return new ProjectElfBuildResult(
                    false,
                    false,
                    null,
                    null,
                    null,
                    null,
                    List.of(),
                    -1,
                    "",
                    "RISC-V GCC is not currently available.");
        }

        if (!configuration
                .isExecutableAvailable()) {

            return new ProjectElfBuildResult(
                    false,
                    false,
                    compiler,
                    null,
                    null,
                    null,
                    List.of(),
                    -1,
                    "",
                    "The configured RISC-V GCC executable "
                            + "is not available.");
        }

        // -----------------------------------------------------
        // STEP 1:
        // Build all C object files.
        // -----------------------------------------------------

        ProjectObjectBuildResult objectBuild =
                buildObjectFiles(
                        project);

        if (!objectBuild.executed()
                || !objectBuild.success()) {

            return new ProjectElfBuildResult(
                    true,
                    false,
                    compiler,
                    null,
                    objectBuild,
                    null,
                    List.of(),
                    -1,
                    "",
                    "ELF generation stopped because one or "
                            + "more C object files failed.");
        }

        // -----------------------------------------------------
        // STEP 2:
        // Generate startup.S and linker.ld.
        // -----------------------------------------------------

        RuntimeFiles runtimeFiles =
                SiwaBareMetalRuntimeGenerator
                        .prepare(
                                project);

        /*
         * Remove stale generated build outputs before
         * starting a new ELF build.
         *
         * startup.S and linker.ld remain because they
         * were just regenerated above.
         */
        try {

            Files.deleteIfExists(
                    runtimeFiles.startupObject());

            Files.deleteIfExists(
                    runtimeFiles.elfFile());

            Files.deleteIfExists(
                    runtimeFiles.mapFile());

        } catch (IOException exception) {

            return new ProjectElfBuildResult(
                    true,
                    false,
                    compiler,
                    runtimeFiles,
                    objectBuild,
                    null,
                    List.of(),
                    -1,
                    "",
                    "Unable to remove previous SIWA "
                            + "generated build files: "
                            + exception.getMessage());
        }

        // -----------------------------------------------------
        // STEP 3:
        // Compile generated startup.S with DWARF.
        // -----------------------------------------------------

        String marchFlag =
                getGccMarchFlag();

        String abiFlag =
                getGccAbiFlag();

        List<String> startupCommand =
                List.of(
                        compiler.toString(),

                        marchFlag,

                        abiFlag,

                        "-ffreestanding",

                        /*
                         * Stage 20.13:
                         *
                         * Generate DWARF metadata for startup.S.
                         *
                         * This allows addresses inside _start
                         * and other generated startup code to be
                         * associated with source lines later.
                         */
                        "-g",

                        "-c",

                        runtimeFiles
                                .startupSource()
                                .toString(),

                        "-o",

                        runtimeFiles
                                .startupObject()
                                .toString());

        ProcessExecutionResult startupExecution =
                executeCommand(
                        startupCommand,
                        runtimeFiles
                                .buildDirectory());

        boolean startupGenerated =
                startupExecution.exitCode() == 0
                        && Files.isRegularFile(
                                runtimeFiles
                                        .startupObject());

        String startupOutput =
                startupExecution.output();

        if (startupGenerated
                && startupOutput.isBlank()) {

            startupOutput =
                    "Startup object generated successfully.";
        }

        StartupBuildResult startupBuild =
                new StartupBuildResult(
                        runtimeFiles.startupSource(),
                        runtimeFiles.startupObject(),
                        startupGenerated,
                        startupExecution.exitCode(),
                        Collections.unmodifiableList(
                                new ArrayList<>(
                                        startupCommand)),
                        startupOutput);

        /*
         * If startup compilation fails, linking cannot
         * continue.
         */
        if (!startupGenerated) {

            try {

                Files.deleteIfExists(
                        runtimeFiles.startupObject());

                Files.deleteIfExists(
                        runtimeFiles.elfFile());

                Files.deleteIfExists(
                        runtimeFiles.mapFile());

            } catch (IOException exception) {

                // Preserve the original startup failure.
            }

            project.refreshLocal(
                    IResource.DEPTH_INFINITE,
                    null);

            return new ProjectElfBuildResult(
                    true,
                    false,
                    compiler,
                    runtimeFiles,
                    objectBuild,
                    startupBuild,
                    List.of(),
                    -1,
                    "",
                    "Unable to compile the SIWA startup.");
        }

        // -----------------------------------------------------
        // STEP 4:
        // Link startup.o, C objects and libgcc.
        // -----------------------------------------------------

        List<String> linkCommand =
                new ArrayList<>();

        linkCommand.add(
                compiler.toString());

        /*
         * Use exactly the same target profile used for
         * C and startup compilation.
         */
        linkCommand.add(
                marchFlag);

        linkCommand.add(
                abiFlag);

        /*
         * SIWA currently uses a freestanding bare-metal
         * environment.
         *
         * There is no standard operating-system startup
         * or libc runtime associated with the processor.
         */
        linkCommand.add(
                "-nostdlib");

        linkCommand.add(
                "-nostartfiles");

        /*
         * Use only the linker script generated from
         * SiwaArchitecture.
         */
        linkCommand.add(
                "-Wl,-T,"
                        + runtimeFiles
                                .linkerScript()
                                .toString());

        /*
         * Produce a linker map.
         *
         * The map is useful for:
         *
         * - memory validation
         * - symbols
         * - ELF inspection
         * - future line / PC debugging work
         */
        linkCommand.add(
                "-Wl,-Map,"
                        + runtimeFiles
                                .mapFile()
                                .toString());

        /*
         * Avoid an unnecessary build-id note in the
         * small SIWA bare-metal image.
         */
        linkCommand.add(
                "-Wl,--build-id=none");

        /*
         * Final executable ELF.
         */
        linkCommand.add(
                "-o");

        linkCommand.add(
                runtimeFiles
                        .elfFile()
                        .toString());

        /*
         * Startup comes first so _start is part of
         * the final image.
         */
        linkCommand.add(
                runtimeFiles
                        .startupObject()
                        .toString());

        /*
         * Add every successfully generated C object.
         */
        for (ObjectBuildResult objectResult
                : objectBuild.fileResults()) {

            if (objectResult.success()
                    && objectResult.objectFile() != null) {

                linkCommand.add(
                        objectResult
                                .objectFile()
                                .toString());
            }
        }

        /*
         * Stage 20.10:
         *
         * The current SIWA hardware profile does not
         * implement the RISC-V M extension.
         *
         * Therefore GCC may lower integer:
         *
         * multiplication
         * division
         * remainder
         *
         * to software helper functions supplied by
         * libgcc.
         *
         * Typical RV32 helpers include:
         *
         * __mulsi3
         * __divsi3
         * __udivsi3
         * __modsi3
         * __umodsi3
         *
         * IMPORTANT:
         *
         * -lgcc is deliberately added AFTER the
         * application object files.
         *
         * libgcc is a static archive and the linker
         * extracts archive members in response to
         * unresolved references that have already
         * appeared.
         */
        linkCommand.add(
                "-lgcc");

        ProcessExecutionResult linkExecution =
                executeCommand(
                        linkCommand,
                        runtimeFiles
                                .buildDirectory());

        boolean elfGenerated =
                linkExecution.exitCode() == 0
                        && Files.isRegularFile(
                                runtimeFiles
                                        .elfFile());

        String linkOutput =
                linkExecution.output();

        if (elfGenerated
                && linkOutput.isBlank()) {

            linkOutput =
                    "SIWA ELF generated successfully.";
        }

        /*
         * A failed link must never leave behind stale
         * output that could be mistaken for the current
         * program.
         */
        if (!elfGenerated) {

            try {

                Files.deleteIfExists(
                        runtimeFiles.elfFile());

                Files.deleteIfExists(
                        runtimeFiles.mapFile());

            } catch (IOException exception) {

                linkOutput =
                        appendMessage(
                                linkOutput,
                                "Unable to remove incomplete "
                                        + "ELF/map output: "
                                        + exception.getMessage());
            }
        }

        /*
         * Refresh Eclipse because startup.o,
         * program.elf and program.map were created
         * directly through GCC / ld.
         */
        project.refreshLocal(
                IResource.DEPTH_INFINITE,
                null);

        return new ProjectElfBuildResult(
                true,
                elfGenerated,
                compiler,
                runtimeFiles,
                objectBuild,
                startupBuild,
                Collections.unmodifiableList(
                        new ArrayList<>(
                                linkCommand)),
                linkExecution.exitCode(),
                linkOutput,
                elfGenerated
                        ? "SIWA ELF generated successfully."
                        : "SIWA ELF generation failed.");
    }

    // =========================================================
    // SOURCE COLLECTION
    // =========================================================

    /**
     * Collects every non-derived .c source file
     * in the Eclipse project.
     */
    private static List<IFile> collectCFiles(
            IProject project)
            throws CoreException {

        List<IFile> files =
                new ArrayList<>();

        project.accept(
                resource -> {

                    if (resource.isDerived()) {

                        return false;
                    }

                    if (resource
                            instanceof IFile file
                            && isCSourceFile(
                                    file)) {

                        files.add(
                                file);
                    }

                    return true;
                });

        return files;
    }

    /**
     * OE6-H02: Collect source inputs for object generation.
     *
     * Never build generated artifacts below .siwa: startup.S is
     * already compiled explicitly by buildElf().
     *
     * Keep collectCFiles() unchanged because GCC Check is C-only.
     */
    private static List<IFile> collectObjectSourceFiles(
            IProject project)
            throws CoreException {

        List<IFile> files =
                new ArrayList<>();

        project.accept(
                resource -> {

                    if (resource.isDerived()) {

                        return false;
                    }

                    if (resource.getProjectRelativePath().segmentCount() > 0
                            && ".siwa".equals(
                                    resource.getProjectRelativePath().segment(0))) {

                        return false;
                    }

                    if (resource instanceof IFile file
                            && isObjectSourceFile(file)) {

                        files.add(file);
                    }

                    return true;
                });

        files.sort(
                (left, right) -> left.getProjectRelativePath()
                        .toPortableString()
                        .compareTo(right.getProjectRelativePath()
                                .toPortableString()));

        return files;
    }

    /**
     * Files built into user objects: .c, .S and .s.
     * The original file extension is preserved on disk.
     */
    private static boolean isObjectSourceFile(
            IFile file) {

        String extension =
                file.getFileExtension();

        return extension != null
                && (extension.equalsIgnoreCase("c")
                        || extension.equalsIgnoreCase("s"));
    }

    /**
     * Determines whether an Eclipse file is
     * a C source file.
     */
    private static boolean isCSourceFile(
            IFile file) {

        String extension =
                file.getFileExtension();

        return extension != null
                && extension.equalsIgnoreCase(
                        "c");
    }

    // =========================================================
    // PROCESS EXECUTION
    // =========================================================

    /**
     * Executes one external command and captures
     * merged stdout/stderr.
     */
    private static ProcessExecutionResult
            executeCommand(
                    List<String> command,
                    Path workingDirectory)
                    throws InterruptedException {

        ProcessBuilder processBuilder =
                new ProcessBuilder(
                        command);

        processBuilder.directory(
                workingDirectory
                        .toFile());

        /*
         * stderr and stdout are merged so all GCC
         * diagnostics can be presented together.
         */
        processBuilder.redirectErrorStream(
                true);

        Process process;

        try {

            process =
                    processBuilder.start();

        } catch (IOException exception) {

            return new ProcessExecutionResult(
                    -1,
                    "Unable to start GCC: "
                            + exception.getMessage());
        }

        CompletableFuture<String> outputFuture =
                readOutputAsync(
                        process);

        boolean finished =
                process.waitFor(
                        COMMAND_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS);

        if (!finished) {

            process.destroyForcibly();

            String output =
                    getProcessOutput(
                            outputFuture);

            return new ProcessExecutionResult(
                    -1,
                    appendMessage(
                            output,
                            "GCC command timed out."));
        }

        int exitCode =
                process.exitValue();

        String output =
                getProcessOutput(
                        outputFuture);

        return new ProcessExecutionResult(
                exitCode,
                output);
    }

    /**
     * Reads GCC output asynchronously to prevent
     * the process pipe from becoming blocked.
     */
    private static CompletableFuture<String>
            readOutputAsync(
                    Process process) {

        return CompletableFuture
                .supplyAsync(
                        () -> {

                            try (
                                InputStream input =
                                        process
                                                .getInputStream()
                            ) {

                                return new String(
                                        input.readAllBytes(),
                                        StandardCharsets.UTF_8)
                                        .trim();

                            } catch (IOException exception) {

                                return "Unable to read GCC output: "
                                        + exception.getMessage();
                            }
                        });
    }

    /**
     * Obtains asynchronously captured command output.
     */
    private static String getProcessOutput(
            CompletableFuture<String> outputFuture) {

        try {

            return outputFuture.get(
                    OUTPUT_TIMEOUT_SECONDS,
                    TimeUnit.SECONDS);

        } catch (InterruptedException exception) {

            Thread.currentThread()
                    .interrupt();

            return "GCC output reading was interrupted.";

        } catch (ExecutionException
                | TimeoutException exception) {

            return "Unable to retrieve GCC output.";
        }
    }

    // =========================================================
    // PATH RESOLUTION
    // =========================================================

    /**
     * Resolves an Eclipse file to its absolute
     * filesystem location.
     */
    private static Path resolveFileLocation(
            IFile file) {

        if (file == null
                || file.getLocation() == null) {

            return null;
        }

        return file
                .getLocation()
                .toFile()
                .toPath()
                .toAbsolutePath()
                .normalize();
    }

    /**
     * Resolves an Eclipse project to its absolute
     * filesystem location.
     */
    private static Path resolveProjectLocation(
            IProject project) {

        if (project == null
                || project.getLocation() == null) {

            return null;
        }

        return project
                .getLocation()
                .toFile()
                .toPath()
                .toAbsolutePath()
                .normalize();
    }

    // =========================================================
    // MESSAGE HELPERS
    // =========================================================

    /**
     * Appends a message while preserving existing
     * GCC output.
     */
    private static String appendMessage(
            String current,
            String additional) {

        if (current == null
                || current.isBlank()) {

            return additional;
        }

        return current
                + System.lineSeparator()
                + additional;
    }

    // =========================================================
    // PROJECT VALIDATION
    // =========================================================

    /**
     * Ensures that GCC operations receive an
     * accessible Eclipse project.
     */
    private static void validateProject(
            IProject project)
            throws CoreException {

        if (project == null
                || !project.isAccessible()) {

            throw new CoreException(
                    Status.error(
                            "GCC execution requires an "
                                    + "accessible Eclipse project."));
        }
    }

    // =========================================================
    // STAGE 20.5 / 20.8 RESULTS
    // =========================================================

    /**
     * Result of checking one C source file.
     */
    public record FileCheckResult(
            IFile file,
            boolean success,
            int exitCode,
            List<String> command,
            String output) {
    }

    /**
     * Result of checking all C source files
     * in one SIWA project.
     */
    public record ProjectCheckResult(
            boolean executed,
            boolean success,
            Path compiler,
            List<FileCheckResult> fileResults,
            String message) {

        public int checkedFiles() {

            return fileResults.size();
        }

        public long failedFiles() {

            return fileResults
                    .stream()
                    .filter(
                            result ->
                                    !result.success())
                    .count();
        }
    }

    // =========================================================
    // STAGE 20.7 / 20.8 / 20.13 RESULTS
    // =========================================================

    /**
     * Result of compiling one C source into
     * one object file.
     */
    public record ObjectBuildResult(
            IFile sourceFile,
            Path objectFile,
            boolean success,
            int exitCode,
            List<String> command,
            String output) {
    }

    /**
     * Result of object generation for an
     * entire SIWA project.
     */
    public record ProjectObjectBuildResult(
            boolean executed,
            boolean success,
            Path compiler,
            List<ObjectBuildResult> fileResults,
            String message) {

        public int processedFiles() {

            return fileResults.size();
        }

        public long generatedFiles() {

            return fileResults
                    .stream()
                    .filter(
                            ObjectBuildResult::success)
                    .count();
        }

        public long failedFiles() {

            return fileResults
                    .stream()
                    .filter(
                            result ->
                                    !result.success())
                    .count();
        }
    }

    // =========================================================
    // STAGE 20.9 / 20.10 / 20.13 RESULTS
    // =========================================================

    /**
     * Result of compiling the generated
     * SIWA startup Assembly source.
     */
    public record StartupBuildResult(
            Path sourceFile,
            Path objectFile,
            boolean success,
            int exitCode,
            List<String> command,
            String output) {
    }

    /**
     * Result of generating one complete
     * SIWA bare-metal ELF image.
     *
     * Contains the results of:
     *
     * - C object generation
     * - DWARF generation
     * - startup generation/compilation
     * - libgcc software runtime linking
     * - final linking
     */
    public record ProjectElfBuildResult(
            boolean executed,
            boolean success,
            Path compiler,
            RuntimeFiles runtimeFiles,
            ProjectObjectBuildResult objectBuild,
            StartupBuildResult startupBuild,
            List<String> linkCommand,
            int linkExitCode,
            String linkOutput,
            String message) {
    }

    // =========================================================
    // INTERNAL RESULT
    // =========================================================

    /**
     * Internal representation of one external
     * process execution.
     */
    private record ProcessExecutionResult(
            int exitCode,
            String output) {
    }
}