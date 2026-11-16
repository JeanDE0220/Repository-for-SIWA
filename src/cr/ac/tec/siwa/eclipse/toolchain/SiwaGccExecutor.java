/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Ejecuta la cadena de herramientas RISC-V GCC configurada para proyectos SIWA.
 *
 * Sus responsabilidades comprenden:
 *
 * - comprobación sintáctica real mediante GCC;
 * - generación de objetos a partir de fuentes C y Assembly externos;
 * - aplicación de ISA y ABI definidas por el perfil arquitectónico central;
 * - generación del ELF bare-metal mediante objetos, startup.S y linker.ld;
 * - enlace explícito de libgcc cuando se requieren auxiliares de software;
 * - generación y conservación de metadatos DWARF en el ELF final.
 *
 * La configuración arquitectónica no se codifica directamente aquí. Se obtiene de:
 *
 * resources/siwa/architecture.json
 * ↓
 * SiwaArchitecture
 * ↓
 * SiwaGccExecutor
 *
 * El objetivo SIWA verificado utiliza:
 *
 * -march=rv32i_zicsr
 * -mabi=ilp32
 */
public final class SiwaGccExecutor {

    /**
     * Límites temporales de los procesos GCC/binutils y de la lectura
     * asíncrona de su salida.
     */
    private static final long COMMAND_TIMEOUT_SECONDS =
            30;

    private static final long OUTPUT_TIMEOUT_SECONDS =
            5;

    private SiwaGccExecutor() {
        // Clase utilitaria; no debe instanciarse.
    }

    // =========================================================
    // OBJETIVO GCC DE SIWA
    // =========================================================

    /**
     * Obtiene el argumento GCC -march definido por el perfil arquitectónico
     * central de SIWA.
     *
     * El valor de arquitectura no se duplica en esta clase.
     *
     * Ejemplo:
     *
     * -march=rv32i_zicsr
     *
     * @return argumento -march para la línea de comandos de GCC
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
     * Obtiene el argumento GCC -mabi definido por el perfil arquitectónico
     * central de SIWA.
     *
     * architecture.json almacena:
     *
     * ILP32
     *
     * GCC espera:
     *
     * -mabi=ilp32
     *
     * @return argumento ABI para la línea de comandos de GCC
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
    // COMPROBACIÓN SINTÁCTICA CON GCC
    // =========================================================

    /**
     * Ejecuta la comprobación sintáctica de GCC para cada archivo fuente C
     * del proyecto.
     *
     * No genera archivos objeto y utiliza la misma ISA y ABI empleadas
     * posteriormente durante la compilación y el enlazado.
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
     * Ejecuta -fsyntax-only para un archivo C.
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
    // CONFIGURACIÓN DE GENERACIÓN DE OBJETOS
    // GENERACIÓN DE ARCHIVOS OBJETO
    // =========================================================

    /**
     * Compila cada fuente C o Assembly externo del proyecto en su archivo objeto
     * correspondiente e incluye metadatos DWARF mediante -g.
     *
     * Ejemplo:
     *
     * main.c -> main.o
     *
     * Los objetos se generan junto a sus respectivos archivos fuente.
     *
     * @param project proyecto SIWA de Eclipse
     * @return resultado de generación de objetos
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
         * Los archivos C y Assembly externos son entradas para la generación
         * de objetos. GCC Check permanece limitado a C.
         *
         * El startup.S generado en .siwa/build se excluye del recolector y se
         * compila por separado durante la generación del ELF.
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
         * GCC crea los archivos directamente en disco.
         *
         * Eclipse debe actualizar su modelo de recursos para que los archivos .o
         * generados aparezcan en Project Explorer.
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
     * Compila una fuente C o Assembly en un archivo objeto.
     *
     * Se habilita -g para producir metadatos DWARF; el código máquina generado
     * continúa utilizando el perfil definido mediante -march y -mabi.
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
         * Elimina primero el objeto anterior para evitar que un .o obsoleto
         * permanezca disponible si la nueva compilación falla.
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
         * Las opciones exclusivas de C no deben enviarse a fuentes Assembly.
         *
         * GCC selecciona assembler-with-cpp para .S y assembler para .s.
         * Se conservan -g, ISA, ABI, rutas de inclusión y nombre de salida.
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
         * Una compilación fallida no debe dejar un objeto que pueda confundirse con una construcción actual válida.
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
     * Construye la ruta del archivo objeto de salida.
     *
     * Ejemplo:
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
    // CONFIGURACIÓN DE GENERACIÓN DEL ELF SIWA
    // GENERACIÓN DEL ELF SIWA
    // =========================================================

    /**
     * Construye un ELF bare-metal completo de SIWA.
     *
     * Flujo:
     *
     * fuentes C/Assembly
     * ->
     * archivos objeto con DWARF
     *
     * startup.S generado
     * ->
     * startup.o con DWARF
     *
     * objetos + startup.o + linker.ld + libgcc
     * ->
     * program.elf
     *
     * También se genera program.map para inspección y depuración. libgcc se
     * enlaza explícitamente porque ciertas operaciones enteras pueden requerir
     * auxiliares de software al compilar rv32i sin la extensión RISC-V M.
     * La información DWARF de los objetos se conserva en el ELF final.
     *
     * @param project proyecto SIWA de Eclipse
     * @return resultado completo de construcción del ELF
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
        // PASO 1:
        // Construir todos los archivos objeto del proyecto.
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
        // PASO 2:
        // Generar startup.S y linker.ld.
        // -----------------------------------------------------

        RuntimeFiles runtimeFiles =
                SiwaBareMetalRuntimeGenerator
                        .prepare(
                                project);

        /*
         * Elimina salidas generadas obsoletas antes de iniciar una nueva
         * construcción del ELF.
         *
         * startup.S y linker.ld permanecen porque acaban de regenerarse.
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
        // PASO 3:
        // Compilar el startup.S generado con información DWARF.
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
                         * Genera metadatos DWARF para startup.S.
                         *
                         * Esto permite asociar posteriormente las direcciones de _start y del
                         * código de arranque generado con líneas fuente.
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
         * Si falla la compilación del startup, el enlazado no puede continuar.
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

                // Conserva el fallo original de compilación del startup.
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
        // PASO 4:
        // Enlazar startup.o, los objetos del proyecto y libgcc.
        // -----------------------------------------------------

        List<String> linkCommand =
                new ArrayList<>();

        linkCommand.add(
                compiler.toString());

        /*
         * Utiliza exactamente el mismo perfil objetivo empleado para compilar C y startup.
         */
        linkCommand.add(
                marchFlag);

        linkCommand.add(
                abiFlag);

        /*
         * SIWA utiliza un entorno bare-metal freestanding.
         *
         * No existe un arranque estándar de sistema operativo ni un runtime libc
         * asociado con el procesador.
         */
        linkCommand.add(
                "-nostdlib");

        linkCommand.add(
                "-nostartfiles");

        /*
         * Utiliza únicamente el script de enlazado generado a partir de SiwaArchitecture.
         */
        linkCommand.add(
                "-Wl,-T,"
                        + runtimeFiles
                                .linkerScript()
                                .toString());

        /*
         * Genera un mapa del enlazador.
         *
         * El mapa se utiliza para validar memoria, inspeccionar símbolos y revisar
         * la organización del ELF, además de apoyar el mapeo entre líneas y PC.
         */
        linkCommand.add(
                "-Wl,-Map,"
                        + runtimeFiles
                                .mapFile()
                                .toString());

        /*
         * Evita una nota build-id innecesaria en la imagen bare-metal de SIWA.
         */
        linkCommand.add(
                "-Wl,--build-id=none");

        /*
         * ELF ejecutable final.
         */
        linkCommand.add(
                "-o");

        linkCommand.add(
                runtimeFiles
                        .elfFile()
                        .toString());

        /*
         * El startup se enlaza primero para que _start forme parte de la imagen final.
         */
        linkCommand.add(
                runtimeFiles
                        .startupObject()
                        .toString());

        /*
         * Añade cada objeto generado correctamente para el proyecto.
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
         * El perfil de hardware de SIWA no implementa la extensión RISC-V M.
         *
         * Por ello, GCC puede transformar multiplicación, división y residuo
         * enteros en funciones auxiliares proporcionadas por libgcc.
         *
         * Entre los auxiliares RV32 habituales se encuentran:
         *
         * __mulsi3
         * __divsi3
         * __udivsi3
         * __modsi3
         * __umodsi3
         *
         * IMPORTANTE:
         *
         * -lgcc se añade deliberadamente después de los objetos de la aplicación.
         * Como libgcc es un archivo estático, el enlazador extrae sus miembros para
         * resolver referencias no resueltas que ya hayan aparecido.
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
         * Un enlazado fallido no debe dejar salidas obsoletas que puedan confundirse con el programa actual.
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
         * Actualiza Eclipse porque startup.o, program.elf y program.map se crean directamente mediante GCC/ld.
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
    // RECOLECCIÓN DE FUENTES
    // =========================================================

    /**
     * Recolecta todos los archivos fuente .c no derivados del proyecto de Eclipse.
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
     * Recolecta las fuentes utilizadas para generar objetos.
     *
     * No compila los artefactos generados bajo .siwa: startup.S ya se compila
     * explícitamente mediante buildElf().
     *
     * collectCFiles() permanece separado porque GCC Check analiza únicamente C.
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
     * Los objetos del usuario se generan desde archivos .c, .S y .s; la extensión original se conserva en disco.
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
     * Determina si un archivo de Eclipse corresponde a una fuente C.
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
    // EJECUCIÓN DE PROCESOS
    // =========================================================

    /**
     * Ejecuta un comando externo y captura stdout y stderr combinados.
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
         * stderr y stdout se combinan para presentar juntos todos los diagnósticos de GCC.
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
     * Lee la salida de GCC de forma asíncrona para evitar que se bloquee la tubería del proceso.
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
     * Obtiene la salida capturada de forma asíncrona.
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
    // RESOLUCIÓN DE RUTAS
    // =========================================================

    /**
     * Resuelve un archivo de Eclipse a su ubicación absoluta en el sistema de archivos.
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
     * Resuelve un proyecto de Eclipse a su ubicación absoluta en el sistema de archivos.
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
    // UTILIDADES DE MENSAJES
    // =========================================================

    /**
     * Añade un mensaje conservando la salida existente de GCC.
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
    // VALIDACIÓN DEL PROYECTO
    // =========================================================

    /**
     * Comprueba que las operaciones GCC reciban un proyecto de Eclipse accesible.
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
    // RESULTADOS DE LA COMPROBACIÓN GCC
    // =========================================================

    /**
     * Resultado de comprobar un archivo fuente C.
     */
    public record FileCheckResult(
            IFile file,
            boolean success,
            int exitCode,
            List<String> command,
            String output) {
    }

    /**
     * Resultado de comprobar todos los archivos fuente C de un proyecto SIWA.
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
    // RESULTADOS DE LA GENERACIÓN DE OBJETOS
    // =========================================================

    /**
     * Resultado de compilar una fuente C o Assembly en un archivo objeto.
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
     * Resultado de la generación de objetos para un proyecto SIWA completo.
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
    // RESULTADOS DE LA GENERACIÓN DEL ELF SIWA
    // =========================================================

    /**
     * Resultado de compilar el código Assembly de arranque generado por SIWA.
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
     * Resultado de generar una imagen ELF bare-metal completa de SIWA.
     *
     * Incluye los resultados de:
     *
     * - generación de objetos;
     * - generación de DWARF;
     * - generación y compilación del startup;
     * - enlace del runtime de software libgcc;
     * - enlazado final.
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
    // RESULTADO INTERNO
    // =========================================================

    /**
     * Representación interna de la ejecución de un proceso externo.
     */
    private record ProcessExecutionResult(
            int exitCode,
            String output) {
    }
}