/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.differential;

import java.io.IOException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import java.time.OffsetDateTime;

import java.util.LinkedHashMap;
import java.util.Map;

import org.eclipse.core.resources.IProject;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionException;

import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvSession;
import cr.ac.tec.siwa.eclipse.execution.minirv.SiwaMiniRvSession.NativeState;

/**
 * Persists the architectural state produced by a
 * real SIWA MiniRV execution.
 *
 * The generated snapshot is consumed by the
 * differential-comparison subsystem.
 */
public final class SiwaMiniRvSnapshotWriter {

    public static final String SCHEMA =
            "siwa-minirv-result";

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

    private static final Gson GSON =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .serializeNulls()
                    .create();

    private SiwaMiniRvSnapshotWriter() {
    }

    /**
     * Writes one historical snapshot and updates the
     * stable "latest" copy.
     *
     * This method must be called while the MiniRV
     * execution session is still open because CSR
     * values are queried through the native protocol.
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

    private static Map<String, Object> buildSnapshot(
            IProject project,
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

        /*
         * This value is intentionally preserved as
         * backend-functional time. The differential
         * comparator does not treat it as RTL cycles.
         */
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

    private static void putCsr(
            Map<String, String> target,
            String name,
            long value) {

        target.put(
                name,
                formatUnsigned32(
                        value));
    }

    private static String formatUnsigned32(
            long value) {

        return String.format(
                "0x%08X",
                value
                        & 0xFFFFFFFFL);
    }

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

    public record SnapshotPaths(
            Path snapshotFile,
            Path latestFile) {
    }
}