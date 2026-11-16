/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.preferences;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import java.util.Arrays;

import org.eclipse.core.resources.ICommand;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IAdaptable;

import org.eclipse.swt.SWT;

import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;

import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import org.eclipse.ui.dialogs.PropertyPage;

import cr.ac.tec.siwa.eclipse.breakpoints.SiwaBreakpointManager;

import cr.ac.tec.siwa.eclipse.build.SiwaBuilder;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;
import cr.ac.tec.siwa.eclipse.core.SiwaProjectService;

import cr.ac.tec.siwa.eclipse.toolchain.SiwaToolchainConfiguration;
import cr.ac.tec.siwa.eclipse.toolchain.SiwaToolchainConfiguration.CompilerMode;

import cr.ac.tec.siwa.eclipse.toolchain.SiwaToolchainDetector;
import cr.ac.tec.siwa.eclipse.toolchain.SiwaToolchainDetector.DetectionResult;

import cr.ac.tec.siwa.eclipse.toolchain.SiwaToolchainStore;

/**
 * Página de propiedades de los proyectos SIWA.
 *
 * Permite seleccionar entre la detección automática de GCC mediante PATH
 * y un ejecutable RISC-V GCC elegido manualmente.
 *
 * La configuración se conserva mediante SiwaToolchainStore.
 */
public final class SiwaProjectPropertiesPage
        extends PropertyPage {

    // =========================================================
    // PROYECTO
    // =========================================================

    /**
     * Etiquetas que muestran el estado general del proyecto SIWA:
     * nombre, soporte SIWA, integración CDT y constructor instalado.
     */
    private Label projectNameValue;
    private Label siwaSupportValue;
    private Label cdtSupportValue;
    private Label builderValue;

    // =========================================================
    // ARQUITECTURA
    // =========================================================

    /**
     * Etiquetas que resumen los elementos cargados desde la arquitectura:
     * regiones de memoria, CSR, instrucciones, funciones y bibliotecas.
     */
    private Label memoryRegionsValue;
    private Label csrValue;
    private Label instructionsValue;
    private Label functionsValue;
    private Label librariesValue;

    // =========================================================
    // PUNTOS DE INTERRUPCIÓN
    // =========================================================

    /**
     * Muestra la cantidad de puntos de interrupción SIWA definidos
     * actualmente para el proyecto.
     */
    private Label breakpointsValue;

    // =========================================================
    // CONTROLES DE LA CADENA DE HERRAMIENTAS
    // =========================================================

    /**
     * Controles principales de configuración del compilador.
     *
     * automaticButton/manualButton seleccionan el modo; compilerPathText
     * conserva la ruta visible y browseButton permite elegir el ejecutable.
     */
    private Button automaticButton;
    private Button manualButton;

    private Text compilerPathText;
    private Button browseButton;

    /**
     * Etiquetas de diagnóstico de la cadena de herramientas:
     * disponibilidad, versión detectada y detalle del estado.
     */
    private Label gccStatusValue;
    private Label gccVersionValue;
    private Label gccDetailsValue;

    // =========================================================
    // CREACIÓN DE LA PÁGINA
    // =========================================================

    @Override
    protected Control createContents(
            Composite parent) {

        Composite container =
                new Composite(
                        parent,
                        SWT.NONE);

        container.setLayout(
                new GridLayout(
                        1,
                        false));

        container.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true));

        createHeader(
                container);

        createProjectGroup(
                container);

        createArchitectureGroup(
                container);

        createBreakpointGroup(
                container);

        createToolchainGroup(
                container);

        loadValues();

        return container;
    }

    // =========================================================
    // ENCABEZADO
    // =========================================================

    private void createHeader(
            Composite parent) {

        Label title =
                new Label(
                        parent,
                        SWT.NONE);

        title.setText(
                "SIWA Project Properties");

        Label description =
                new Label(
                        parent,
                        SWT.WRAP);

        description.setText(
                "Project-specific configuration for the "
                        + "SIWA Eclipse Plugin.");

        description.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));
    }

    // =========================================================
    // PROYECTO
    // =========================================================

    private void createProjectGroup(
            Composite parent) {

        Group group =
                createGroup(
                        parent,
                        "Project",
                        2);

        projectNameValue =
                createPropertyRow(
                        group,
                        "Project name:");

        siwaSupportValue =
                createPropertyRow(
                        group,
                        "SIWA support:");

        cdtSupportValue =
                createPropertyRow(
                        group,
                        "Eclipse CDT:");

        builderValue =
                createPropertyRow(
                        group,
                        "SIWA Builder:");
    }

    // =========================================================
    // ARQUITECTURA
    // =========================================================

    private void createArchitectureGroup(
            Composite parent) {

        Group group =
                createGroup(
                        parent,
                        "SIWA Architecture",
                        2);

        memoryRegionsValue =
                createPropertyRow(
                        group,
                        "Memory regions:");

        csrValue =
                createPropertyRow(
                        group,
                        "CSR definitions:");

        instructionsValue =
                createPropertyRow(
                        group,
                        "Instructions:");

        functionsValue =
                createPropertyRow(
                        group,
                        "Base functions:");

        librariesValue =
                createPropertyRow(
                        group,
                        "Base libraries:");
    }

    // =========================================================
    // PUNTOS DE INTERRUPCIÓN
    // =========================================================

    private void createBreakpointGroup(
            Composite parent) {

        Group group =
                createGroup(
                        parent,
                        "Breakpoints",
                        2);

        breakpointsValue =
                createPropertyRow(
                        group,
                        "SIWA breakpoints:");
    }

    // =========================================================
    // CADENA DE HERRAMIENTAS
    // =========================================================

    private void createToolchainGroup(
            Composite parent) {

        Group group =
                createGroup(
                        parent,
                        "Toolchain",
                        3);

        /*
         * Modo de selección
         */
        Label modeLabel =
                new Label(
                        group,
                        SWT.NONE);

        modeLabel.setText(
                "Selection mode:");

        Composite radioContainer =
                new Composite(
                        group,
                        SWT.NONE);

        radioContainer.setLayout(
                new GridLayout(
                        2,
                        false));

        GridData radioData =
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false);

        radioData.horizontalSpan =
                2;

        radioContainer.setLayoutData(
                radioData);

        automaticButton =
                new Button(
                        radioContainer,
                        SWT.RADIO);

        automaticButton.setText(
                "Automatic (PATH)");

        manualButton =
                new Button(
                        radioContainer,
                        SWT.RADIO);

        manualButton.setText(
                "Manual");

        /*
         * Ruta del compilador
         */
        Label executableLabel =
                new Label(
                        group,
                        SWT.NONE);

        executableLabel.setText(
                "Executable:");

        compilerPathText =
                new Text(
                        group,
                        SWT.BORDER);

        compilerPathText.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        browseButton =
                new Button(
                        group,
                        SWT.PUSH);

        browseButton.setText(
                "Browse...");

        /*
         * Estado
         */
        Label statusLabel =
                new Label(
                        group,
                        SWT.NONE);

        statusLabel.setText(
                "RISC-V GCC:");

        gccStatusValue =
                new Label(
                        group,
                        SWT.NONE);

        gccStatusValue.setText(
                "-");

        GridData statusData =
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false);

        statusData.horizontalSpan =
                2;

        gccStatusValue.setLayoutData(
                statusData);

        /*
         * Versión
         */
        Label versionLabel =
                new Label(
                        group,
                        SWT.NONE);

        versionLabel.setText(
                "Version:");

        gccVersionValue =
                new Label(
                        group,
                        SWT.WRAP);

        gccVersionValue.setText(
                "-");

        GridData versionData =
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false);

        versionData.horizontalSpan =
                2;

        gccVersionValue.setLayoutData(
                versionData);

        /*
         * Detalles
         */
        Label detailsLabel =
                new Label(
                        group,
                        SWT.NONE);

        detailsLabel.setText(
                "Status:");

        gccDetailsValue =
                new Label(
                        group,
                        SWT.WRAP);

        gccDetailsValue.setText(
                "-");

        GridData detailsData =
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false);

        detailsData.horizontalSpan =
                2;

        gccDetailsValue.setLayoutData(
                detailsData);

        /*
         * Eventos
         */
        automaticButton.addListener(
                SWT.Selection,
                event -> {

                    if (automaticButton
                            .getSelection()) {

                        updateToolchainMode();
                    }
                });

        manualButton.addListener(
                SWT.Selection,
                event -> {

                    if (manualButton
                            .getSelection()) {

                        updateToolchainMode();
                    }
                });

        compilerPathText.addModifyListener(
                event -> {

                    if (manualButton
                            .getSelection()) {

                        refreshToolchainStatus();
                    }
                });

        browseButton.addListener(
                SWT.Selection,
                event ->
                        browseCompiler());
    }

    // =========================================================
    // CARGA
    // =========================================================

    /**
     * Carga la información actual del proyecto y la configuración
     * persistida de la cadena de herramientas.
     */
    private void loadValues() {

        IProject project =
                getSelectedProject();

        if (project == null
                || !project.isAccessible()) {

            setUnavailableValues();
            return;
        }

        refreshProjectValues(
                project);

        refreshArchitectureValues();

        loadToolchainConfiguration(
                project);

        layoutPage();
    }

    // =========================================================
    // VALORES DEL PROYECTO
    // =========================================================

    private void refreshProjectValues(
            IProject project) {

        projectNameValue.setText(
                project.getName());

        try {

            siwaSupportValue.setText(
                    SiwaProjectService
                            .isSiwaProject(
                                    project)
                            ? "Enabled"
                            : "Disabled");

            cdtSupportValue.setText(
                    SiwaProjectService
                            .hasCdtSupport(
                                    project)
                            ? "Enabled"
                            : "Disabled");

            builderValue.setText(
                    hasSiwaBuilder(
                            project)
                            ? "Installed"
                            : "Not installed");

            breakpointsValue.setText(
                    Integer.toString(
                            SiwaBreakpointManager
                                    .getBreakpoints(
                                            project)
                                    .size()));

        } catch (CoreException exception) {

            siwaSupportValue.setText(
                    "Unable to read");

            cdtSupportValue.setText(
                    "Unable to read");

            builderValue.setText(
                    "Unable to read");

            breakpointsValue.setText(
                    "Unable to read");
        }
    }

    // =========================================================
    // VALORES DE LA ARQUITECTURA
    // =========================================================

    private void refreshArchitectureValues() {

        try {

            SiwaArchitecture architecture =
                    SiwaArchitecture
                            .getInstance();

            memoryRegionsValue.setText(
                    Integer.toString(
                            architecture
                                    .getMemoryRegions()
                                    .size()));

            csrValue.setText(
                    Integer.toString(
                            architecture
                                    .getCSRs()
                                    .size()));

            instructionsValue.setText(
                    Integer.toString(
                            architecture
                                    .getInstructions()
                                    .size()));

            functionsValue.setText(
                    Integer.toString(
                            architecture
                                    .getFunctions()
                                    .size()));

            librariesValue.setText(
                    Integer.toString(
                            architecture
                                    .getLibraries()
                                    .size()));

        } catch (Exception exception) {

            memoryRegionsValue.setText(
                    "Unable to load");

            csrValue.setText(
                    "Unable to load");

            instructionsValue.setText(
                    "Unable to load");

            functionsValue.setText(
                    "Unable to load");

            librariesValue.setText(
                    "Unable to load");
        }
    }

    // =========================================================
    // CARGA DE LA CADENA DE HERRAMIENTAS
    // =========================================================

    private void loadToolchainConfiguration(
            IProject project) {

        try {

            SiwaToolchainConfiguration configuration =
                    SiwaToolchainStore
                            .loadOrCreate(
                                    project);

            if (configuration.isAutoDetect()) {

                automaticButton.setSelection(
                        true);

                manualButton.setSelection(
                        false);

                DetectionResult result =
                        SiwaToolchainDetector
                                .detect();

                if (result.executable() != null) {

                    compilerPathText.setText(
                            result.executable()
                                    .toString());

                } else {

                    compilerPathText.setText(
                            "");
                }

            } else {

                automaticButton.setSelection(
                        false);

                manualButton.setSelection(
                        true);

                if (configuration
                        .getCompilerExecutable() != null) {

                    compilerPathText.setText(
                            configuration
                                    .getCompilerExecutable()
                                    .toString());

                } else {

                    compilerPathText.setText(
                            "");
                }
            }

            updateToolchainMode();

        } catch (CoreException exception) {

            automaticButton.setSelection(
                    true);

            manualButton.setSelection(
                    false);

            compilerPathText.setText(
                    "");

            gccStatusValue.setText(
                    "Unable to load");

            gccVersionValue.setText(
                    "-");

            gccDetailsValue.setText(
                    exception.getMessage() == null
                            ? "Unable to load toolchain configuration."
                            : exception.getMessage());

            setErrorMessage(
                    gccDetailsValue.getText());
        }
    }

    // =========================================================
    // MODO
    // =========================================================

    private void updateToolchainMode() {

        boolean manual =
                manualButton
                        .getSelection();

        compilerPathText.setEditable(
                manual);

        browseButton.setEnabled(
                manual);

        /*
         * En modo automático se muestra siempre el ejecutable
         * detectado actualmente mediante PATH.
         */
        if (!manual) {

            DetectionResult result =
                    SiwaToolchainDetector
                            .detect();

            if (result.executable() != null) {

                compilerPathText.setText(
                        result.executable()
                                .toString());

            } else {

                compilerPathText.setText(
                        "");
            }
        }

        refreshToolchainStatus();
    }

    // =========================================================
    // SELECCIÓN DE ARCHIVO
    // =========================================================

    private void browseCompiler() {

        FileDialog dialog =
                new FileDialog(
                        getShell(),
                        SWT.OPEN);

        dialog.setText(
                "Select RISC-V GCC Executable");

        String currentPath =
                compilerPathText
                        .getText()
                        .trim();

        if (!currentPath.isBlank()) {

            try {

                Path path =
                        Path.of(
                                currentPath);

                Path parent =
                        path.getParent();

                if (parent != null) {

                    dialog.setFilterPath(
                            parent.toString());
                }

                if (path.getFileName() != null) {

                    dialog.setFileName(
                            path
                                    .getFileName()
                                    .toString());
                }

            } catch (InvalidPathException exception) {

                // Ignorar el texto actual cuando no representa una ruta válida.
            }
        }

        String selected =
                dialog.open();

        if (selected == null) {
            return;
        }

        compilerPathText.setText(
                selected);

        refreshToolchainStatus();
    }

    // =========================================================
    // ESTADO
    // =========================================================

    private void refreshToolchainStatus() {

        DetectionResult result;

        if (automaticButton
                .getSelection()) {

            result =
                    SiwaToolchainDetector
                            .detect();

            /*
             * El modo automático continúa siendo una configuración válida
             * aunque GCC no esté instalado actualmente en el equipo.
             */
            setErrorMessage(
                    null);

            setValid(
                    true);

        } else {

            String pathText =
                    compilerPathText
                            .getText()
                            .trim();

            if (pathText.isBlank()) {

                gccStatusValue.setText(
                        "Not configured");

                gccVersionValue.setText(
                        "-");

                gccDetailsValue.setText(
                        "Select a RISC-V GCC executable.");

                setErrorMessage(
                        "Manual mode requires a GCC executable.");

                setValid(
                        false);

                layoutPage();
                return;
            }

            try {

                result =
                        SiwaToolchainDetector
                                .inspect(
                                        Path.of(
                                                pathText));

            } catch (InvalidPathException exception) {

                gccStatusValue.setText(
                        "Invalid");

                gccVersionValue.setText(
                        "-");

                gccDetailsValue.setText(
                        "The selected compiler path is invalid.");

                setErrorMessage(
                        "The selected compiler path is invalid.");

                setValid(
                        false);

                layoutPage();
                return;
            }

            if (result.available()) {

                setErrorMessage(
                        null);

                setValid(
                        true);

            } else {

                setErrorMessage(
                        result.message());

                setValid(
                        false);
            }
        }

        gccStatusValue.setText(
                result.available()
                        ? "Detected"
                        : "Not detected");

        gccVersionValue.setText(
                result.version() == null
                        ? "-"
                        : result.version());

        gccDetailsValue.setText(
                result.message());

        layoutPage();
    }

    // =========================================================
    // GUARDADO
    // =========================================================

    /**
     * Guarda la configuración actual definida en la interfaz.
     *
     * @return {@code true} cuando la configuración se guardó correctamente
     */
    private boolean saveConfiguration() {

        IProject project =
                getSelectedProject();

        if (project == null
                || !project.isAccessible()) {

            setErrorMessage(
                    "Unable to resolve the selected project.");

            return false;
        }

        SiwaToolchainConfiguration configuration;

        if (automaticButton
                .getSelection()) {

            DetectionResult result =
                    SiwaToolchainDetector
                            .detect();

            configuration =
                    new SiwaToolchainConfiguration(
                            CompilerMode.AUTO_DETECT,
                            result.executable());

        } else {

            String text =
                    compilerPathText
                            .getText()
                            .trim();

            if (text.isBlank()) {

                setErrorMessage(
                        "Manual mode requires a GCC executable.");

                return false;
            }

            Path executable;

            try {

                executable =
                        Path.of(
                                text);

            } catch (InvalidPathException exception) {

                setErrorMessage(
                        "The selected compiler path is invalid.");

                return false;
            }

            DetectionResult result =
                    SiwaToolchainDetector
                            .inspect(
                                    executable);

            if (!result.available()) {

                setErrorMessage(
                        result.message());

                return false;
            }

            configuration =
                    SiwaToolchainConfiguration
                            .manual(
                                    executable);
        }

        try {

            SiwaToolchainStore.save(
                    project,
                    configuration);

            setErrorMessage(
                    null);

            return true;

        } catch (CoreException exception) {

            setErrorMessage(
                    exception.getMessage() == null
                            ? "Unable to save SIWA toolchain configuration."
                            : exception.getMessage());

            return false;
        }
    }

    // =========================================================
    // APLICAR / ACEPTAR / VALORES PREDETERMINADOS
    // =========================================================

    /**
     * Invocado al aplicar los cambios y cerrar la página.
     */
    @Override
    public boolean performOk() {

        return saveConfiguration();
    }

    /**
     * Invocado al aplicar los cambios sin cerrar la página.
     */
    @Override
    protected void performApply() {

        saveConfiguration();
    }

    /**
     * Restaura como valor predeterminado la detección automática
     * de la cadena de herramientas mediante PATH.
     *
     * El cambio solo se persiste después de aplicar la configuración.
     */
    @Override
    protected void performDefaults() {

        automaticButton.setSelection(
                true);

        manualButton.setSelection(
                false);

        updateToolchainMode();

        super.performDefaults();
    }

    // =========================================================
    // UTILIDADES DE INTERFAZ
    // =========================================================

    private Group createGroup(
            Composite parent,
            String title,
            int columns) {

        Group group =
                new Group(
                        parent,
                        SWT.NONE);

        group.setText(
                title);

        group.setLayout(
                new GridLayout(
                        columns,
                        false));

        group.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.TOP,
                        true,
                        false));

        return group;
    }

    private Label createPropertyRow(
            Composite parent,
            String propertyName) {

        Label nameLabel =
                new Label(
                        parent,
                        SWT.NONE);

        nameLabel.setText(
                propertyName);

        Label valueLabel =
                new Label(
                        parent,
                        SWT.WRAP);

        valueLabel.setText(
                "-");

        valueLabel.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        return valueLabel;
    }

    // =========================================================
    // CONSTRUCTOR
    // =========================================================

    private boolean hasSiwaBuilder(
            IProject project)
            throws CoreException {

        IProjectDescription description =
                project.getDescription();

        return Arrays
                .stream(
                        description
                                .getBuildSpec())
                .map(
                        ICommand::getBuilderName)
                .anyMatch(
                        SiwaBuilder.BUILDER_ID::equals);
    }

    // =========================================================
    // RESOLUCIÓN DEL PROYECTO
    // =========================================================

    private IProject getSelectedProject() {

        IAdaptable element =
                getElement();

        if (element == null) {
            return null;
        }

        if (element
                instanceof IProject project) {

            return project;
        }

        return element.getAdapter(
                IProject.class);
    }

    // =========================================================
    // VALOR ALTERNATIVO
    // =========================================================

    private void setUnavailableValues() {

        projectNameValue.setText(
                "Unavailable");

        siwaSupportValue.setText(
                "Unavailable");

        cdtSupportValue.setText(
                "Unavailable");

        builderValue.setText(
                "Unavailable");

        memoryRegionsValue.setText(
                "Unavailable");

        csrValue.setText(
                "Unavailable");

        instructionsValue.setText(
                "Unavailable");

        functionsValue.setText(
                "Unavailable");

        librariesValue.setText(
                "Unavailable");

        breakpointsValue.setText(
                "Unavailable");

        automaticButton.setEnabled(
                false);

        manualButton.setEnabled(
                false);

        compilerPathText.setEnabled(
                false);

        browseButton.setEnabled(
                false);

        gccStatusValue.setText(
                "Unavailable");

        gccVersionValue.setText(
                "Unavailable");

        gccDetailsValue.setText(
                "Unavailable");

        setValid(
                false);

        layoutPage();
    }

    // =========================================================
    // DISTRIBUCIÓN
    // =========================================================

    private void layoutPage() {

        Control control =
                getControl();

        if (control != null
                && !control.isDisposed()) {

            control
                    .getParent()
                    .layout(
                            true,
                            true);
        }
    }
}