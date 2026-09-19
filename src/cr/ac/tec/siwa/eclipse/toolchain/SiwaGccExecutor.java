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

/**
 * Executes the configured RISC-V GCC toolchain
 * for SIWA projects.
 *
 * Stage 20.5:
 * Performs real GCC syntax checking.
 *
 * Stage 20.7:
 * Generates object files from C source files.
 *
 * Stage 20.8:
 * Applies the GCC ISA and ABI defined by the
 * central SIWA architecture profile.
 *
 * The target configuration is NOT hardcoded here.
 *
 * It is obtained from:
 *
 * resources/siwa/architecture.json
 *              ↓
 * SiwaArchitecture
 *              ↓
 * SiwaGccExecutor
 *
 * Current verified SIWA target:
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
     * The value itself is not duplicated in Java.
     *
     * Example current profile:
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
     * Stage 20.8:
     *
     * The check is performed using the same ISA
     * and ABI configuration that will later be used
     * for object generation.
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
     *
     * Stage 20.8 target flags are included:
     *
     * -march=<architecture profile>
     * -mabi=<architecture profile>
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

        /*
         * Stage 20.8:
         *
         * The target architecture comes directly
         * from the central SIWA architecture model.
         */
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
    // STAGE 20.7 / 20.8 - OBJECT FILE GENERATION
    // =========================================================

    /**
     * Compiles every C source file in the project
     * into a corresponding object file.
     *
     * Example:
     *
     * main.c -> main.o
     *
     * Object files are generated next to their
     * corresponding source files.
     *
     * Stage 20.8:
     *
     * Object files are explicitly generated for the
     * ISA and ABI declared by the central SIWA
     * architecture profile.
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

        List<IFile> cFiles =
                collectCFiles(
                        project);

        if (cFiles.isEmpty()) {

            return new ProjectObjectBuildResult(
                    false,
                    false,
                    compiler,
                    List.of(),
                    "No C source files were found "
                            + "in the project.");
        }

        List<ObjectBuildResult> results =
                new ArrayList<>();

        for (IFile file : cFiles) {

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
     * Compiles one C file into one object file.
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
         * Stage 20.8 command:
         *
         * GCC
         *   -std=gnu11
         *   -ffreestanding
         *   -march=<SIWA ISA>
         *   -mabi=<SIWA ABI>
         *   -c source.c
         *   -o source.o
         *
         * Current verified architecture profile
         * resolves to:
         *
         * -march=rv32i_zicsr
         * -mabi=ilp32
         *
         * These literal values are intentionally
         * not hardcoded in this class.
         */
        List<String> command =
                List.of(
                        compiler.toString(),
                        "-std=gnu11",
                        "-ffreestanding",
                        marchFlag,
                        abiFlag,
                        "-I",
                        projectDirectory.toString(),
                        "-c",
                        source.toString(),
                        "-o",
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
     * Obtains the asynchronously captured output.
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
     * Resolves an Eclipse file to an absolute
     * filesystem path.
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
     * Resolves the Eclipse project to an absolute
     * filesystem directory.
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
    // STAGE 20.7 / 20.8 RESULTS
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