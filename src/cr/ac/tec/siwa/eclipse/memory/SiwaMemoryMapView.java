/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.memory;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.resources.IFile;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentListener;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.ITextSelection;

import org.eclipse.jface.viewers.ITreeContentProvider;
import org.eclipse.jface.viewers.LabelProvider;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.TreeViewer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;

import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IPartListener2;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchPartReference;
import org.eclipse.ui.part.ViewPart;
import org.eclipse.ui.texteditor.ITextEditor;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;
import cr.ac.tec.siwa.eclipse.model.SiwaMemoryRegion;

/**
 * Eclipse View that displays the SIWA memory map
 * and relates C memory accesses to SIWA architecture
 * regions.
 */
public final class SiwaMemoryMapView extends ViewPart {

    /**
     * Eclipse View identifier.
     */
    public static final String VIEW_ID =
            "cr.ac.tec.siwa.eclipse.views.memoryMap";

    /**
     * Detects hexadecimal addresses.
     *
     * Examples:
     *
     * 0x00001000
     * 0x00800000
     * 0x01FFFFFF
     */
    private static final Pattern HEX_ADDRESS_PATTERN =
            Pattern.compile(
                    "0[xX][0-9a-fA-F]+");

    /**
     * Simple heuristic for ordinary C variable
     * declarations.
     *
     * This is used only to indicate that a variable
     * will probably be located in RAM.
     *
     * The exact address cannot be known until the
     * linking stage.
     */
    private static final Pattern VARIABLE_PATTERN =
            Pattern.compile(
                    "\\b"
                    + "(?:static\\s+)?"
                    + "(?:const\\s+)?"
                    + "(?:volatile\\s+)?"
                    + "(?:"
                    + "uint8_t|int8_t|"
                    + "uint16_t|int16_t|"
                    + "uint32_t|int32_t|"
                    + "char|short|int|long|"
                    + "float|double"
                    + ")"
                    + "\\s+"
                    + "\\*?\\s*"
                    + "[A-Za-z_][A-Za-z0-9_]*");

    /*
     * Memory region tree.
     */
    private TreeViewer memoryViewer;

    /*
     * Current C mapping information.
     */
    private Label sourceLabel;
    private Label addressLabel;
    private Label regionLabel;
    private Label rangeLabel;
    private Label typeLabel;
    private Label statusLabel;

    /*
     * Currently monitored C editor.
     */
    private ITextEditor trackedEditor;
    private IDocument trackedDocument;

    /*
     * Editor listeners.
     */
    private IDocumentListener documentListener;

    private org.eclipse.jface.viewers.ISelectionChangedListener
            selectionListener;

    private IPartListener2 partListener;

    // =========================================================
    // VIEW CREATION
    // =========================================================

    /**
     * Creates the contents of the SIWA Memory Map View.
     */
    @Override
    public void createPartControl(
            Composite parent) {

        parent.setLayout(
                new GridLayout(
                        1,
                        false));

        /*
         * Top:
         * expandable SIWA memory map.
         */
        createMemoryMapSection(parent);

        /*
         * Bottom:
         * current C mapping information.
         */
        createCurrentMappingSection(parent);

        /*
         * Listen for editor changes.
         */
        createEditorListeners();

        /*
         * If a C editor is already open when the View
         * starts, attach to it immediately.
         */
        IEditorPart activeEditor =
                getSite()
                        .getPage()
                        .getActiveEditor();

        attachEditor(activeEditor);
    }

    // =========================================================
    // MEMORY MAP TREE
    // =========================================================

    /**
     * Creates the expandable SIWA memory-region tree.
     */
    private void createMemoryMapSection(
            Composite parent) {

        Group group =
                new Group(
                        parent,
                        SWT.NONE);

        group.setText(
                "SIWA Memory Regions");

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

        memoryViewer =
                new TreeViewer(
                        group,
                        SWT.BORDER
                                | SWT.V_SCROLL
                                | SWT.H_SCROLL);

        GridData viewerData =
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true);

        viewerData.heightHint = 240;

        memoryViewer
                .getTree()
                .setLayoutData(
                        viewerData);

        memoryViewer.setContentProvider(
                new MemoryContentProvider());

        memoryViewer.setLabelProvider(
                new MemoryLabelProvider());

        /*
         * The View does NOT define its own memory map.
         *
         * It reads the same architecture used by
         * MemoryValidator.
         */
        List<SiwaMemoryRegion> regions =
                SiwaArchitecture
                        .getInstance()
                        .getMemoryRegions();

        memoryViewer.setInput(
                regions);
    }

    // =========================================================
    // CURRENT C MAPPING
    // =========================================================

    /**
     * Creates the section that displays the memory
     * relationship of the C code near the cursor.
     */
    private void createCurrentMappingSection(
            Composite parent) {

        Group group =
                new Group(
                        parent,
                        SWT.NONE);

        group.setText(
                "Current C Mapping");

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

        createNameLabel(
                group,
                "Source:");

        sourceLabel =
                createValueLabel(group);

        createNameLabel(
                group,
                "Detected address:");

        addressLabel =
                createValueLabel(group);

        createNameLabel(
                group,
                "Memory region:");

        regionLabel =
                createValueLabel(group);

        createNameLabel(
                group,
                "Range:");

        rangeLabel =
                createValueLabel(group);

        createNameLabel(
                group,
                "Type:");

        typeLabel =
                createValueLabel(group);

        createNameLabel(
                group,
                "Status:");

        statusLabel =
                createValueLabel(group);

        showNoEditor();
    }

    /**
     * Creates a fixed-name label.
     */
    private static void createNameLabel(
            Composite parent,
            String text) {

        Label label =
                new Label(
                        parent,
                        SWT.NONE);

        label.setText(text);
    }

    /**
     * Creates a dynamic value label.
     */
    private static Label createValueLabel(
            Composite parent) {

        Label label =
                new Label(
                        parent,
                        SWT.WRAP);

        label.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        label.setText("-");

        return label;
    }

    // =========================================================
    // ECLIPSE EDITOR TRACKING
    // =========================================================

    /**
     * Registers listeners that allow the View to react
     * when the user changes the active Eclipse part.
     */
    private void createEditorListeners() {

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
                    public void partClosed(
                            IWorkbenchPartReference partRef) {

                        IWorkbenchPart part =
                                partRef.getPart(false);

                        if (part == trackedEditor) {

                            detachEditor();
                            showNoEditor();
                        }
                    }

                    @Override
                    public void partInputChanged(
                            IWorkbenchPartReference partRef) {

                        attachEditor(
                                partRef.getPart(false));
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

    /**
     * Starts monitoring an Eclipse Workbench part
     * when that part is a C text editor.
     *
     * @param workbenchPart active Eclipse part
     */
    private void attachEditor(
            IWorkbenchPart workbenchPart) {

        /*
         * Project Explorer, Problems, Console, etc.
         * are ignored.
         */
        if (!(workbenchPart
                instanceof ITextEditor textEditor)) {

            return;
        }

        IFile file =
                resolveEditorFile(
                        textEditor);

        /*
         * For this version we only monitor
         * C and header files.
         */
        if (!isCSourceFile(file)) {

            return;
        }

        /*
         * The same editor is already being tracked.
         * We only need to update the information.
         */
        if (trackedEditor == textEditor) {

            updateCurrentMapping();
            return;
        }

        /*
         * Stop listening to the previous editor.
         */
        detachEditor();

        trackedEditor =
                textEditor;

        trackedDocument =
                textEditor
                        .getDocumentProvider()
                        .getDocument(
                                textEditor.getEditorInput());

        if (trackedDocument == null) {

            showNoEditor();
            return;
        }

        /*
         * Detect modifications in the source code.
         *
         * Example:
         *
         * 0x00800000
         *
         * becomes:
         *
         * 0x00003000
         */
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

                        asyncUpdate();
                    }
                };

        trackedDocument.addDocumentListener(
                documentListener);

        /*
         * Detect cursor movement.
         */
        selectionListener =
                event -> asyncUpdate();

        if (trackedEditor.getSelectionProvider()
                != null) {

            trackedEditor
                    .getSelectionProvider()
                    .addSelectionChangedListener(
                            selectionListener);
        }

        /*
         * Initial mapping.
         */
        updateCurrentMapping();
    }

    /**
     * Stops monitoring the previously active editor.
     */
    private void detachEditor() {

        if (trackedDocument != null
                && documentListener != null) {

            trackedDocument
                    .removeDocumentListener(
                            documentListener);
        }

        if (trackedEditor != null
                && selectionListener != null
                && trackedEditor
                        .getSelectionProvider()
                        != null) {

            trackedEditor
                    .getSelectionProvider()
                    .removeSelectionChangedListener(
                            selectionListener);
        }

        trackedEditor = null;
        trackedDocument = null;

        documentListener = null;
        selectionListener = null;
    }

    /**
     * Schedules a View refresh on the SWT UI thread.
     */
    private void asyncUpdate() {

        if (getSite() == null
                || getSite().getShell() == null
                || getSite().getShell().isDisposed()) {

            return;
        }

        getSite()
                .getShell()
                .getDisplay()
                .asyncExec(
                        this::updateCurrentMapping);
    }

    // =========================================================
    // SOURCE ANALYSIS
    // =========================================================

    /**
     * Determines how the C code near the cursor
     * relates to the SIWA memory map.
     */
    private void updateCurrentMapping() {

        if (trackedEditor == null
                || trackedDocument == null
                || sourceLabel == null
                || sourceLabel.isDisposed()) {

            showNoEditor();
            return;
        }

        IFile file =
                resolveEditorFile(
                        trackedEditor);

        if (!isCSourceFile(file)) {

            showNoEditor();
            return;
        }

        if (trackedEditor.getSelectionProvider()
                == null) {

            showNoMapping(
                    file.getName(),
                    "No text selection is available.");

            return;
        }

        if (!(trackedEditor
                .getSelectionProvider()
                .getSelection()
                instanceof ITextSelection selection)) {

            showNoMapping(
                    file.getName(),
                    "No text selection is available.");

            return;
        }

        int lineNumber =
                selection.getStartLine();

        try {

            String currentLine =
                    getLine(
                            trackedDocument,
                            lineNumber);

            /*
             * A small context is analyzed because pointer
             * declarations may span several C lines.
             */
            String context =
                    getContext(
                            trackedDocument,
                            lineNumber,
                            2);

            sourceLabel.setText(
                    currentLine.isBlank()
                            ? "(blank line)"
                            : currentLine.trim());

            /*
             * First priority:
             * explicit hexadecimal address.
             */
            Matcher addressMatcher =
                    HEX_ADDRESS_PATTERN.matcher(
                            context);

            if (addressMatcher.find()) {

                String addressText =
                        addressMatcher.group();

                long address =
                        Long.parseUnsignedLong(
                                addressText.substring(2),
                                16);

                showAddressMapping(
                        address,
                        addressText);

                return;
            }

            /*
             * Second case:
             * ordinary C variable declaration.
             *
             * We can estimate RAM but cannot know
             * the exact linked address yet.
             */
            if (VARIABLE_PATTERN
                    .matcher(currentLine)
                    .find()) {

                showProbableRamMapping();

                return;
            }

            /*
             * No memory relationship detected.
             */
            showNoMapping(
                    currentLine.isBlank()
                            ? file.getName()
                            : currentLine.trim(),
                    "No explicit SIWA memory address "
                            + "was detected near the cursor.");

        } catch (BadLocationException
                | NumberFormatException exception) {

            showNoMapping(
                    file.getName(),
                    "Unable to determine the current mapping.");
        }
    }

    // =========================================================
    // EXPLICIT MEMORY ADDRESS
    // =========================================================

    /**
     * Shows the SIWA region associated with an
     * explicit hexadecimal address.
     */
    private void showAddressMapping(
            long address,
            String addressText) {

        addressLabel.setText(
                addressText);

        SiwaMemoryRegion region =
                SiwaArchitecture
                        .getInstance()
                        .getMemoryRegion(
                                address);

        /*
         * Address is not currently represented
         * by the architecture profile.
         */
        if (region == null) {

            regionLabel.setText(
                    "Not defined");

            rangeLabel.setText(
                    "-");

            typeLabel.setText(
                    "-");

            statusLabel.setText(
                    "Not mapped in the current SIWA profile");

            memoryViewer.setSelection(
                    StructuredSelection.EMPTY);

            return;
        }

        /*
         * Known region.
         */
        regionLabel.setText(
                region.getName());

        rangeLabel.setText(
                formatAddress(
                        region.getStartAddress())
                        + " - "
                        + formatAddress(
                                region.getEndAddress()));

        typeLabel.setText(
                region.getType());

        if (region.isValid()) {

            statusLabel.setText(
                    "Valid SIWA memory region");

        } else {

            statusLabel.setText(
                    "INVALID SIWA memory region");
        }

        /*
         * Highlight the corresponding memory region
         * in the expandable tree.
         */
        memoryViewer.setSelection(
                new StructuredSelection(
                        region),
                true);

        memoryViewer.setExpandedState(
                region,
                true);
    }

    // =========================================================
    // NORMAL C VARIABLE
    // =========================================================

    /**
     * Shows a conservative estimate for an ordinary
     * C variable declaration.
     *
     * Exact addresses can only be obtained after linking.
     */
    private void showProbableRamMapping() {

        SiwaMemoryRegion ramRegion =
                SiwaArchitecture
                        .getInstance()
                        .getMemoryRegions()
                        .stream()
                        .filter(region ->
                                "RAM".equalsIgnoreCase(
                                        region.getType()))
                        .findFirst()
                        .orElse(null);

        addressLabel.setText(
                "Assigned after linking");

        if (ramRegion == null) {

            regionLabel.setText(
                    "RAM (likely)");

            rangeLabel.setText(
                    "-");

            typeLabel.setText(
                    "RAM");

        } else {

            regionLabel.setText(
                    ramRegion.getName()
                            + " (likely)");

            rangeLabel.setText(
                    formatAddress(
                            ramRegion.getStartAddress())
                            + " - "
                            + formatAddress(
                                    ramRegion.getEndAddress()));

            typeLabel.setText(
                    ramRegion.getType());

            memoryViewer.setSelection(
                    new StructuredSelection(
                            ramRegion),
                    true);

            memoryViewer.setExpandedState(
                    ramRegion,
                    true);
        }

        statusLabel.setText(
                "Probable mapping only. "
                        + "Exact address requires linker/ELF data.");
    }

    // =========================================================
    // NEUTRAL STATES
    // =========================================================

    /**
     * Displays a state where no explicit mapping
     * has been detected.
     */
    private void showNoMapping(
            String source,
            String message) {

        sourceLabel.setText(
                source);

        addressLabel.setText(
                "-");

        regionLabel.setText(
                "-");

        rangeLabel.setText(
                "-");

        typeLabel.setText(
                "-");

        statusLabel.setText(
                message);

        if (memoryViewer != null) {

            memoryViewer.setSelection(
                    StructuredSelection.EMPTY);
        }
    }

    /**
     * Displays the state used when no C editor
     * is currently being tracked.
     */
    private void showNoEditor() {

        if (sourceLabel == null
                || sourceLabel.isDisposed()) {

            return;
        }

        sourceLabel.setText(
                "Open a C source file.");

        addressLabel.setText("-");
        regionLabel.setText("-");
        rangeLabel.setText("-");
        typeLabel.setText("-");

        statusLabel.setText(
                "Waiting for C source code.");
    }

    // =========================================================
    // DOCUMENT UTILITIES
    // =========================================================

    /**
     * Returns a single source-code line.
     */
    private static String getLine(
            IDocument document,
            int lineNumber)
            throws BadLocationException {

        IRegion region =
                document.getLineInformation(
                        lineNumber);

        return document.get(
                region.getOffset(),
                region.getLength());
    }

    /**
     * Returns several lines around the cursor.
     *
     * This allows the View to understand declarations
     * such as:
     *
     * volatile uint32_t *uart =
     *     (volatile uint32_t *)0x00800000;
     */
    private static String getContext(
            IDocument document,
            int centerLine,
            int radius)
            throws BadLocationException {

        int firstLine =
                Math.max(
                        0,
                        centerLine - radius);

        int lastLine =
                Math.min(
                        document.getNumberOfLines() - 1,
                        centerLine + radius);

        StringBuilder builder =
                new StringBuilder();

        for (int line = firstLine;
                line <= lastLine;
                line++) {

            builder.append(
                    getLine(
                            document,
                            line));

            builder.append('\n');
        }

        return builder.toString();
    }

    /**
     * Resolves the Eclipse workspace file associated
     * with a text editor.
     */
    private static IFile resolveEditorFile(
            IEditorPart editor) {

        if (editor == null
                || editor.getEditorInput() == null) {

            return null;
        }

        if (editor.getEditorInput()
                instanceof IFileEditorInput fileInput) {

            return fileInput.getFile();
        }

        return null;
    }

    /**
     * Determines whether the file should be analyzed
     * by the C memory mapping View.
     */
    private static boolean isCSourceFile(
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
    // FORMATTING UTILITIES
    // =========================================================

    /**
     * Formats a SIWA memory address using eight
     * hexadecimal digits.
     */
    private static String formatAddress(
            long address) {

        return String.format(
                "0x%08X",
                address);
    }

    /**
     * Converts a byte count to a more readable
     * representation.
     */
    private static String formatSize(
            long bytes) {

        long megabyte =
                1024L * 1024L;

        if (bytes >= megabyte
                && bytes % megabyte == 0) {

            return (bytes / megabyte)
                    + " MB";
        }

        if (bytes >= 1024L
                && bytes % 1024L == 0) {

            return (bytes / 1024L)
                    + " KB";
        }

        return bytes
                + " bytes";
    }

    // =========================================================
    // TREE CONTENT PROVIDER
    // =========================================================

    /**
     * Provides the expandable children displayed
     * for each SIWA memory region.
     */
    private static final class MemoryContentProvider
            implements ITreeContentProvider {

        @Override
        public Object[] getElements(
                Object inputElement) {

            if (inputElement
                    instanceof List<?> list) {

                return list.toArray();
            }

            return new Object[0];
        }

        @Override
        public Object[] getChildren(
                Object parentElement) {

            if (parentElement
                    instanceof SiwaMemoryRegion region) {

                return new Object[] {

                        "Start: "
                                + formatAddress(
                                        region.getStartAddress()),

                        "End: "
                                + formatAddress(
                                        region.getEndAddress()),

                        "Size: "
                                + formatSize(
                                        region.getSize()),

                        "Type: "
                                + region.getType(),

                        "Status: "
                                + (region.isValid()
                                        ? "Valid"
                                        : "Invalid")
                };
            }

            return new Object[0];
        }

        @Override
        public Object getParent(
                Object element) {

            return null;
        }

        @Override
        public boolean hasChildren(
                Object element) {

            return element
                    instanceof SiwaMemoryRegion;
        }
    }

    // =========================================================
    // TREE LABEL PROVIDER
    // =========================================================

    /**
     * Controls how SIWA memory regions are displayed
     * in the expandable memory tree.
     */
    private static final class MemoryLabelProvider
            extends LabelProvider {

        @Override
        public String getText(
                Object element) {

            if (element
                    instanceof SiwaMemoryRegion region) {

                return region.getName()
                        + "  ["
                        + region.getType()
                        + "]"
                        + (region.isValid()
                                ? ""
                                : "  - INVALID");
            }

            return String.valueOf(
                    element);
        }
    }

    // =========================================================
    // VIEW LIFECYCLE
    // =========================================================

    /**
     * Gives keyboard focus to the memory-region tree.
     */
    @Override
    public void setFocus() {

        if (memoryViewer != null
                && memoryViewer.getControl() != null
                && !memoryViewer.getControl()
                        .isDisposed()) {

            memoryViewer
                    .getControl()
                    .setFocus();
        }
    }

    /**
     * Releases Eclipse listeners when the View
     * is closed.
     */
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