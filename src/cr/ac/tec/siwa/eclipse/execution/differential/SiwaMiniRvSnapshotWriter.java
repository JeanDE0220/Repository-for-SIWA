/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import java.io.IOException;
import java.io.InputStream;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import java.time.OffsetDateTime;

import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

import org.eclipse.core.resources.IProject;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionException;

import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvSession;
import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvSession.NativeState;

/**
 * Persiste el estado arquitectónico producido por una ejecución real de
 * SIWA MiniRV.
 *
 * <p>El snapshot incluye identidad de los artefactos ejecutables, condición
 * de parada, PC, última instrucción, contadores, estado de trampa, CSR y los
 * 32 registros de propósito general. El resultado se almacena tanto en el
 * historial de snapshots como en la ubicación {@code latest} del proyecto.
 */
public final class SiwaMiniRvSnapshotWriter {

    /** Identificador de esquema utilizado por los snapshots MiniRV. */
    public static final String SCHEMA =
            "siwa-minirv-result";

    /** Versión del formato JSON generado. */
    public static final int VERSION =
            1;

    private static final int CSR_MSTATUS =
            0x300;

    private static final int CSR_MISA =
            0x301;

    private static final int CSR_MIE =
            0x304;

    private static final int CSR_MTVEC =
            0x305;

    private static final int CSR_MSCRATCH =
            0x340;

    private static final int CSR_MEPC =
            0x341;

    private static final int CSR_MCAUSE =
            0x342;

    private static final int CSR_MTVAL =
            0x343;

    private static final int CSR_MIP =
            0x344;

    /** Serializador JSON utilizado para guardar los snapshots. */
    private static final Gson GSON =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .serializeNulls()
                    .create();

    private SiwaMiniRvSnapshotWriter() {
    }

    /**
     * Captura y guarda el estado arquitectónico actual de una sesión MiniRV.
     *
     * @param project proyecto Eclipse propietario de la ejecución
     * @param session sesión MiniRV utilizada para obtener el estado y los CSR
     * @param registers registros de propósito general
     * @return rutas del snapshot histórico y de la copia más reciente
     * @throws SiwaExecutionException si faltan datos requeridos o no puede
     *         escribirse el resultado
     */
    public static SnapshotPaths write(
            IProject project,
            SiwaMiniRvSession session,
            Map<Integer, Long> registers)
            throws SiwaExecutionException {

        validate(
                project,
                session,
                registers);

        NativeState state =
                session.getLastNativeState();

        if (state == null) {

            throw new SiwaExecutionException(
                    "SIWA MiniRV no dispone de un estado "
                            + "arquitectónico para exportar.");
        }

        Path projectDirectory =
                project
                        .getLocation()
                        .toFile()
                        .toPath()
                        .toAbsolutePath()
                        .normalize();

        Path root =
                projectDirectory
                        .resolve(".siwa")
                        .resolve("minirv");

        Path snapshotsRoot =
                root.resolve(
                        "snapshots");

        Path latestDirectory =
                root.resolve(
                        "latest");

        String executionId =
                sanitizeExecutionId(
                        session.getId());

        Path snapshotDirectory =
                snapshotsRoot.resolve(
                        executionId);

        Path snapshotFile =
                snapshotDirectory.resolve(
                        "siwa-minirv-result.json");

        Path latestFile =
                latestDirectory.resolve(
                        "siwa-minirv-result.json");

        Map<String, Object> json =
                buildSnapshot(
                        project,
                        projectDirectory,
                        session,
                        state,
                        registers);

        try {

            Files.createDirectories(
                    snapshotDirectory);

            Files.createDirectories(
                    latestDirectory);

            Files.writeString(
                    snapshotFile,
                    GSON.toJson(
                            json),
                    StandardCharsets.UTF_8);

            Files.copy(
                    snapshotFile,
                    latestFile,
                    StandardCopyOption.REPLACE_EXISTING);

        } catch (IOException exception) {

            throw new SiwaExecutionException(
                    "No fue posible guardar el snapshot "
                            + "arquitectónico de SIWA MiniRV.",
                    exception);
        }

        return new SnapshotPaths(
                snapshotFile,
                latestFile);
    }

    /**
     * Construye el objeto de datos que será serializado como snapshot JSON.
     */
    private static Map<String, Object> buildSnapshot(
            IProject project,
            Path projectDirectory,
            SiwaMiniRvSession session,
            NativeState state,
            Map<Integer, Long> registers)
            throws SiwaExecutionException {

        Map<String, Object> root =
                new LinkedHashMap<>();

        root.put(
                "schema",
                SCHEMA);

        root.put(
                "version",
                VERSION);

        root.put(
                "backend",
                "siwa-minirv");

        root.put(
                "project",
                project.getName());

        root.put(
                "executionId",
                session.getId());

        root.put(
                "generatedAt",
                OffsetDateTime
                        .now()
                        .toString());

        root.put(
                "status",
                session
                        .getState()
                        .name());

        root.put(
                "stopReason",
                state.reason());

        root.put(
                "artifactIdentity",
                captureArtifactIdentity(
                        projectDirectory));

        root.put(
                "pc",
                formatUnsigned32(
                        state.pc()));

        root.put(
                "lastInstruction",
                formatUnsigned32(
                        state.lastInstruction()));

        root.put(
                "retiredInstructions",
                state.retiredInstructions());

        root.put(
                "mtime",
                state.mtime());

        root.put(
                "trapPending",
                state.trapPending());

        root.put(
                "csrs",
                captureCsrs(
                        session));

        root.put(
                "registers",
                captureRegisters(
                        registers));

        return root;
    }

    /**
     * Captura la identidad del ELF autoritativo y de la imagen binaria
     * mediante SHA-256.
     */
    private static Map<String, String> captureArtifactIdentity(
            Path projectDirectory)
            throws SiwaExecutionException {

        Path buildDirectory =
                projectDirectory
                        .resolve(".siwa")
                        .resolve("build");

        Path elf =
                buildDirectory.resolve(
                        "program.elf");

        Path binary =
                buildDirectory.resolve(
                        "program.bin");

        requireArtifact(
                elf,
                "program.elf");

        requireArtifact(
                binary,
                "program.bin");

        Map<String, String> identity =
                new LinkedHashMap<>();

        identity.put(
                "authoritativeArtifact",
                "program.elf");

        try {

            identity.put(
                    "elfSha256",
                    sha256(
                            elf));

            identity.put(
                    "binarySha256",
                    sha256(
                            binary));

        } catch (IOException exception) {

            throw new SiwaExecutionException(
                    "No fue posible calcular la identidad "
                            + "de los artefactos MiniRV.",
                    exception);
        }

        return identity;
    }

    /**
     * Lee los CSR comparables utilizados por el flujo diferencial.
     */
    private static Map<String, String> captureCsrs(
            SiwaMiniRvSession session)
            throws SiwaExecutionException {

        Map<String, String> csrs =
                new LinkedHashMap<>();

        putCsr(
                csrs,
                "mstatus",
                session.readCsr(
                        CSR_MSTATUS));

        putCsr(
                csrs,
                "misa",
                session.readCsr(
                        CSR_MISA));

        putCsr(
                csrs,
                "mie",
                session.readCsr(
                        CSR_MIE));

        putCsr(
                csrs,
                "mtvec",
                session.readCsr(
                        CSR_MTVEC));

        putCsr(
                csrs,
                "mscratch",
                session.readCsr(
                        CSR_MSCRATCH));

        putCsr(
                csrs,
                "mepc",
                session.readCsr(
                        CSR_MEPC));

        putCsr(
                csrs,
                "mcause",
                session.readCsr(
                        CSR_MCAUSE));

        putCsr(
                csrs,
                "mtval",
                session.readCsr(
                        CSR_MTVAL));

        putCsr(
                csrs,
                "mip",
                session.readCsr(
                        CSR_MIP));

        return csrs;
    }

    /**
     * Convierte los 32 registros de propósito general a representación
     * hexadecimal de 32 bits.
     */
    private static Map<String, String> captureRegisters(
            Map<Integer, Long> registers) {

        Map<String, String> values =
                new LinkedHashMap<>();

        for (int index = 0;
             index < 32;
             index++) {

            Long value =
                    registers.get(
                            index);

            values.put(
                    "x"
                            + index,
                    value == null
                            ? null
                            : formatUnsigned32(
                                    value));
        }

        return values;
    }

    /** Agrega un CSR al mapa utilizando formato hexadecimal de 32 bits. */
    private static void putCsr(
            Map<String, String> target,
            String name,
            long value) {

        target.put(
                name,
                formatUnsigned32(
                        value));
    }

    /**
     * Verifica que exista un artefacto requerido para calcular la identidad
     * de la ejecución.
     */
    private static void requireArtifact(
            Path path,
            String name)
            throws SiwaExecutionException {

        if (!Files.isRegularFile(
                path)) {

            throw new SiwaExecutionException(
                    "No existe "
                            + name
                            + " para calcular la identidad "
                            + "de la ejecución. Ruta esperada: "
                            + path);
        }
    }

    /**
     * Calcula el hash SHA-256 de un archivo.
     */
    private static String sha256(
            Path file)
            throws IOException {

        MessageDigest digest;

        try {

            digest =
                    MessageDigest.getInstance(
                            "SHA-256");

        } catch (NoSuchAlgorithmException exception) {

            throw new IOException(
                    "SHA-256 no está disponible.",
                    exception);
        }

        try (InputStream input =
                Files.newInputStream(
                        file)) {

            byte[] buffer =
                    new byte[8192];

            int read;

            while ((read =
                    input.read(
                            buffer)) >= 0) {

                if (read > 0) {

                    digest.update(
                            buffer,
                            0,
                            read);
                }
            }
        }

        return HexFormat
                .of()
                .formatHex(
                        digest.digest());
    }

    /** Formatea un valor como hexadecimal sin signo de 32 bits. */
    private static String formatUnsigned32(
            long value) {

        return String.format(
                "0x%08X",
                value
                        & 0xFFFFFFFFL);
    }

    /**
     * Convierte el identificador de ejecución en un nombre seguro de
     * directorio.
     */
    private static String sanitizeExecutionId(
            String executionId) {

        if (executionId == null
                || executionId.isBlank()) {

            return "unknown-execution";
        }

        return executionId.replaceAll(
                "[^A-Za-z0-9._-]",
                "_");
    }

    /**
     * Verifica que proyecto, sesión y registros estén disponibles antes de
     * generar el snapshot.
     */
    private static void validate(
            IProject project,
            SiwaMiniRvSession session,
            Map<Integer, Long> registers)
            throws SiwaExecutionException {

        if (project == null
                || !project.isAccessible()
                || project.getLocation() == null) {

            throw new SiwaExecutionException(
                    "No fue posible resolver el proyecto "
                            + "para guardar el snapshot MiniRV.");
        }

        if (session == null) {

            throw new SiwaExecutionException(
                    "La sesión SIWA MiniRV no está disponible.");
        }

        if (registers == null) {

            throw new SiwaExecutionException(
                    "Los registros SIWA MiniRV no están disponibles.");
        }
    }

    /**
     * Rutas producidas al persistir un snapshot MiniRV.
     */
    public record SnapshotPaths(
            Path snapshotFile,
            Path latestFile) {
    }
}