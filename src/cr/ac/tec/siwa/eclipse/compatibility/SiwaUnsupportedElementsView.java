/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.compatibility;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.NullProgressMonitor;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentListener;

import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.ITreeContentProvider;
import org.eclipse.jface.viewers.LabelProvider;
import org.eclipse.jface.viewers.TreeViewer;

import org.eclipse.jface.window.Window;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;

import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IPartListener2;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchPartReference;
import org.eclipse.ui.part.ViewPart;
import org.eclipse.ui.texteditor.ITextEditor;

import cr.ac.tec.siwa.eclipse.validation.SiwaUnsupportedElement;
import cr.ac.tec.siwa.eclipse.validation.SiwaUnsupportedElementType;
import cr.ac.tec.siwa.eclipse.validation.UnsupportedElementAnalyzer;

/**
 * Eclipse View used to manage project-specific
 * SIWA compatibility.
 *
 * The View provides:
 *
 * - detection of unrecognized functions/libraries;
 * - registration as SIWA-compatible;
 * - visualization of registered project elements;
 * - editing of registrations;
 * - removal of registrations.
 */
public final class SiwaUnsupportedElementsView
        extends ViewPart {

    public static final String VIEW_ID =
            "cr.ac.tec.siwa.eclipse.views.unsupportedElements";

    private static final String LIBRARIES =
            "Libraries";

    private static final String FUNCTIONS =
            "Functions";

    private Label fileLabel;
    private Label summaryLabel;

    /*
     * Unrecognized elements.
     */
    private TreeViewer unrecognizedViewer;
    private Button registerButton;

    private List<SiwaUnsupportedElement> unrecognizedElements =
            new ArrayList<>();

    /*
     * Project-specific registered elements.
     */
    private TreeViewer registeredViewer;
    private Button editButton;
    private Button removeButton;

    private List<SiwaRegisteredElement> registeredElements =
            new ArrayList<>();

    /*
     * Active editor.
     */
    private ITextEditor trackedEditor;
    private IDocument trackedDocument;

    private IDocumentListener documentListener;
    private IPartListener2 partListener;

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

        createHeader(
                parent);

        createUnrecognizedSection(
                parent);

        createRegisteredSection(
                parent);

        createPartListener();

        IWorkbenchPart activePart =
                getSite()
                        .getPage()
                        .getActivePart();

        attachEditor(
                activePart);
    }

    /**
     * Creates current-file and status labels.
     */
    private void createHeader(
            Composite parent) {

        fileLabel =
                new Label(
                        parent,
                        SWT.WRAP);

        fileLabel.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        fileLabel.setText(
                "Current file: -");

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
                "Open a C source file to manage compatibility.");
    }

    // =========================================================
    // UNRECOGNIZED SECTION
    // =========================================================

    private void createUnrecognizedSection(
            Composite parent) {

        Group group =
                new Group(
                        parent,
                        SWT.NONE);

        group.setText(
                "Unrecognized Elements");

        group.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true));

        group.setLayout(
                new GridLayout(
                        1,
                        false));

        unrecognizedViewer =
                new TreeViewer(
                        group,
                        SWT.BORDER
                                | SWT.V_SCROLL
                                | SWT.H_SCROLL);

        GridData treeData =
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true);

        treeData.heightHint =
                130;

        unrecognizedViewer
                .getTree()
                .setLayoutData(
                        treeData);

        unrecognizedViewer.setContentProvider(
                new UnsupportedContentProvider());

        unrecognizedViewer.setLabelProvider(
                new UnsupportedLabelProvider());

        unrecognizedViewer.setInput(
                unrecognizedElements);

        registerButton =
                new Button(
                        group,
                        SWT.PUSH);

        registerButton.setText(
                "Register as SIWA Compatible");

        registerButton.setLayoutData(
                new GridData(
                        SWT.RIGHT,
                        SWT.CENTER,
                        false,
                        false));

        registerButton.setEnabled(
                false);

        unrecognizedViewer
        .addSelectionChangedListener(
                event -> {

                    /*
                     * Disable actions associated with
                     * registered elements without changing
                     * the other viewer selection.
                     *
                     * Changing the other viewer selection
                     * here would trigger its selection
                     * listener and could create a recursive
                     * event loop.
                     */
                    editButton.setEnabled(
                            false);

                    removeButton.setEnabled(
                            false);

                    updateRegisterButton();
                });

        registerButton.addListener(
                SWT.Selection,
                event ->
                        registerSelectedElement());
    }

    // =========================================================
    // REGISTERED SECTION
    // =========================================================

    private void createRegisteredSection(
            Composite parent) {

        Group group =
                new Group(
                        parent,
                        SWT.NONE);

        group.setText(
                "Project Registered Elements");

        group.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true));

        group.setLayout(
                new GridLayout(
                        1,
                        false));

        registeredViewer =
                new TreeViewer(
                        group,
                        SWT.BORDER
                                | SWT.V_SCROLL
                                | SWT.H_SCROLL);

        GridData treeData =
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true);

        treeData.heightHint =
                130;

        registeredViewer
                .getTree()
                .setLayoutData(
                        treeData);

        registeredViewer.setContentProvider(
                new RegisteredContentProvider());

        registeredViewer.setLabelProvider(
                new RegisteredLabelProvider());

        registeredViewer.setInput(
                registeredElements);

        /*
         * Button row.
         */
        Composite buttonBar =
                new Composite(
                        group,
                        SWT.NONE);

        buttonBar.setLayoutData(
                new GridData(
                        SWT.RIGHT,
                        SWT.CENTER,
                        false,
                        false));

        buttonBar.setLayout(
                new GridLayout(
                        2,
                        false));

        editButton =
                new Button(
                        buttonBar,
                        SWT.PUSH);

        editButton.setText(
                "Edit...");

        editButton.setEnabled(
                false);

        removeButton =
                new Button(
                        buttonBar,
                        SWT.PUSH);

        removeButton.setText(
                "Remove");

        removeButton.setEnabled(
                false);

        registeredViewer
        .addSelectionChangedListener(
                event -> {

                    /*
                     * Disable the registration action
                     * without modifying the selection
                     * of the other viewer.
                     */
                    registerButton.setEnabled(
                            false);

                    updateRegisteredButtons();
                });

        editButton.addListener(
                SWT.Selection,
                event ->
                        editSelectedElement());

        removeButton.addListener(
                SWT.Selection,
                event ->
                        removeSelectedElement());
    }

    // =========================================================
    // ECLIPSE PART TRACKING
    // =========================================================

    private void createPartListener() {

        partListener =
                new IPartListener2() {

                    @Override
                    public void partActivated(
                            IWorkbenchPartReference partRef) {

                        attachEditor(
                                partRef.getPart(false));
                    }

                    @Override
                    public void partOpened(
                            IWorkbenchPartReference partRef) {

                        attachEditor(
                                partRef.getPart(false));
                    }

                    @Override
                    public void partInputChanged(
                            IWorkbenchPartReference partRef) {

                        attachEditor(
                                partRef.getPart(false));
                    }

                    @Override
                    public void partClosed(
                            IWorkbenchPartReference partRef) {

                        IWorkbenchPart part =
                                partRef.getPart(false);

                        if (part == trackedEditor) {

                            detachEditor();
                            showNoFile();
                        }
                    }

                    @Override
                    public void partBroughtToTop(
                            IWorkbenchPartReference partRef) {
                        // No action required.
                    }

                    @Override
                    public void partDeactivated(
                            IWorkbenchPartReference partRef) {
                        // No action required.
                    }

                    @Override
                    public void partHidden(
                            IWorkbenchPartReference partRef) {
                        // No action required.
                    }

                    @Override
                    public void partVisible(
                            IWorkbenchPartReference partRef) {
                        // No action required.
                    }
                };

        getSite()
                .getWorkbenchWindow()
                .getPartService()
                .addPartListener(
                        partListener);
    }

    // =========================================================
    // EDITOR TRACKING
    // =========================================================

    private void attachEditor(
            IWorkbenchPart workbenchPart) {

        if (!(workbenchPart
                instanceof ITextEditor textEditor)) {

            return;
        }

        IFile file =
                resolveFile(
                        textEditor);

        if (!isCFile(
                file)) {

            return;
        }

        if (trackedEditor == textEditor) {

            refreshAnalysis();
            return;
        }

        detachEditor();

        trackedEditor =
                textEditor;

        trackedDocument =
                textEditor
                        .getDocumentProvider()
                        .getDocument(
                                textEditor
                                        .getEditorInput());

        if (trackedDocument == null) {

            showNoFile();
            return;
        }

        documentListener =
                new IDocumentListener() {

                    @Override
                    public void documentAboutToBeChanged(
                            DocumentEvent event) {
                        // No action required.
                    }

                    @Override
                    public void documentChanged(
                            DocumentEvent event) {

                        asyncRefresh();
                    }
                };

        trackedDocument.addDocumentListener(
                documentListener);

        refreshAnalysis();
    }

    private void detachEditor() {

        if (trackedDocument != null
                && documentListener != null) {

            trackedDocument
                    .removeDocumentListener(
                            documentListener);
        }

        trackedEditor = null;
        trackedDocument = null;
        documentListener = null;
    }

    private void asyncRefresh() {

        if (getSite() == null
                || getSite().getShell() == null
                || getSite()
                        .getShell()
                        .isDisposed()) {

            return;
        }

        getSite()
                .getShell()
                .getDisplay()
                .asyncExec(
                        this::refreshAnalysis);
    }

    // =========================================================
    // REFRESH
    // =========================================================

    private void refreshAnalysis() {

        if (trackedEditor == null
                || trackedDocument == null
                || unrecognizedViewer == null
                || registeredViewer == null
                || unrecognizedViewer
                        .getControl()
                        .isDisposed()) {

            showNoFile();
            return;
        }

        IFile file =
                resolveFile(
                        trackedEditor);

        if (!isCFile(
                file)) {

            showNoFile();
            return;
        }

        IProject project =
                file.getProject();

        /*
         * Elements currently not recognized.
         */
        unrecognizedElements =
                UnsupportedElementAnalyzer
                        .analyze(
                                trackedDocument.get(),
                                project);

        /*
         * Elements explicitly registered
         * by this project.
         */
        try {

            registeredElements =
                    SiwaCompatibilityStore
                            .getRegisteredElements(
                                    project);

        } catch (CoreException exception) {

            registeredElements =
                    new ArrayList<>();

            summaryLabel.setText(
                    "Unable to read project SIWA "
                            + "compatibility configuration.");

            refreshViewers();

            return;
        }

        fileLabel.setText(
                "Current file: "
                        + file.getName());

        int libraryCount = 0;
        int functionCount = 0;

        for (SiwaUnsupportedElement element
                : unrecognizedElements) {

            if (element.type()
                    == SiwaUnsupportedElementType.LIBRARY) {

                libraryCount++;

            } else if (element.type()
                    == SiwaUnsupportedElementType.FUNCTION) {

                functionCount++;
            }
        }

        int total =
                libraryCount
                + functionCount;

        if (total == 0) {

            summaryLabel.setText(
                    "No unrecognized SIWA elements detected.");

        } else {

            summaryLabel.setText(
                    total
                            + " unrecognized element(s): "
                            + functionCount
                            + " function(s), "
                            + libraryCount
                            + " library/libraries.");
        }

        refreshViewers();
    }

    private void refreshViewers() {

        unrecognizedViewer.setInput(
                unrecognizedElements);

        unrecognizedViewer.refresh();
        unrecognizedViewer.expandAll();

        registeredViewer.setInput(
                registeredElements);

        registeredViewer.refresh();
        registeredViewer.expandAll();

        registerButton.setEnabled(
                false);

        editButton.setEnabled(
                false);

        removeButton.setEnabled(
                false);

        parentLayout();
    }

    // =========================================================
    // REGISTER
    // =========================================================

    private void updateRegisterButton() {

        IStructuredSelection selection =
                unrecognizedViewer
                        .getStructuredSelection();

        boolean valid =
                selection.size() == 1
                        && selection
                                .getFirstElement()
                                instanceof SiwaUnsupportedElement;

        registerButton.setEnabled(
                valid);
    }

    private void registerSelectedElement() {

        IStructuredSelection selection =
                unrecognizedViewer
                        .getStructuredSelection();

        if (!(selection.getFirstElement()
                instanceof SiwaUnsupportedElement element)) {

            return;
        }

        IProject project =
                getCurrentProject();

        if (project == null) {
            return;
        }

        try {

            SiwaCompatibilityStore.register(
                    project,
                    element);

            refreshAnalysis();

            rebuildProject(
                    project);

        } catch (CoreException exception) {

            showOperationError(
                    "Unable to register '"
                            + element.name()
                            + "'.",
                    exception);
        }
    }

    // =========================================================
    // EDIT
    // =========================================================

    private void updateRegisteredButtons() {

        IStructuredSelection selection =
                registeredViewer
                        .getStructuredSelection();

        boolean valid =
                selection.size() == 1
                        && selection
                                .getFirstElement()
                                instanceof SiwaRegisteredElement;

        editButton.setEnabled(
                valid);

        removeButton.setEnabled(
                valid);
    }

    private void editSelectedElement() {

        IStructuredSelection selection =
                registeredViewer
                        .getStructuredSelection();

        if (!(selection.getFirstElement()
                instanceof SiwaRegisteredElement element)) {

            return;
        }

        IProject project =
                getCurrentProject();

        if (project == null) {
            return;
        }

        SiwaCompatibilityEditDialog dialog =
                new SiwaCompatibilityEditDialog(
                        getSite().getShell(),
                        element);

        if (dialog.open()
                != Window.OK) {

            return;
        }

        try {

            SiwaCompatibilityStore.update(
                    project,
                    element,
                    dialog.getResultName(),
                    dialog.getResultDescription());

            refreshAnalysis();

            rebuildProject(
                    project);

        } catch (CoreException exception) {

            showOperationError(
                    "Unable to edit '"
                            + element.name()
                            + "'.",
                    exception);
        }
    }

    // =========================================================
    // REMOVE
    // =========================================================

    private void removeSelectedElement() {

        IStructuredSelection selection =
                registeredViewer
                        .getStructuredSelection();

        if (!(selection.getFirstElement()
                instanceof SiwaRegisteredElement element)) {

            return;
        }

        IProject project =
                getCurrentProject();

        if (project == null) {
            return;
        }

        boolean confirmed =
                MessageDialog.openQuestion(
                        getSite().getShell(),
                        "Remove SIWA Compatibility",
                        "Remove '"
                                + element.name()
                                + "' from this project's "
                                + "SIWA compatibility configuration?");

        if (!confirmed) {
            return;
        }

        try {

            SiwaCompatibilityStore.remove(
                    project,
                    element);

            refreshAnalysis();

            rebuildProject(
                    project);

        } catch (CoreException exception) {

            showOperationError(
                    "Unable to remove '"
                            + element.name()
                            + "'.",
                    exception);
        }
    }

    // =========================================================
    // PROJECT UTILITIES
    // =========================================================

    private IProject getCurrentProject() {

        if (trackedEditor == null) {
            return null;
        }

        IFile file =
                resolveFile(
                        trackedEditor);

        return file == null
                ? null
                : file.getProject();
    }

    private static void rebuildProject(
            IProject project)
            throws CoreException {

        project.build(
                IncrementalProjectBuilder.FULL_BUILD,
                new NullProgressMonitor());
    }

    private void showOperationError(
            String message,
            Exception exception) {

        MessageDialog.openError(
                getSite().getShell(),
                "SIWA Compatibility",
                message
                        + "\n\n"
                        + (exception.getMessage() == null
                                ? "Unknown error."
                                : exception.getMessage()));
    }

    // =========================================================
    // NEUTRAL STATE
    // =========================================================

    private void showNoFile() {

        if (fileLabel == null
                || fileLabel.isDisposed()) {

            return;
        }

        fileLabel.setText(
                "Current file: -");

        summaryLabel.setText(
                "Open a C source file to manage compatibility.");

        unrecognizedElements =
                new ArrayList<>();

        registeredElements =
                new ArrayList<>();

        if (unrecognizedViewer != null
                && !unrecognizedViewer
                        .getControl()
                        .isDisposed()) {

            unrecognizedViewer.setInput(
                    unrecognizedElements);

            unrecognizedViewer.refresh();
        }

        if (registeredViewer != null
                && !registeredViewer
                        .getControl()
                        .isDisposed()) {

            registeredViewer.setInput(
                    registeredElements);

            registeredViewer.refresh();
        }

        if (registerButton != null
                && !registerButton.isDisposed()) {

            registerButton.setEnabled(
                    false);
        }

        if (editButton != null
                && !editButton.isDisposed()) {

            editButton.setEnabled(
                    false);
        }

        if (removeButton != null
                && !removeButton.isDisposed()) {

            removeButton.setEnabled(
                    false);
        }
    }

    private void parentLayout() {

        if (fileLabel != null
                && !fileLabel.isDisposed()) {

            fileLabel
                    .getParent()
                    .layout(
                            true,
                            true);
        }
    }

    // =========================================================
    // FILE UTILITIES
    // =========================================================

    private static IFile resolveFile(
            ITextEditor editor) {

        if (editor == null
                || editor.getEditorInput() == null) {

            return null;
        }

        if (editor.getEditorInput()
                instanceof IFileEditorInput input) {

            return input.getFile();
        }

        return null;
    }

    private static boolean isCFile(
            IFile file) {

        if (file == null) {
            return false;
        }

        String extension =
                file.getFileExtension();

        return extension != null
                && (extension.equalsIgnoreCase("c")
                || extension.equalsIgnoreCase("h"));
    }

    // =========================================================
    // UNRECOGNIZED TREE
    // =========================================================

    private final class UnsupportedContentProvider
            implements ITreeContentProvider {

        @Override
        public Object[] getElements(
                Object inputElement) {

            return new Object[] {
                    LIBRARIES,
                    FUNCTIONS
            };
        }

        @Override
        public Object[] getChildren(
                Object parentElement) {

            if (LIBRARIES.equals(
                    parentElement)) {

                return unrecognizedElements.stream()
                        .filter(element ->
                                element.type()
                                        == SiwaUnsupportedElementType.LIBRARY)
                        .toArray();
            }

            if (FUNCTIONS.equals(
                    parentElement)) {

                return unrecognizedElements.stream()
                        .filter(element ->
                                element.type()
                                        == SiwaUnsupportedElementType.FUNCTION)
                        .toArray();
            }

            return new Object[0];
        }

        @Override
        public Object getParent(
                Object element) {

            if (element
                    instanceof SiwaUnsupportedElement unsupported) {

                return unsupported.type()
                        == SiwaUnsupportedElementType.LIBRARY
                                ? LIBRARIES
                                : FUNCTIONS;
            }

            return null;
        }

        @Override
        public boolean hasChildren(
                Object element) {

            if (LIBRARIES.equals(
                    element)) {

                return unrecognizedElements.stream()
                        .anyMatch(item ->
                                item.type()
                                        == SiwaUnsupportedElementType.LIBRARY);
            }

            if (FUNCTIONS.equals(
                    element)) {

                return unrecognizedElements.stream()
                        .anyMatch(item ->
                                item.type()
                                        == SiwaUnsupportedElementType.FUNCTION);
            }

            return false;
        }
    }

    private static final class UnsupportedLabelProvider
            extends LabelProvider {

        @Override
        public String getText(
                Object element) {

            if (element
                    instanceof SiwaUnsupportedElement unsupported) {

                return unsupported.name()
                        + "   [line "
                        + unsupported.line()
                        + "]";
            }

            return String.valueOf(
                    element);
        }
    }

    // =========================================================
    // REGISTERED TREE
    // =========================================================

    private final class RegisteredContentProvider
            implements ITreeContentProvider {

        @Override
        public Object[] getElements(
                Object inputElement) {

            return new Object[] {
                    LIBRARIES,
                    FUNCTIONS
            };
        }

        @Override
        public Object[] getChildren(
                Object parentElement) {

            if (LIBRARIES.equals(
                    parentElement)) {

                return registeredElements.stream()
                        .filter(element ->
                                element.type()
                                        == SiwaUnsupportedElementType.LIBRARY)
                        .toArray();
            }

            if (FUNCTIONS.equals(
                    parentElement)) {

                return registeredElements.stream()
                        .filter(element ->
                                element.type()
                                        == SiwaUnsupportedElementType.FUNCTION)
                        .toArray();
            }

            return new Object[0];
        }

        @Override
        public Object getParent(
                Object element) {

            if (element
                    instanceof SiwaRegisteredElement registered) {

                return registered.type()
                        == SiwaUnsupportedElementType.LIBRARY
                                ? LIBRARIES
                                : FUNCTIONS;
            }

            return null;
        }

        @Override
        public boolean hasChildren(
                Object element) {

            if (LIBRARIES.equals(
                    element)) {

                return registeredElements.stream()
                        .anyMatch(item ->
                                item.type()
                                        == SiwaUnsupportedElementType.LIBRARY);
            }

            if (FUNCTIONS.equals(
                    element)) {

                return registeredElements.stream()
                        .anyMatch(item ->
                                item.type()
                                        == SiwaUnsupportedElementType.FUNCTION);
            }

            return false;
        }
    }

    private static final class RegisteredLabelProvider
            extends LabelProvider {

        @Override
        public String getText(
                Object element) {

            if (element
                    instanceof SiwaRegisteredElement registered) {

                if (registered.type()
                        == SiwaUnsupportedElementType.FUNCTION
                        && registered.description() != null
                        && !registered.description()
                                .isBlank()) {

                    return registered.name()
                            + "  -  "
                            + registered.description();
                }

                return registered.name();
            }

            return String.valueOf(
                    element);
        }
    }

    // =========================================================
    // LIFECYCLE
    // =========================================================

    @Override
    public void setFocus() {

        if (unrecognizedViewer != null
                && !unrecognizedViewer
                        .getControl()
                        .isDisposed()) {

            unrecognizedViewer
                    .getControl()
                    .setFocus();
        }
    }

    @Override
    public void dispose() {

        detachEditor();

        if (partListener != null) {

            getSite()
                    .getWorkbenchWindow()
                    .getPartService()
                    .removePartListener(
                            partListener);

            partListener = null;
        }

        super.dispose();
    }
}