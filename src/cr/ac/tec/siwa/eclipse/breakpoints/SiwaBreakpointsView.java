/* Created by: Jean Paul Dobrosky Espinoza */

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
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.ColumnLabelProvider;
import org.eclipse.jface.viewers.TableViewer;
import org.eclipse.jface.viewers.TableViewerColumn;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.part.ViewPart;
import org.eclipse.ui.texteditor.ITextEditor;

import cr.ac.tec.siwa.eclipse.core.SiwaProjectService;

/**
 * Eclipse View used to manage basic
 * SIWA breakpoints/test points.
 */
public final class SiwaBreakpointsView
        extends ViewPart {

    public static final String VIEW_ID =
            "cr.ac.tec.siwa.eclipse.views.breakpoints";

    private Label summaryLabel;

    private TableViewer viewer;

    private Button addButton;
    private Button toggleButton;
    private Button removeButton;

    private List<SiwaBreakpoint> breakpoints =
            new ArrayList<>();

    private IResourceChangeListener resourceListener;

    // =========================================================
    // VIEW CREATION
    // =========================================================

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
                "No SIWA breakpoints.");

        createTable(
                parent);

        createButtons(
                parent);

        createResourceListener();

        refresh();
    }

    // =========================================================
    // TABLE
    // =========================================================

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

        viewer.getTable()
                .setHeaderVisible(
                        true);

        viewer.getTable()
                .setLinesVisible(
                        true);

        viewer.getTable()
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
        createStatusColumn();

        viewer.setInput(
                breakpoints);

        viewer.addSelectionChangedListener(
                event ->
                        updateButtons());
    }

    private void createProjectColumn() {

        TableViewerColumn column =
                new TableViewerColumn(
                        viewer,
                        SWT.NONE);

        column.getColumn()
                .setText(
                        "Project");

        column.getColumn()
                .setWidth(
                        150);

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

    private void createFileColumn() {

        TableViewerColumn column =
                new TableViewerColumn(
                        viewer,
                        SWT.NONE);

        column.getColumn()
                .setText(
                        "File");

        column.getColumn()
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

    private void createLineColumn() {

        TableViewerColumn column =
                new TableViewerColumn(
                        viewer,
                        SWT.NONE);

        column.getColumn()
                .setText(
                        "Line");

        column.getColumn()
                .setWidth(
                        70);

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

    private void createStatusColumn() {

        TableViewerColumn column =
                new TableViewerColumn(
                        viewer,
                        SWT.NONE);

        column.getColumn()
                .setText(
                        "Status");

        column.getColumn()
                .setWidth(
                        100);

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

    // =========================================================
    // BUTTONS
    // =========================================================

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
    // ADD
    // =========================================================

    /**
     * Adds a breakpoint at the current editor line.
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
                    "SIWA Breakpoints",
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
                        "SIWA Breakpoints",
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
    // TOGGLE
    // =========================================================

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
    // REMOVE
    // =========================================================

    private void removeSelected() {

        SiwaBreakpoint breakpoint =
                getSelectedBreakpoint();

        if (breakpoint == null) {
            return;
        }

        boolean confirmed =
                MessageDialog.openQuestion(
                        getSite().getShell(),
                        "Remove SIWA Breakpoint",
                        "Remove breakpoint at "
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
    // SELECTION
    // =========================================================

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
    // REFRESH
    // =========================================================

    /**
     * Shows breakpoints from every open
     * SIWA-enabled project in the workspace.
     */
    public void refresh() {

        if (viewer == null
                || viewer.getControl()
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

        summaryLabel.setText(
                breakpoints.isEmpty()
                        ? "No SIWA breakpoints."
                        : breakpoints.size()
                                + " SIWA breakpoint(s).");

        updateButtons();

        summaryLabel.getParent()
                .layout(
                        true,
                        true);
    }

    // =========================================================
    // RESOURCE LISTENER
    // =========================================================

    /**
     * Refreshes automatically when breakpoint
     * markers are added, changed or removed.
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
    // ERROR
    // =========================================================

    private void showError(
            Exception exception) {

        MessageDialog.openError(
                getSite().getShell(),
                "SIWA Breakpoints",
                exception.getMessage() == null
                        ? "Unable to manage SIWA breakpoint."
                        : exception.getMessage());
    }

    // =========================================================
    // LIFECYCLE
    // =========================================================

    @Override
    public void setFocus() {

        if (viewer != null
                && !viewer
                        .getControl()
                        .isDisposed()) {

            viewer.getControl()
                    .setFocus();
        }
    }

    @Override
    public void dispose() {

        if (resourceListener != null) {

            ResourcesPlugin
                    .getWorkspace()
                    .removeResourceChangeListener(
                            resourceListener);

            resourceListener = null;
        }

        super.dispose();
    }
}