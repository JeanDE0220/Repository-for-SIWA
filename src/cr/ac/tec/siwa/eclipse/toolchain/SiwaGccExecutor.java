/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.toolchain;

import java.io.IOException;
import java.io.InputStream;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;

/**
 * Executes the configured RISC-V GCC toolchain
 * for SIWA projects.
 *
 * Stage 20.5:
 *
 * This stage performs a real GCC syntax check
 * over C source files using:
 *
 * -std=gnu11
 * -ffreestanding
 * -fsyntax-only
 *
 * Object files are intentionally not generated
 * yet. Object generation is handled in Stage 20.7.
 *
 * ISA and ABI flags are also intentionally deferred
 * to Stage 20.8.
 */
public final class SiwaGccExecutor {

    private static final long COMMAND_TIMEOUT_SECONDS =
            30;

    private static final long OUTPUT_TIMEOUT_SECONDS =
            5;

    private SiwaGccExecutor() {
        // Utility class.
    }

    /**
     * Executes GCC syntax checking for every
     * C source file contained in the project.
     *
     * @param project SIWA Eclipse project
     * @return complete GCC check result
     * @throws CoreException if project/toolchain
     *         information cannot be accessed
     * @throws InterruptedException if execution
     *         is interrupted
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
     * Collects every .c source file from the
     * selected project.
     */
    private static List<IFile> collectCFiles(
            IProject project)
            throws CoreException {

        List<IFile> files =
                new ArrayList<>();

        project.accept(
                resource -> {

                    /*
                     * Ignore derived resources.
                     */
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
     * Returns true for C source files.
     */
    private static boolean isCSourceFile(
            IFile file) {

        String extension =
                file.getFileExtension();

        return extension != null
                && extension.equalsIgnoreCase(
                        "c");
    }

    /**
     * Executes GCC for one C source file.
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
                    "Unable to resolve the source file "
                            + "location.");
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

        List<String> command =
                List.of(
                        compiler.toString(),
                        "-std=gnu11",
                        "-ffreestanding",
                        "-fsyntax-only",
                        "-I",
                        projectDirectory.toString(),
                        source.toString());

        ProcessBuilder processBuilder =
                new ProcessBuilder(
                        command);

        processBuilder.directory(
                projectDirectory
                        .toFile());

        /*
         * Merge stderr into stdout.
         *
         * Eclipse Console integration is intentionally
         * deferred to Stage 20.6.
         */
        processBuilder.redirectErrorStream(
                true);

        Process process;

        try {

            process =
                    processBuilder.start();

        } catch (IOException exception) {

            return new FileCheckResult(
                    file,
                    false,
                    -1,
                    command,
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

            return new FileCheckResult(
                    file,
                    false,
                    -1,
                    command,
                    appendMessage(
                            output,
                            "GCC command timed out."));
        }

        int exitCode =
                process.exitValue();

        String output =
                getProcessOutput(
                        outputFuture);

        boolean success =
                exitCode == 0;

        if (success
                && output.isBlank()) {

            output =
                    "GCC completed without diagnostics.";
        }

        return new FileCheckResult(
                file,
                success,
                exitCode,
                command,
                output);
    }

    /**
     * Reads process output on another thread so
     * GCC cannot block because its output pipe
     * becomes full.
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
     * Retrieves asynchronous process output.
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

    /**
     * Resolves one workspace file to its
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
     * Resolves the project root directory.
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

    /**
     * Appends an additional message to command
     * output without losing previous diagnostics.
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

    /**
     * Validates project access.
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

    /**
     * Result for one source file.
     */
    public record FileCheckResult(
            IFile file,
            boolean success,
            int exitCode,
            List<String> command,
            String output) {
    }

    /**
     * Result for an entire project.
     */
    public record ProjectCheckResult(
            boolean executed,
            boolean success,
            Path compiler,
            List<FileCheckResult> fileResults,
            String message) {

        /**
         * Number of checked files.
         */
        public int checkedFiles() {

            return fileResults.size();
        }

        /**
         * Number of failed files.
         */
        public long failedFiles() {

            return fileResults
                    .stream()
                    .filter(
                            result ->
                                    !result.success())
                    .count();
        }
    }
}
