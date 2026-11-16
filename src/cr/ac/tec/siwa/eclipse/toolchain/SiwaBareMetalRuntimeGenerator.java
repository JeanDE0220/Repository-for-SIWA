/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.toolchain;

import java.io.IOException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;

import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion.RegionType;

/**
 * Genera los archivos de runtime bare-metal de SIWA utilizados durante
 * el enlazado con GCC.
 *
 * Archivos generados:
 *
 * .siwa/build/startup.S
 * .siwa/build/linker.ld
 *
 * IMPORTANTE:
 *
 * Las direcciones arquitectónicas no están codificadas directamente
 * en esta clase. Los rangos de instrucciones y datos se obtienen del
 * modelo central SiwaArchitecture.
 */
public final class SiwaBareMetalRuntimeGenerator {

    /**
     * Tamaño inicial reservado para la pila.
     *
     * Es una política del runtime y no una dirección arquitectónica.
     */
    public static final long DEFAULT_STACK_SIZE_BYTES =
            1024L;

    /**
     * Nombres de directorios y artefactos generados por el runtime.
     * Se mantienen centralizados para evitar divergencias de rutas.
     */
    private static final String SIWA_DIRECTORY =
            ".siwa";

    private static final String BUILD_DIRECTORY =
            "build";

    private static final String STARTUP_FILENAME =
            "startup.S";

    private static final String LINKER_FILENAME =
            "linker.ld";

    private static final String STARTUP_OBJECT_FILENAME =
            "startup.o";

    private static final String ELF_FILENAME =
            "program.elf";

    private static final String MAP_FILENAME =
            "program.map";

    private SiwaBareMetalRuntimeGenerator() {
        // Clase utilitaria; no debe instanciarse.
    }

    // =========================================================
    // API PÚBLICA
    // =========================================================

    /**
     * Genera el archivo de arranque y el script de enlazado de SIWA para
     * el proyecto indicado.
     *
     * @param project proyecto SIWA de Eclipse
     * @return ubicaciones de los archivos de runtime generados
     * @throws CoreException si la generación falla
     */
    public static RuntimeFiles prepare(
            IProject project)
            throws CoreException {

        validateProject(
                project);

        Path projectDirectory =
                project
                        .getLocation()
                        .toFile()
                        .toPath()
                        .toAbsolutePath()
                        .normalize();

        Path buildDirectory =
                projectDirectory
                        .resolve(
                                SIWA_DIRECTORY)
                        .resolve(
                                BUILD_DIRECTORY);

        Path startupSource =
                buildDirectory
                        .resolve(
                                STARTUP_FILENAME);

        Path linkerScript =
                buildDirectory
                        .resolve(
                                LINKER_FILENAME);

        Path startupObject =
                buildDirectory
                        .resolve(
                                STARTUP_OBJECT_FILENAME);

        Path elfFile =
                buildDirectory
                        .resolve(
                                ELF_FILENAME);

        Path mapFile =
                buildDirectory
                        .resolve(
                                MAP_FILENAME);

        SiwaMemoryRegion instructionRegion =
                findRequiredRegion(
                        RegionType.INSTRUCTION_LOCAL);

        SiwaMemoryRegion dataRegion =
                findRequiredRegion(
                        RegionType.DATA_LOCAL);

        validateMemoryLayout(
                instructionRegion,
                dataRegion);

        String startupContent =
                generateStartup();

        String linkerContent =
                generateLinkerScript(
                        instructionRegion,
                        dataRegion);

        try {

            Files.createDirectories(
                    buildDirectory);

            Files.writeString(
                    startupSource,
                    startupContent,
                    StandardCharsets.UTF_8);

            Files.writeString(
                    linkerScript,
                    linkerContent,
                    StandardCharsets.UTF_8);

        } catch (IOException exception) {

            throw new CoreException(
                    Status.error(
                            "Unable to generate SIWA bare-metal "
                                    + "runtime files.",
                            exception));
        }

        /*
         * Los archivos se crean directamente en disco.
         *
         * Se actualiza Eclipse para que queden visibles en Project Explorer.
         */
        project.refreshLocal(
                IResource.DEPTH_INFINITE,
                null);

        return new RuntimeFiles(
                buildDirectory,
                startupSource,
                linkerScript,
                startupObject,
                elfFile,
                mapFile,
                DEFAULT_STACK_SIZE_BYTES);
    }

    // =========================================================
    // STARTUP.S
    // =========================================================

    /**
     * Genera el código fuente de arranque de SIWA.
     *
     * No se incluyen direcciones arquitectónicas directamente.
     * __stack_top, __bss_start y __bss_end son proporcionados por linker.ld.
     */
    private static String generateStartup() {

        return """
                /*
                 * Auto-generated SIWA bare-metal startup.
                 *
                 * Do not edit manually.
                 *
                 * Generated by:
                 * SiwaBareMetalRuntimeGenerator
                 */

                .section .text.startup
                .globl _start
                .align 2
                .option norvc

                _start:

                    /*
                     * Initialize the stack pointer.
                     *
                     * __stack_top is supplied by linker.ld.
                     *
                     * The value itself is one byte beyond the
                     * DATA region. It is never accessed directly.
                     *
                     * GCC decrements SP before storing stack data.
                     */
                    la sp, __stack_top

                    /*
                     * Clear .bss.
                     *
                     * linker.ld guarantees 4-byte alignment.
                     */
                    la t0, __bss_start
                    la t1, __bss_end

                .Lzero_bss:

                    bgeu t0, t1, .Lcall_main

                    sw zero, 0(t0)

                    addi t0, t0, 4

                    j .Lzero_bss

                .Lcall_main:

                    /*
                     * Enter the user C program.
                     */
                    call main

                .Lhalt:

                    /*
                     * SIWA currently has no operating system
                     * environment to return to.
                     *
                     * If main() returns, remain here.
                     */
                    j .Lhalt
                """;
    }

    // =========================================================
    // LINKER.LD
    // =========================================================

    /**
     * Genera el script de enlazado a partir de la arquitectura
     * central de memoria de SIWA.
     */
    private static String generateLinkerScript(
            SiwaMemoryRegion instructionRegion,
            SiwaMemoryRegion dataRegion) {

        long instructionStart =
                instructionRegion
                        .getStartAddress();

        long instructionLength =
                calculateRegionSize(
                        instructionRegion);

        long dataStart =
                dataRegion
                        .getStartAddress();

        long dataLength =
                calculateRegionSize(
                        dataRegion);

        return """
                /*
                 * Auto-generated SIWA linker script.
                 *
                 * Do not edit manually.
                 *
                 * Memory ranges are generated from
                 * SiwaArchitecture.
                 */

                OUTPUT_ARCH(riscv)

                ENTRY(_start)

                MEMORY
                {
                    INSTRUCTION (rx) :
                        ORIGIN = %s,
                        LENGTH = %s

                    DATA (rw) :
                        ORIGIN = %s,
                        LENGTH = %s
                }

                /*
                 * Initial runtime stack reservation.
                 *
                 * This is a software policy and can later
                 * become project-configurable.
                 */
                __stack_size = %s;

                SECTIONS
                {
                    /*
                     * Executable code belongs exclusively
                     * to the SIWA instruction region.
                     */
                    .text :
                    {
                        . = ALIGN(4);

                        __text_start = .;

                        KEEP(*(.text.startup))

                        *(.text)
                        *(.text.*)

                        . = ALIGN(4);

                        __text_end = .;

                    } > INSTRUCTION


                    /*
                     * Read-only C data still belongs to
                     * architectural DATA memory on SIWA.
                     */
                    .rodata :
                    {
                        . = ALIGN(4);

                        __rodata_start = .;

                        *(.rodata)
                        *(.rodata.*)

                        . = ALIGN(4);

                        __rodata_end = .;

                    } > DATA


                    /*
                     * Initialized writable data.
                     */
                    .data :
                    {
                        . = ALIGN(4);

                        __data_start = .;

                        *(.data)
                        *(.data.*)

                        *(.sdata)
                        *(.sdata.*)

                        . = ALIGN(4);

                        __data_end = .;

                    } > DATA


                    /*
                     * Zero-initialized data.
                     *
                     * startup.S clears this range before
                     * main() is called.
                     */
                    .bss (NOLOAD) :
                    {
                        . = ALIGN(4);

                        __bss_start = .;

                        *(.bss)
                        *(.bss.*)

                        *(.sbss)
                        *(.sbss.*)

                        *(COMMON)

                        . = ALIGN(4);

                        __bss_end = .;

                    } > DATA


                    /*
                     * Stack grows downward.
                     *
                     * __stack_top equals one byte beyond
                     * the DATA range.
                     *
                     * This is valid because SP itself is
                     * not dereferenced at __stack_top.
                     * GCC decrements it before stores.
                     */
                    __stack_top =
                        ORIGIN(DATA) + LENGTH(DATA);

                    __stack_limit =
                        __stack_top - __stack_size;


                    /*
                     * Ensure the stack starts on the
                     * RISC-V ABI required 16-byte boundary.
                     */
                    ASSERT(
                        ((__stack_top & 0xF) == 0),
                        "SIWA stack top is not 16-byte aligned."
                    )


                    /*
                     * Prevent statically allocated data
                     * from colliding with the reserved stack.
                     */
                    ASSERT(
                        (__bss_end <= __stack_limit),
                        "SIWA DATA overflow: static data collides with reserved stack."
                    )


                    /*
                     * These sections are not required by
                     * the current freestanding SIWA runtime.
                     */
                    /DISCARD/ :
                    {
                        *(.eh_frame)
                        *(.eh_frame.*)
                    }
                }
                """
                .formatted(
                        formatAddress(
                                instructionStart),
                        formatLength(
                                instructionLength),
                        formatAddress(
                                dataStart),
                        formatLength(
                                dataLength),
                        formatLength(
                                DEFAULT_STACK_SIZE_BYTES));
    }

    // =========================================================
    // ARQUITECTURA
    // =========================================================

    /**
     * Localiza una región arquitectónica obligatoria.
     */
    private static SiwaMemoryRegion findRequiredRegion(
            RegionType regionType)
            throws CoreException {

        SiwaMemoryRegion region =
                SiwaArchitecture
                        .getInstance()
                        .getMemoryRegions()
                        .stream()
                        .filter(candidate ->
                                candidate.getRegionType()
                                        == regionType)
                        .findFirst()
                        .orElse(null);

        if (region == null) {

            throw new CoreException(
                    Status.error(
                            "The SIWA architecture profile does "
                                    + "not define required memory "
                                    + "region "
                                    + regionType
                                    + "."));
        }

        return region;
    }

    /**
     * Valida la información arquitectónica necesaria para el runtime bare-metal.
     */
    private static void validateMemoryLayout(
            SiwaMemoryRegion instructionRegion,
            SiwaMemoryRegion dataRegion)
            throws CoreException {

        long instructionSize =
                calculateRegionSize(
                        instructionRegion);

        long dataSize =
                calculateRegionSize(
                        dataRegion);

        if (instructionSize <= 0) {

            throw new CoreException(
                    Status.error(
                            "SIWA instruction region has "
                                    + "an invalid size."));
        }

        if (dataSize <= 0) {

            throw new CoreException(
                    Status.error(
                            "SIWA data region has "
                                    + "an invalid size."));
        }

        if (dataSize
                <= DEFAULT_STACK_SIZE_BYTES) {

            throw new CoreException(
                    Status.error(
                            "SIWA DATA region is too small "
                                    + "for the configured stack "
                                    + "reservation."));
        }

        long stackTop =
                dataRegion
                        .getDeclaredEnd()
                        + 1L;

        /*
         * Requisito de alineamiento de pila de la ABI RISC-V ILP32.
         */
        if ((stackTop & 0xFL) != 0L) {

            throw new CoreException(
                    Status.error(
                            "SIWA DATA upper boundary does not "
                                    + "provide a 16-byte aligned "
                                    + "stack top."));
        }

        if (!instructionRegion.isExecutable()) {

            throw new CoreException(
                    Status.error(
                            "SIWA INSTRUCTION_LOCAL region "
                                    + "is not executable."));
        }

        if (!dataRegion.isReadable()
                || !dataRegion.isWritable()) {

            throw new CoreException(
                    Status.error(
                            "SIWA DATA_LOCAL region must be "
                                    + "readable and writable."));
        }
    }

    /**
     * Calcula el tamaño declarado arquitectónicamente para una región.
     */
    private static long calculateRegionSize(
            SiwaMemoryRegion region) {

        return region
                .getDeclaredEnd()
                - region
                        .getStartAddress()
                + 1L;
    }

    // =========================================================
    // VALIDACIÓN DEL PROYECTO
    // =========================================================

    private static void validateProject(
            IProject project)
            throws CoreException {

        if (project == null
                || !project.isAccessible()) {

            throw new CoreException(
                    Status.error(
                            "SIWA runtime generation requires "
                                    + "an accessible Eclipse project."));
        }

        if (project.getLocation() == null) {

            throw new CoreException(
                    Status.error(
                            "Unable to resolve the SIWA project "
                                    + "filesystem location."));
        }
    }

    // =========================================================
    // FORMATO
    // =========================================================

    private static String formatAddress(
            long value) {

        return String.format(
                "0x%08X",
                value);
    }

    private static String formatLength(
            long value) {

        return String.format(
                "0x%X",
                value);
    }

    // =========================================================
    // RESULTADO
    // =========================================================

    /**
     * Ubicaciones de archivo utilizadas por el flujo GCC/enlazador bare-metal de SIWA.
     */
    public record RuntimeFiles(
            Path buildDirectory,
            Path startupSource,
            Path linkerScript,
            Path startupObject,
            Path elfFile,
            Path mapFile,
            long stackSizeBytes) {
    }
}