/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.execution.minirv;

import java.nio.file.Path;
import java.util.Map;

import org.eclipse.core.resources.IProject;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;

import org.eclipse.core.runtime.jobs.Job;

import org.eclipse.swt.SWT;

import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;

import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import org.eclipse.ui.part.ViewPart;

import cr.ac.tec.siwa.eclipse.Activator;

import cr.ac.tec.siwa.eclipse.build.SiwaExecutionRequestFactory;
import cr.ac.tec.siwa.eclipse.build.SiwaExecutionRequestFactory.PreparationResult;

import cr.ac.tec.siwa.eclipse.execution.SiwaExecutableArtifacts;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionBackend;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionBackendRegistry;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionException;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionSession;
import cr.ac.tec.siwa.eclipse.execution.SiwaExecutionState;

/**
 * Interactive SIWA MiniRV control/debug view.
 *
 * Stage 20.15-H.
 *
 * Important: this is backend/simulator debugging.
 * It does not claim that the current SIWA RTL contains
 * a RISC-V Debug Module or hardware triggers.
 */
public final class SiwaMiniRvDebugView
        extends ViewPart {

    public static final String VIEW_ID =
            "cr.ac.tec.siwa.eclipse.views.minirvDebug";

    private volatile SiwaMiniRvSession session;

    private Label projectValue;
    private Label stateValue;
    private Label reasonValue;
    private Label pcValue;
    private Label instructionValue;
    private Label retiredValue;
    private Label mtimeValue;
    private Label breakpointValue;
    private Label trapValue;
    private Label messageValue;

    private Text registersText;

    private Button stepButton;
    private Button continueButton;
    private Button pauseButton;
    private Button resetButton;
    private Button stopButton;

    @Override
    public void createPartControl(
            Composite parent) {

        parent.setLayout(
                new GridLayout(
                        1,
                        false));

        Composite status =
                new Composite(
                        parent,
                        SWT.NONE);

        status.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.TOP,
                        true,
                        false));

        status.setLayout(
                new GridLayout(
                        2,
                        false));

        projectValue =
                addRow(
                        status,
                        "Proyecto:");

        stateValue =
                addRow(
                        status,
                        "Estado:");

        reasonValue =
                addRow(
                        status,
                        "Razón:");

        pcValue =
                addRow(
                        status,
                        "PC:");

        instructionValue =
                addRow(
                        status,
                        "Última instrucción:");

        retiredValue =
                addRow(
                        status,
                        "Instrucciones retiradas:");

        mtimeValue =
                addRow(
                        status,
                        "mtime:");

        breakpointValue =
                addRow(
                        status,
                        "Breakpoints PC:");

        trapValue =
                addRow(
                        status,
                        "Trap pendiente:");

        Composite controls =
                new Composite(
                        parent,
                        SWT.NONE);

        controls.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.TOP,
                        true,
                        false));

        controls.setLayout(
                new GridLayout(
                        5,
                        true));

        stepButton =
                createButton(
                        controls,
                        "Step",
                        this::stepAsync);

        continueButton =
                createButton(
                        controls,
                        "Continuar",
                        this::continueAsync);

        pauseButton =
                createButton(
                        controls,
                        "Pausar",
                        this::pauseExecution);

        resetButton =
                createButton(
                        controls,
                        "Reset",
                        this::resetAsync);

        stopButton =
                createButton(
                        controls,
                        "Detener",
                        this::stopAsync);

        Label registersLabel =
                new Label(
                        parent,
                        SWT.NONE);

        registersLabel.setText(
                "Registros arquitectónicos");

        registersText =
                new Text(
                        parent,
                        SWT.BORDER
                                | SWT.MULTI
                                | SWT.READ_ONLY
                                | SWT.H_SCROLL
                                | SWT.V_SCROLL);

        GridData registersData =
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true);

        registersData.heightHint =
                220;

        registersText.setLayoutData(
                registersData);

        messageValue =
                new Label(
                        parent,
                        SWT.WRAP);

        messageValue.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.BOTTOM,
                        true,
                        false));

        showInactive(
                "No hay una sesión SIWA MiniRV activa.");
    }

    public void start(
            IProject project) {

        if (project == null) {

            showInactive(
                    "No se seleccionó un proyecto SIWA.");

            return;
        }

        closeCurrentSessionQuietly();

        showPreparing(
                project.getName());

        Job job =
                new Job(
                        "Depuración SIWA MiniRV - "
                                + project.getName()) {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        try {

                            SiwaExecutionBackend backend =
                                    SiwaExecutionBackendRegistry
                                            .getInstance()
                                            .getBackend(
                                                    SiwaMiniRvBackend.ID);

                            if (backend == null) {

                                throw new SiwaExecutionException(
                                        "El backend SIWA MiniRV "
                                                + "no está registrado.");
                            }

                            SiwaExecutableArtifacts artifacts =
                                    resolveArtifacts(
                                            project);

                            PreparationResult preparation =
                                    SiwaExecutionRequestFactory
                                            .prepare(
                                                    project,
                                                    artifacts,
                                                    false);

                            SiwaExecutionSession prepared =
                                    backend.prepare(
                                            preparation.request());

                            if (!(prepared
                                    instanceof SiwaMiniRvSession miniRvSession)) {

                                prepared.close();

                                throw new SiwaExecutionException(
                                        "El backend SIWA MiniRV devolvió "
                                                + "un tipo de sesión inesperado.");
                            }

                            session =
                                    miniRvSession;

                            refreshFromSession(
                                    preparation.message());

                            return Status.OK_STATUS;

                        } catch (InterruptedException exception) {

                            Thread
                                    .currentThread()
                                    .interrupt();

                            showError(
                                    "Preparación de la sesión interrumpida.");

                            return Status.CANCEL_STATUS;

                        } catch (Exception exception) {

                            showError(
                                    exception.getMessage());

                            return new Status(
                                    IStatus.ERROR,
                                    Activator.PLUGIN_ID,
                                    "No fue posible iniciar "
                                            + "la depuración SIWA MiniRV.",
                                    exception);
                        }
                    }
                };

        job.setUser(
                true);

        job.schedule();
    }

    private void stepAsync() {

        runSessionJob(
                "SIWA MiniRV Step",
                current -> {

                    current.step();

                    refreshFromSession(
                            "Step completado: "
                                    + "una instrucción arquitectónica.");
                });
    }

    private void resetAsync() {

        runSessionJob(
                "SIWA MiniRV Reset",
                current -> {

                    current.reset();

                    refreshFromSession(
                            "Reset completado. "
                                    + "PC = 0x00000000.");
                });
    }

    private void continueAsync() {

        SiwaMiniRvSession current =
                session;

        if (current == null) {

            showInactive(
                    "No hay una sesión SIWA MiniRV activa.");

            return;
        }

        updateRunningUi(
                "Ejecución continua iniciada...");

        Job job =
                new Job(
                        "SIWA MiniRV Continue") {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        try {

                            current.continueExecution();

                            SiwaMiniRvSession.NativeState nativeState =
                                    current.getLastNativeState();

                            String reason =
                                    nativeState == null
                                            ? ""
                                            : nativeState.reason();

                            refreshFromSession(
                                    "Continue detenido: "
                                            + reason
                                            + ".");

                            return Status.OK_STATUS;

                        } catch (InterruptedException exception) {

                            Thread
                                    .currentThread()
                                    .interrupt();

                            try {

                                refreshFromSession(
                                        "Continue interrumpido.");

                            } catch (Exception ignored) {
                            }

                            return Status.CANCEL_STATUS;

                        } catch (Exception exception) {

                            showError(
                                    exception.getMessage());

                            return new Status(
                                    IStatus.ERROR,
                                    Activator.PLUGIN_ID,
                                    "Falló Continue en SIWA MiniRV.",
                                    exception);
                        }
                    }
                };

        job.schedule();
    }

    private void pauseExecution() {

        SiwaMiniRvSession current =
                session;

        if (current == null) {

            return;
        }

        try {

            current.pause();

            setMessageAsync(
                    "Pausa solicitada. Se aplicará "
                            + "al finalizar la instrucción arquitectónica "
                            + "actualmente en curso.");

        } catch (Exception exception) {

            showError(
                    exception.getMessage());
        }
    }

    private void stopAsync() {

        SiwaMiniRvSession current =
                session;

        if (current == null) {

            return;
        }

        updateRunningUi(
                "Detención solicitada...");

        Job job =
                new Job(
                        "Detener SIWA MiniRV") {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        try {

                            current.stop();

                            for (int attempt = 0;
                                 attempt < 400
                                         && current.getState()
                                                 == SiwaExecutionState.RUNNING;
                                 attempt++) {

                                Thread.sleep(
                                        5L);
                            }

                            current.close();

                            if (session
                                    == current) {

                                session =
                                        null;
                            }

                            showInactive(
                                    "Sesión SIWA MiniRV "
                                            + "detenida y cerrada.");

                            return Status.OK_STATUS;

                        } catch (InterruptedException exception) {

                            Thread
                                    .currentThread()
                                    .interrupt();

                            return Status.CANCEL_STATUS;

                        } catch (Exception exception) {

                            showError(
                                    exception.getMessage());

                            return new Status(
                                    IStatus.ERROR,
                                    Activator.PLUGIN_ID,
                                    "No fue posible detener SIWA MiniRV.",
                                    exception);
                        }
                    }
                };

        job.schedule();
    }

    private void runSessionJob(
            String name,
            SessionOperation operation) {

        SiwaMiniRvSession current =
                session;

        if (current == null) {

            showInactive(
                    "No hay una sesión SIWA MiniRV activa.");

            return;
        }

        Job job =
                new Job(
                        name) {

                    @Override
                    protected IStatus run(
                            IProgressMonitor monitor) {

                        try {

                            operation.run(
                                    current);

                            return Status.OK_STATUS;

                        } catch (InterruptedException exception) {

                            Thread
                                    .currentThread()
                                    .interrupt();

                            return Status.CANCEL_STATUS;

                        } catch (Exception exception) {

                            showError(
                                    exception.getMessage());

                            return new Status(
                                    IStatus.ERROR,
                                    Activator.PLUGIN_ID,
                                    "Falló una operación SIWA MiniRV.",
                                    exception);
                        }
                    }
                };

        job.schedule();
    }

    private void refreshFromSession(
            String message)
            throws SiwaExecutionException,
            InterruptedException {

        SiwaMiniRvSession current =
                session;

        if (current == null) {

            return;
        }

        SiwaMiniRvSession.NativeState nativeState =
                current.getLastNativeState();

        if (nativeState == null) {

            throw new SiwaExecutionException(
                    "La sesión SIWA MiniRV no tiene "
                            + "estado arquitectónico disponible.");
        }

        Map<Integer, Long> registers =
                current.readRegisters();

        SiwaExecutionState executionState =
                current.getState();

        String projectName =
                current
                        .getRequest()
                        .getProjectName();

        Display
                .getDefault()
                .asyncExec(
                        () -> {

                            if (projectValue == null
                                    || projectValue.isDisposed()) {

                                return;
                            }

                            projectValue.setText(
                                    projectName);

                            stateValue.setText(
                                    executionState.name());

                            reasonValue.setText(
                                    nativeState.reason());

                            pcValue.setText(
                                    String.format(
                                            "0x%08X",
                                            nativeState.pc()
                                                    & 0xFFFFFFFFL));

                            instructionValue.setText(
                                    String.format(
                                            "0x%08X",
                                            nativeState.lastInstruction()
                                                    & 0xFFFFFFFFL));

                            retiredValue.setText(
                                    Long.toString(
                                            nativeState.retiredInstructions()));

                            mtimeValue.setText(
                                    Long.toString(
                                            nativeState.mtime()));

                            breakpointValue.setText(
                                    Integer.toString(
                                            current.getBreakpointCount()));

                            trapValue.setText(
                                    Boolean.toString(
                                            nativeState.trapPending()));

                            registersText.setText(
                                    formatRegisters(
                                            registers));

                            messageValue.setText(
                                    message == null
                                            ? ""
                                            : message);

                            updateButtons(
                                    executionState,
                                    true);

                            projectValue
                                    .getParent()
                                    .layout(
                                            true,
                                            true);
                        });
    }

    private void showPreparing(
            String projectName) {

        Display
                .getDefault()
                .asyncExec(
                        () -> {

                            if (projectValue == null
                                    || projectValue.isDisposed()) {

                                return;
                            }

                            projectValue.setText(
                                    projectName);

                            stateValue.setText(
                                    SiwaExecutionState.PREPARING.name());

                            reasonValue.setText(
                                    "PREPARING");

                            pcValue.setText(
                                    "0x00000000");

                            instructionValue.setText(
                                    "0x00000000");

                            retiredValue.setText(
                                    "0");

                            mtimeValue.setText(
                                    "0");

                            breakpointValue.setText(
                                    "0");

                            trapValue.setText(
                                    "false");

                            registersText.setText(
                                    "Preparando sesión...");

                            messageValue.setText(
                                    "Preparando sesión SIWA MiniRV...");

                            updateButtons(
                                    SiwaExecutionState.PREPARING,
                                    false);
                        });
    }

    private void updateRunningUi(
            String message) {

        Display
                .getDefault()
                .asyncExec(
                        () -> {

                            if (stateValue == null
                                    || stateValue.isDisposed()) {

                                return;
                            }

                            stateValue.setText(
                                    SiwaExecutionState.RUNNING.name());

                            messageValue.setText(
                                    message);

                            updateButtons(
                                    SiwaExecutionState.RUNNING,
                                    true);
                        });
    }

    private void showInactive(
            String message) {

        Display
                .getDefault()
                .asyncExec(
                        () -> {

                            if (projectValue == null
                                    || projectValue.isDisposed()) {

                                return;
                            }

                            projectValue.setText(
                                    "-");

                            stateValue.setText(
                                    SiwaExecutionState.CLOSED.name());

                            reasonValue.setText(
                                    "NONE");

                            pcValue.setText(
                                    "0x00000000");

                            instructionValue.setText(
                                    "0x00000000");

                            retiredValue.setText(
                                    "0");

                            mtimeValue.setText(
                                    "0");

                            breakpointValue.setText(
                                    "0");

                            trapValue.setText(
                                    "false");

                            registersText.setText(
                                    "Sin datos de registros.");

                            messageValue.setText(
                                    message == null
                                            ? ""
                                            : message);

                            updateButtons(
                                    SiwaExecutionState.CLOSED,
                                    false);
                        });
    }

    private void showError(
            String message) {

        Display
                .getDefault()
                .asyncExec(
                        () -> {

                            if (stateValue == null
                                    || stateValue.isDisposed()) {

                                return;
                            }

                            stateValue.setText(
                                    SiwaExecutionState.FAILED.name());

                            reasonValue.setText(
                                    "ERROR");

                            messageValue.setText(
                                    message == null
                                            ? "Error desconocido."
                                            : message);

                            updateButtons(
                                    SiwaExecutionState.FAILED,
                                    session != null);
                        });
    }

    private void setMessageAsync(
            String message) {

        Display
                .getDefault()
                .asyncExec(
                        () -> {

                            if (messageValue != null
                                    && !messageValue.isDisposed()) {

                                messageValue.setText(
                                        message == null
                                                ? ""
                                                : message);
                            }
                        });
    }

    private void updateButtons(
            SiwaExecutionState executionState,
            boolean active) {

        boolean running =
                executionState
                        == SiwaExecutionState.RUNNING;

        boolean terminal =
                executionState
                        == SiwaExecutionState.STOPPED
                        || executionState
                                == SiwaExecutionState.FAILED
                        || executionState
                                == SiwaExecutionState.CLOSED;

        stepButton.setEnabled(
                active
                        && !running
                        && !terminal);

        continueButton.setEnabled(
                active
                        && !running
                        && !terminal);

        pauseButton.setEnabled(
                active
                        && running);

        resetButton.setEnabled(
                active
                        && !running);

        stopButton.setEnabled(
                active);
    }

    private static Label addRow(
            Composite parent,
            String name) {

        Label nameLabel =
                new Label(
                        parent,
                        SWT.NONE);

        nameLabel.setText(
                name);

        Label valueLabel =
                new Label(
                        parent,
                        SWT.NONE);

        valueLabel.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        return valueLabel;
    }

    private static Button createButton(
            Composite parent,
            String text,
            Runnable action) {

        Button button =
                new Button(
                        parent,
                        SWT.PUSH);

        button.setText(
                text);

        button.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        button.addListener(
                SWT.Selection,
                event ->
                        action.run());

        return button;
    }

    private static String formatRegisters(
            Map<Integer, Long> registers) {

        if (registers == null
                || registers.isEmpty()) {

            return "Sin datos de registros.";
        }

        StringBuilder builder =
                new StringBuilder();

        for (int base = 0;
             base < 32;
             base += 4) {

            for (int column = 0;
                 column < 4;
                 column++) {

                int register =
                        base + column;

                long value =
                        registers.getOrDefault(
                                register,
                                0L);

                if (column > 0) {

                    builder.append(
                            "    ");
                }

                builder.append(
                        String.format(
                                "x%-2d = 0x%08X",
                                register,
                                value & 0xFFFFFFFFL));
            }

            builder.append(
                    System.lineSeparator());
        }

        return builder.toString();
    }

    private static SiwaExecutableArtifacts resolveArtifacts(
            IProject project)
            throws SiwaExecutionException {

        if (project.getLocation() == null) {

            throw new SiwaExecutionException(
                    "No fue posible resolver "
                            + "la ruta del proyecto SIWA.");
        }

        Path buildDirectory =
                project
                        .getLocation()
                        .toFile()
                        .toPath()
                        .resolve(".siwa")
                        .resolve("build")
                        .toAbsolutePath()
                        .normalize();

        return SiwaExecutableArtifacts
                .builder(
                        buildDirectory.resolve(
                                "program.elf"))
                .binFile(
                        buildDirectory.resolve(
                                "program.bin"))
                .mapFile(
                        buildDirectory.resolve(
                                "program.map"))
                .listingFile(
                        buildDirectory.resolve(
                                "program.lst"))
                .manifestFile(
                        buildDirectory.resolve(
                                "manifest.json"))
                .build();
    }

    private void closeCurrentSessionQuietly() {

        SiwaMiniRvSession current =
                session;

        session =
                null;

        if (current == null) {

            return;
        }

        try {

            current.stop();

        } catch (Exception ignored) {
        }

        try {

            current.close();

        } catch (Exception ignored) {
        }
    }

    @Override
    public void dispose() {

        closeCurrentSessionQuietly();

        super.dispose();
    }

    @Override
    public void setFocus() {

        if (registersText != null
                && !registersText.isDisposed()) {

            registersText.setFocus();
        }
    }

    @FunctionalInterface
    private interface SessionOperation {

        void run(
                SiwaMiniRvSession current)
                throws SiwaExecutionException,
                InterruptedException;
    }
}