/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.breakpoints;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResourceChangeEvent;
import org.eclipse.core.resources.IResourceChangeListener;
import org.eclipse.core.resources.ResourcesPlugin;

import org.eclipse.core.runtime.CoreException;

import org.eclipse.jface.dialogs.MessageDialog;

import org.eclipse.jface.text.ITextSelection;

import org.eclipse.jface.viewers.ArrayContentProvider;
import org.eclipse.jface.viewers.ColumnLabelProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.TableViewer;
import org.eclipse.jface.viewers.TableViewerColumn;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;

import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;

import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IWorkbenchPart;

import org.eclipse.ui.part.ViewPart;

import org.eclipse.ui.texteditor.ITextEditor;

import cr.ac.tec.siwa.eclipse.core.SiwaProjectService;

/**
 * Vista de Eclipse utilizada para administrar breakpoints lógicos
 * o puntos de prueba de SIWA.
 *
 * <p>La vista permite crear, habilitar, deshabilitar, eliminar y
 * consultar puntos asociados con líneas de código fuente. También
 * presenta el estado de resolución ELF/DWARF y las direcciones PC
 * asociadas cuando se dispone de esa información.
 *
 * <p>Una dirección PC resuelta continúa representando un punto lógico
 * de ejecución y no equivale por sí misma a un breakpoint de hardware.
 */
public final class SiwaBreakpointsView
        extends ViewPart {

    /**
     * Identificador con el que la vista se registra en Eclipse.
     */
    public static final String VIEW_ID =
            "cr.ac.tec.siwa.eclipse.views.breakpoints";

    /**
     * Etiqueta que resume la cantidad y el estado de los breakpoints.
     */
    private Label summaryLabel;

    /**
     * Tabla principal que presenta los breakpoints persistentes.
     */
    private TableViewer viewer;

    /**
     * Etiqueta que muestra el detalle ELF/DWARF del punto seleccionado.
     */
    private Label resolutionDetailsLabel;

    /**
     * Botón para crear un breakpoint sobre la línea actual.
     */
    private Button addButton;

    /**
     * Botón para habilitar o deshabilitar el breakpoint seleccionado.
     */
    private Button toggleButton;

    /**
     * Botón para eliminar el breakpoint seleccionado.
     */
    private Button removeButton;

    /**
     * Breakpoints actualmente presentados por la vista.
     */
    private List<SiwaBreakpoint> breakpoints =
            new ArrayList<>();

    /**
     * Listener utilizado para actualizar la vista ante cambios
     * en los recursos del workspace.
     */
    private IResourceChangeListener resourceListener;

    // =========================================================
    // CREACIÓN DE LA VISTA
    // =========================================================

    /**
     * Construye los controles SWT que componen la vista.
     *
     * @param parent contenedor proporcionado por Eclipse
     */
    @Override
    public void createPartControl(
            Composite parent) {

        parent.setLayout(
                new GridLayout(
                        1,
                        false));

        summaryLabel =
                new Label(
                        parent,
                        SWT.WRAP);

        summaryLabel.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        summaryLabel.setText(
                "No SIWA logical breakpoints / test points.");

        createSemanticsSection(
                parent);

        createTable(
                parent);

        createResolutionDetailsSection(
                parent);

        createButtons(
                parent);

        createResourceListener();

        refresh();
    }

    // =========================================================
    // SEMÁNTICA
    // =========================================================

    /**
     * Crea la sección que presenta la semántica de los puntos lógicos.
     *
     * @param parent contenedor de la sección
     */
    private void createSemanticsSection(
            Composite parent) {

        Group group =
                new Group(
                        parent,
                        SWT.NONE);

        group.setText(
                "Breakpoint / Test Point Semantics");

        group.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        group.setLayout(
                new GridLayout(
                        2,
                        false));

        createSemanticsRow(
                group,
                "Type:",
                SiwaBreakpoint.KIND_LABEL);

        createSemanticsRow(
                group,
                "Execution:",
                SiwaBreakpoint.EXECUTION_SEMANTICS);

        createSemanticsRow(
                group,
                "Hardware:",
                SiwaBreakpoint.HARDWARE_SEMANTICS);

        createSemanticsRow(
                group,
                "EBREAK:",
                SiwaBreakpoint.EBREAK_SEMANTICS);

        createSemanticsRow(
                group,
                "Backend path:",
                SiwaBreakpoint.FUTURE_BACKEND);
    }

    /**
     * Añade una fila de nombre y valor a la sección de semántica.
     *
     * @param parent contenedor
     * @param name nombre del atributo
     * @param value valor mostrado
     */
    private static void createSemanticsRow(
            Composite parent,
            String name,
            String value) {

        Label nameLabel =
                new Label(
                        parent,
                        SWT.NONE);

        nameLabel.setText(
                name);

        nameLabel.setLayoutData(
                new GridData(
                        SWT.LEFT,
                        SWT.TOP,
                        false,
                        false));

        Label valueLabel =
                new Label(
                        parent,
                        SWT.WRAP);

        GridData valueData =
                new GridData(
                        SWT.FILL,
                        SWT.TOP,
                        true,
                        false);

        valueData.widthHint =
                500;

        valueLabel.setLayoutData(
                valueData);

        valueLabel.setText(
                value);
    }

    // =========================================================
    // TABLA
    // =========================================================

    /**
     * Construye la tabla principal y sus columnas.
     *
     * @param parent contenedor de la tabla
     */
    private void createTable(
            Composite parent) {

        viewer =
                new TableViewer(
                        parent,
                        SWT.BORDER
                                | SWT.FULL_SELECTION
                                | SWT.SINGLE
                                | SWT.V_SCROLL
                                | SWT.H_SCROLL);

        viewer
                .getTable()
                .setHeaderVisible(
                        true);

        viewer
                .getTable()
                .setLinesVisible(
                        true);

        viewer
                .getTable()
                .setLayoutData(
                        new GridData(
                                SWT.FILL,
                                SWT.FILL,
                                true,
                                true));

        viewer.setContentProvider(
                ArrayContentProvider
                        .getInstance());

        createProjectColumn();
        createFileColumn();
        createLineColumn();
        createTypeColumn();
        createStatusColumn();

        /*
         * Columnas que presentan la resolución DWARF
         * y las direcciones PC asociadas.
         */
        createResolutionColumn();
        createPcColumn();

        viewer.setInput(
                breakpoints);

        viewer.addSelectionChangedListener(
                event -> {

                    updateButtons();
                    updateResolutionDetails();
                });
    }

    /**
     * Crea la columna que muestra el proyecto.
     */
    private void createProjectColumn() {

        TableViewerColumn column =
                new TableViewerColumn(
                        viewer,
                        SWT.NONE);

        column
                .getColumn()
                .setText(
                        "Project");

        column
                .getColumn()
                .setWidth(
                        140);

        column.setLabelProvider(
                new ColumnLabelProvider() {

                    @Override
                    public String getText(
                            Object element) {

                        if (element
                                instanceof SiwaBreakpoint breakpoint) {

                            return breakpoint
                                    .getFile()
                                    .getProject()
                                    .getName();
                        }

                        return "";
                    }
                });
    }

    /**
     * Crea la columna que muestra el archivo fuente.
     */
    private void createFileColumn() {

        TableViewerColumn column =
                new TableViewerColumn(
                        viewer,
                        SWT.NONE);

        column
                .getColumn()
                .setText(
                        "File");

        column
                .getColumn()
                .setWidth(
                        180);

        column.setLabelProvider(
                new ColumnLabelProvider() {

                    @Override
                    public String getText(
                            Object element) {

                        if (element
                                instanceof SiwaBreakpoint breakpoint) {

                            return breakpoint
                                    .getFile()
                                    .getProjectRelativePath()
                                    .toString();
                        }

                        return "";
                    }
                });
    }

    /**
     * Crea la columna que muestra el número de línea.
     */
    private void createLineColumn() {

        TableViewerColumn column =
                new TableViewerColumn(
                        viewer,
                        SWT.NONE);

        column
                .getColumn()
                .setText(
                        "Line");

        column
                .getColumn()
                .setWidth(
                        60);

        column.setLabelProvider(
                new ColumnLabelProvider() {

                    @Override
                    public String getText(
                            Object element) {

                        if (element
                                instanceof SiwaBreakpoint breakpoint) {

                            return Integer.toString(
                                    breakpoint
                                            .getLineNumber());
                        }

                        return "";
                    }
                });
    }

    /**
     * Crea la columna que muestra el tipo de breakpoint.
     */
    private void createTypeColumn() {

        TableViewerColumn column =
                new TableViewerColumn(
                        viewer,
                        SWT.NONE);

        column
                .getColumn()
                .setText(
                        "Type");

        column
                .getColumn()
                .setWidth(
                        190);

        column.setLabelProvider(
                new ColumnLabelProvider() {

                    @Override
                    public String getText(
                            Object element) {

                        if (element
                                instanceof SiwaBreakpoint breakpoint) {

                            return breakpoint
                                    .getKindLabel();
                        }

                        return "";
                    }
                });
    }

    /**
     * Crea la columna que indica si el breakpoint se encuentra
     * habilitado o deshabilitado.
     */
    private void createStatusColumn() {

        TableViewerColumn column =
                new TableViewerColumn(
                        viewer,
                        SWT.NONE);

        column
                .getColumn()
                .setText(
                        "Status");

        column
                .getColumn()
                .setWidth(
                        90);

        column.setLabelProvider(
                new ColumnLabelProvider() {

                    @Override
                    public String getText(
                            Object element) {

                        if (element
                                instanceof SiwaBreakpoint breakpoint) {

                            return breakpoint.isEnabled()
                                    ? "Enabled"
                                    : "Disabled";
                        }

                        return "";
                    }
                });
    }

    /**
     * Crea la columna que muestra el estado de resolución DWARF.
     */
    private void createResolutionColumn() {

        TableViewerColumn column =
                new TableViewerColumn(
                        viewer,
                        SWT.NONE);

        column
                .getColumn()
                .setText(
                        "DWARF");

        column
                .getColumn()
                .setWidth(
                        110);

        column.setLabelProvider(
                new ColumnLabelProvider() {

                    @Override
                    public String getText(
                            Object element) {

                        if (element
                                instanceof SiwaBreakpoint breakpoint) {

                            return breakpoint
                                    .getResolutionLabel();
                        }

                        return "";
                    }
                });
    }

    /**
     * Crea la columna que muestra las direcciones PC resueltas.
     */
    private void createPcColumn() {

        TableViewerColumn column =
                new TableViewerColumn(
                        viewer,
                        SWT.NONE);

        column
                .getColumn()
                .setText(
                        "PC address(es)");

        column
                .getColumn()
                .setWidth(
                        230);

        column.setLabelProvider(
                new ColumnLabelProvider() {

                    @Override
                    public String getText(
                            Object element) {

                        if (element
                                instanceof SiwaBreakpoint breakpoint) {

                            return breakpoint
                                    .getFormattedPcAddresses();
                        }

                        return "";
                    }
                });
    }

    // =========================================================
    // DETALLES DE RESOLUCIÓN
    // =========================================================

    /**
     * Crea el panel que presenta el detalle de resolución
     * del breakpoint seleccionado.
     *
     * @param parent contenedor de la sección
     */
    private void createResolutionDetailsSection(
            Composite parent) {

        Group group =
                new Group(
                        parent,
                        SWT.NONE);

        group.setText(
                "ELF / DWARF Resolution");

        group.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        group.setLayout(
                new GridLayout(
                        1,
                        false));

        resolutionDetailsLabel =
                new Label(
                        group,
                        SWT.WRAP);

        GridData data =
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false);

        data.widthHint =
                700;

        resolutionDetailsLabel.setLayoutData(
                data);

        resolutionDetailsLabel.setText(
                "Select a logical breakpoint / test point "
                        + "to inspect its DWARF resolution.");
    }

    /**
     * Actualiza el detalle ELF/DWARF del breakpoint seleccionado.
     */
    private void updateResolutionDetails() {

        if (resolutionDetailsLabel == null
                || resolutionDetailsLabel.isDisposed()) {

            return;
        }

        SiwaBreakpoint breakpoint =
                getSelectedBreakpoint();

        if (breakpoint == null) {

            resolutionDetailsLabel.setText(
                    "Select a logical breakpoint / test point "
                            + "to inspect its DWARF resolution.");

            return;
        }

        String elf =
                breakpoint.getElfPath();

        if (elf == null
                || elf.isBlank()) {

            elf =
                    "-";
        }

        String message =
                breakpoint.getResolutionMessage();

        if (message == null
                || message.isBlank()) {

            message =
                    "-";
        }

        resolutionDetailsLabel.setText(
                "Source: "
                        + breakpoint
                                .getFile()
                                .getProjectRelativePath()
                        + ":"
                        + breakpoint.getLineNumber()
                        + System.lineSeparator()
                        + "DWARF state: "
                        + breakpoint.getResolutionLabel()
                        + System.lineSeparator()
                        + "PC address(es): "
                        + breakpoint.getFormattedPcAddresses()
                        + System.lineSeparator()
                        + "ELF: "
                        + elf
                        + System.lineSeparator()
                        + "Message: "
                        + message
                        + System.lineSeparator()
                        + "Hardware: "
                        + SiwaBreakpoint.HARDWARE_SEMANTICS);

        resolutionDetailsLabel
                .getParent()
                .layout(
                        true,
                        true);
    }

    // =========================================================
    // BOTONES
    // =========================================================

    /**
     * Crea la barra de acciones de la vista.
     *
     * @param parent contenedor de los botones
     */
    private void createButtons(
            Composite parent) {

        Composite buttonBar =
                new Composite(
                        parent,
                        SWT.NONE);

        buttonBar.setLayoutData(
                new GridData(
                        SWT.RIGHT,
                        SWT.CENTER,
                        false,
                        false));

        buttonBar.setLayout(
                new GridLayout(
                        4,
                        false));

        addButton =
                new Button(
                        buttonBar,
                        SWT.PUSH);

        addButton.setText(
                "Add Current Line");

        addButton.addListener(
                SWT.Selection,
                event ->
                        addCurrentLine());

        toggleButton =
                new Button(
                        buttonBar,
                        SWT.PUSH);

        toggleButton.setText(
                "Enable / Disable");

        toggleButton.setEnabled(
                false);

        toggleButton.addListener(
                SWT.Selection,
                event ->
                        toggleSelected());

        removeButton =
                new Button(
                        buttonBar,
                        SWT.PUSH);

        removeButton.setText(
                "Remove");

        removeButton.setEnabled(
                false);

        removeButton.addListener(
                SWT.Selection,
                event ->
                        removeSelected());

        Button refreshButton =
                new Button(
                        buttonBar,
                        SWT.PUSH);

        refreshButton.setText(
                "Refresh");

        refreshButton.addListener(
                SWT.Selection,
                event ->
                        refresh());
    }

    // =========================================================
    // AGREGAR
    // =========================================================

    /**
     * Agrega un breakpoint sobre la línea actualmente seleccionada
     * en el editor activo.
     */
    private void addCurrentLine() {

        IWorkbenchPart part =
                getSite()
                        .getPage()
                        .getActiveEditor();

        if (!(part
                instanceof ITextEditor editor)) {

            MessageDialog.openWarning(
                    getSite().getShell(),
                    "SIWA Logical Breakpoints",
                    "Open a C or assembly source file first.");

            return;
        }

        if (!(editor.getEditorInput()
                instanceof IFileEditorInput input)) {

            return;
        }

        IFile file =
                input.getFile();

        try {

            if (!SiwaProjectService
                    .isSiwaProject(
                            file.getProject())) {

                MessageDialog.openWarning(
                        getSite().getShell(),
                        "SIWA Logical Breakpoints",
                        "SIWA support is not enabled "
                                + "for this project.");

                return;
            }

        } catch (CoreException exception) {

            showError(
                    exception);

            return;
        }

        if (!(editor
                .getSelectionProvider()
                .getSelection()
                instanceof ITextSelection selection)) {

            return;
        }

        int lineNumber =
                selection.getStartLine()
                        + 1;

        try {

            SiwaBreakpointManager
                    .addBreakpoint(
                            file,
                            lineNumber);

            refresh();

        } catch (CoreException exception) {

            showError(
                    exception);
        }
    }

    // =========================================================
    // HABILITAR / DESHABILITAR
    // =========================================================

    /**
     * Alterna el estado del breakpoint seleccionado.
     */
    private void toggleSelected() {

        SiwaBreakpoint breakpoint =
                getSelectedBreakpoint();

        if (breakpoint == null) {

            return;
        }

        try {

            SiwaBreakpointManager
                    .toggleBreakpoint(
                            breakpoint);

            refresh();

        } catch (CoreException exception) {

            showError(
                    exception);
        }
    }

    // =========================================================
    // ELIMINAR
    // =========================================================

    /**
     * Solicita confirmación y elimina el breakpoint seleccionado.
     */
    private void removeSelected() {

        SiwaBreakpoint breakpoint =
                getSelectedBreakpoint();

        if (breakpoint == null) {

            return;
        }

        boolean confirmed =
                MessageDialog.openQuestion(
                        getSite().getShell(),
                        "Remove SIWA Logical Breakpoint",
                        "Remove logical breakpoint / test point at "
                                + breakpoint
                                        .getFile()
                                        .getName()
                                + ":"
                                + breakpoint
                                        .getLineNumber()
                                + "?");

        if (!confirmed) {

            return;
        }

        try {

            SiwaBreakpointManager
                    .removeBreakpoint(
                            breakpoint);

            refresh();

        } catch (CoreException exception) {

            showError(
                    exception);
        }
    }

    // =========================================================
    // SELECCIÓN
    // =========================================================

    /**
     * Obtiene el breakpoint actualmente seleccionado en la tabla.
     *
     * @return breakpoint seleccionado o {@code null}
     */
    private SiwaBreakpoint getSelectedBreakpoint() {

        IStructuredSelection selection =
                viewer.getStructuredSelection();

        Object selected =
                selection.getFirstElement();

        if (selected
                instanceof SiwaBreakpoint breakpoint) {

            return breakpoint;
        }

        return null;
    }

    /**
     * Actualiza la disponibilidad de las acciones que requieren
     * un breakpoint seleccionado.
     */
    private void updateButtons() {

        boolean selected =
                getSelectedBreakpoint()
                        != null;

        toggleButton.setEnabled(
                selected);

        removeButton.setEnabled(
                selected);
    }

    // =========================================================
    // ACTUALIZACIÓN
    // =========================================================

    /**
     * Recarga desde el workspace los breakpoints de todos los proyectos
     * SIWA accesibles y actualiza la tabla, el resumen y los detalles.
     */
    public void refresh() {

        if (viewer == null
                || viewer
                        .getControl()
                        .isDisposed()) {

            return;
        }

        List<SiwaBreakpoint> updated =
                new ArrayList<>();

        for (IProject project
                : ResourcesPlugin
                        .getWorkspace()
                        .getRoot()
                        .getProjects()) {

            if (!project.isAccessible()) {

                continue;
            }

            try {

                if (!SiwaProjectService
                        .isSiwaProject(
                                project)) {

                    continue;
                }

                updated.addAll(
                        SiwaBreakpointManager
                                .getBreakpoints(
                                        project));

            } catch (CoreException exception) {

                showError(
                        exception);

                return;
            }
        }

        breakpoints =
                updated;

        viewer.setInput(
                breakpoints);

        viewer.refresh();

        long resolved =
                breakpoints
                        .stream()
                        .filter(
                                SiwaBreakpoint::isResolved)
                        .count();

        summaryLabel.setText(
                breakpoints.isEmpty()
                        ? "No SIWA logical breakpoints / test points."
                        : breakpoints.size()
                                + " SIWA logical breakpoint(s) / "
                                + "test point(s). "
                                + resolved
                                + " resolved through DWARF.");

        updateButtons();

        updateResolutionDetails();

        summaryLabel
                .getParent()
                .layout(
                        true,
                        true);
    }

    // =========================================================
    // ESCUCHA DE CAMBIOS DE RECURSOS
    // =========================================================

    /**
     * Registra un listener del workspace para actualizar la vista
     * cuando se producen cambios posteriores sobre los recursos.
     */
    private void createResourceListener() {

        resourceListener =
                event -> {

                    if (event.getType()
                            != IResourceChangeEvent.POST_CHANGE) {

                        return;
                    }

                    if (getSite() == null
                            || getSite()
                                    .getShell()
                                    .isDisposed()) {

                        return;
                    }

                    getSite()
                            .getShell()
                            .getDisplay()
                            .asyncExec(
                                    this::refresh);
                };

        ResourcesPlugin
                .getWorkspace()
                .addResourceChangeListener(
                        resourceListener,
                        IResourceChangeEvent.POST_CHANGE);
    }

    // =========================================================
    // MANEJO DE ERRORES
    // =========================================================

    /**
     * Presenta mediante un diálogo un error ocurrido al administrar
     * los breakpoints.
     *
     * @param exception excepción recibida
     */
    private void showError(
            Exception exception) {

        MessageDialog.openError(
                getSite().getShell(),
                "SIWA Logical Breakpoints",
                exception.getMessage() == null
                        ? "Unable to manage SIWA logical "
                                + "breakpoint / test point."
                        : exception.getMessage());
    }

    // =========================================================
    // CICLO DE VIDA
    // =========================================================

    /**
     * Entrega el foco a la tabla principal cuando la vista
     * se encuentra disponible.
     */
    @Override
    public void setFocus() {

        if (viewer != null
                && !viewer
                        .getControl()
                        .isDisposed()) {

            viewer
                    .getControl()
                    .setFocus();
        }
    }

    /**
     * Libera el listener del workspace antes de destruir la vista.
     */
    @Override
    public void dispose() {

        if (resourceListener != null) {

            ResourcesPlugin
                    .getWorkspace()
                    .removeResourceChangeListener(
                            resourceListener);

            resourceListener =
                    null;
        }

        super.dispose();
    }
}