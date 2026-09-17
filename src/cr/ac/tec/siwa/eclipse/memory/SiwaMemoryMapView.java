/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.memory;

import java.util.ArrayList;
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
import org.eclipse.swt.custom.SashForm;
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
 *
 * Stage 19.5-C:
 *
 * The View consumes the enriched memory architecture
 * introduced in Stage 19.5-A.
 *
 * The main interface is divided into two horizontal,
 * user-resizable columns:
 *
 * LEFT:
 *     SIWA Memory Regions
 *
 * RIGHT:
 *     Current C Mapping
 *
 * The View displays:
 *
 * - architectural range
 * - region type
 * - permissions
 * - supported access widths
 * - alignment policy
 * - bus endpoint
 * - routing-window information
 * - physical capacity when known
 * - backing physical memory
 * - known RTL/design issues
 * - endpoint-specific access semantics
 *
 * The View does not define architectural addresses
 * itself. All architecture information comes from
 * SiwaArchitecture / memory.json.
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
     * 0x00000800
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
     * will probably be located in DATA memory.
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

    // =========================================================
    // UI FIELDS
    // =========================================================

    /**
     * Main two-column resizable container.
     */
    private SashForm mainSashForm;

    /**
     * Memory-region tree.
     */
    private TreeViewer memoryViewer;

    /**
     * Current C mapping information.
     */
    private Label sourceLabel;
    private Label addressLabel;
    private Label regionLabel;
    private Label rangeLabel;
    private Label typeLabel;

    private Label permissionsLabel;
    private Label accessWidthsLabel;
    private Label endpointLabel;
    private Label alignmentLabel;
    private Label issuesLabel;

    private Label statusLabel;

    // =========================================================
    // CURRENTLY MONITORED EDITOR
    // =========================================================

    private ITextEditor trackedEditor;
    private IDocument trackedDocument;

    // =========================================================
    // EDITOR LISTENERS
    // =========================================================

    private IDocumentListener documentListener;

    private org.eclipse.jface.viewers.ISelectionChangedListener
            selectionListener;

    private IPartListener2 partListener;

    // =========================================================
    // VIEW CREATION
    // =========================================================

    /**
     * Creates the contents of the SIWA Memory Map View.
     *
     * Stage 19.5-C UI:
     *
     * The View is split horizontally using SashForm.
     *
     * Left:
     * SIWA Memory Regions
     *
     * Right:
     * Current C Mapping
     *
     * The separator can be moved by the user.
     */
    @Override
    public void createPartControl(
            Composite parent) {

        parent.setLayout(
                new GridLayout(
                        1,
                        false));

        /*
         * Main two-column resizable container.
         */
        mainSashForm =
                new SashForm(
                        parent,
                        SWT.HORIZONTAL);

        mainSashForm.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true));

        /*
         * LEFT COLUMN:
         *
         * Expandable SIWA memory map.
         */
        createMemoryMapSection(
                mainSashForm);

        /*
         * RIGHT COLUMN:
         *
         * Current C mapping information.
         */
        createCurrentMappingSection(
                mainSashForm);

        /*
         * Initial proportion:
         *
         * 55% -> SIWA Memory Regions
         * 45% -> Current C Mapping
         *
         * The user can drag the divider at runtime.
         */
        mainSashForm.setWeights(
                new int[] {
                        55,
                        45
                });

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

        attachEditor(
                activeEditor);
    }

    // =========================================================
    // MEMORY MAP TREE
    // =========================================================

    /**
     * Creates the expandable SIWA memory-region tree.
     *
     * This section occupies the LEFT side of the
     * horizontal SashForm.
     */
    private void createMemoryMapSection(
            Composite parent) {

        Group group =
                new Group(
                        parent,
                        SWT.NONE);

        group.setText(
                "SIWA Memory Regions");

        /*
         * The Group is a direct child of SashForm.
         *
         * SashForm controls the outer size, while the
         * GridLayout controls the content inside.
         */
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

        /*
         * Minimum practical height.
         *
         * The SashForm itself still controls the
         * available area.
         */
        viewerData.heightHint =
                280;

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
     *
     * This section occupies the RIGHT side of the
     * horizontal SashForm.
     */
    private void createCurrentMappingSection(
            Composite parent) {

        Group group =
                new Group(
                        parent,
                        SWT.NONE);

        group.setText(
                "Current C Mapping");

        /*
         * Two internal columns:
         *
         * field name | field value
         */
        group.setLayout(
                new GridLayout(
                        2,
                        false));

        createNameLabel(
                group,
                "Source:");

        sourceLabel =
                createValueLabel(
                        group);

        createNameLabel(
                group,
                "Detected address:");

        addressLabel =
                createValueLabel(
                        group);

        createNameLabel(
                group,
                "Memory region:");

        regionLabel =
                createValueLabel(
                        group);

        createNameLabel(
                group,
                "Range:");

        rangeLabel =
                createValueLabel(
                        group);

        createNameLabel(
                group,
                "Type:");

        typeLabel =
                createValueLabel(
                        group);

        createNameLabel(
                group,
                "Permissions:");

        permissionsLabel =
                createValueLabel(
                        group);

        createNameLabel(
                group,
                "Access widths:");

        accessWidthsLabel =
                createValueLabel(
                        group);

        createNameLabel(
                group,
                "Endpoint:");

        endpointLabel =
                createValueLabel(
                        group);

        createNameLabel(
                group,
                "Alignment:");

        alignmentLabel =
                createValueLabel(
                        group);

        createNameLabel(
                group,
                "Known issues:");

        issuesLabel =
                createValueLabel(
                        group);

        createNameLabel(
                group,
                "Status:");

        statusLabel =
                createValueLabel(
                        group);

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

        label.setText(
                text);

        /*
         * Keep field names aligned at the top when
         * the value wraps to multiple lines.
         */
        label.setLayoutData(
                new GridData(
                        SWT.LEFT,
                        SWT.TOP,
                        false,
                        false));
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

        GridData layoutData =
                new GridData(
                        SWT.FILL,
                        SWT.TOP,
                        true,
                        false);

        /*
         * Prevent the right column from forcing an
         * unnecessarily wide View when long known-issue
         * names are displayed.
         */
        layoutData.widthHint =
                260;

        label.setLayoutData(
                layoutData);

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
                                partRef.getPart(
                                        false));
                    }

                    @Override
                    public void partOpened(
                            IWorkbenchPartReference partRef) {

                        attachEditor(
                                partRef.getPart(
                                        false));
                    }

                    @Override
                    public void partClosed(
                            IWorkbenchPartReference partRef) {

                        IWorkbenchPart part =
                                partRef.getPart(
                                        false);

                        if (part == trackedEditor) {

                            detachEditor();

                            showNoEditor();
                        }
                    }

                    @Override
                    public void partInputChanged(
                            IWorkbenchPartReference partRef) {

                        attachEditor(
                                partRef.getPart(
                                        false));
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
        if (!isCSourceFile(
                file)) {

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
                                textEditor
                                        .getEditorInput());

        if (trackedDocument == null) {

            showNoEditor();

            return;
        }

        /*
         * Detect modifications in the source code.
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
                event ->
                        asyncUpdate();

        if (trackedEditor
                .getSelectionProvider()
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

        trackedEditor =
                null;

        trackedDocument =
                null;

        documentListener =
                null;

        selectionListener =
                null;
    }

    /**
     * Schedules a View refresh on the SWT UI thread.
     */
    private void asyncUpdate() {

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

        if (!isCSourceFile(
                file)) {

            showNoEditor();

            return;
        }

        if (trackedEditor
                .getSelectionProvider()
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
             * We can estimate DATA memory but cannot know
             * the exact linked address yet.
             */
            if (VARIABLE_PATTERN
                    .matcher(
                            currentLine)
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
         * Address is not represented by the current
         * architecture model.
         */
        if (region == null) {

            regionLabel.setText(
                    "Not defined");

            rangeLabel.setText("-");
            typeLabel.setText("-");

            permissionsLabel.setText("-");
            accessWidthsLabel.setText("-");
            endpointLabel.setText("-");
            alignmentLabel.setText("-");
            issuesLabel.setText("-");

            statusLabel.setText(
                    "Not mapped in the current SIWA profile");

            memoryViewer.setSelection(
                    StructuredSelection.EMPTY);

            relayoutView();

            return;
        }

        /*
         * Known architectural region.
         */
        regionLabel.setText(
                region.getName());

        rangeLabel.setText(
                formatAddress(
                        region.getStartAddress())
                        + " - "
                        + formatAddress(
                                region.getDeclaredEnd()));

        typeLabel.setText(
                region
                        .getRegionType()
                        .name());

        permissionsLabel.setText(
                formatPermissions(
                        region));

        accessWidthsLabel.setText(
                formatAccessWidths(
                        region));

        endpointLabel.setText(
                region.getBusEndpoint() == null
                        ? "-"
                        : region.getBusEndpoint());

        alignmentLabel.setText(
                region.getAlignmentPolicy() == null
                        ? "-"
                        : region
                                .getAlignmentPolicy()
                                .name());

        issuesLabel.setText(
                formatKnownIssues(
                        region));

        if (region.isValid()) {

            statusLabel.setText(
                    "Valid SIWA architectural region");

        } else {

            statusLabel.setText(
                    "INVALID for the current SIWA profile");
        }

        /*
         * Highlight and expand the corresponding region.
         */
        memoryViewer.setSelection(
                new StructuredSelection(
                        region),
                true);

        memoryViewer.setExpandedState(
                region,
                true);

        relayoutView();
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

        SiwaMemoryRegion dataRegion =
                SiwaArchitecture
                        .getInstance()
                        .getMemoryRegions()
                        .stream()
                        .filter(region ->
                                region.getRegionType()
                                        == SiwaMemoryRegion
                                                .RegionType
                                                .DATA_LOCAL)
                        .findFirst()
                        .orElse(null);

        addressLabel.setText(
                "Assigned after linking");

        if (dataRegion == null) {

            regionLabel.setText(
                    "Data memory (likely)");

            rangeLabel.setText("-");
            typeLabel.setText(
                    "DATA_LOCAL");

            permissionsLabel.setText("-");
            accessWidthsLabel.setText("-");
            endpointLabel.setText("-");
            alignmentLabel.setText("-");
            issuesLabel.setText("-");

        } else {

            regionLabel.setText(
                    dataRegion.getName()
                            + " (likely)");

            rangeLabel.setText(
                    formatAddress(
                            dataRegion
                                    .getStartAddress())
                            + " - "
                            + formatAddress(
                                    dataRegion
                                            .getDeclaredEnd()));

            typeLabel.setText(
                    dataRegion
                            .getRegionType()
                            .name());

            permissionsLabel.setText(
                    formatPermissions(
                            dataRegion));

            accessWidthsLabel.setText(
                    formatAccessWidths(
                            dataRegion));

            endpointLabel.setText(
                    dataRegion
                                    .getBusEndpoint()
                            == null
                                    ? "-"
                                    : dataRegion
                                            .getBusEndpoint());

            alignmentLabel.setText(
                    dataRegion
                                    .getAlignmentPolicy()
                            == null
                                    ? "-"
                                    : dataRegion
                                            .getAlignmentPolicy()
                                            .name());

            issuesLabel.setText(
                    formatKnownIssues(
                            dataRegion));

            memoryViewer.setSelection(
                    new StructuredSelection(
                            dataRegion),
                    true);

            memoryViewer.setExpandedState(
                    dataRegion,
                    true);
        }

        statusLabel.setText(
                "Probable DATA mapping only. "
                        + "Exact address requires linker/ELF data.");

        relayoutView();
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

        addressLabel.setText("-");
        regionLabel.setText("-");
        rangeLabel.setText("-");
        typeLabel.setText("-");

        permissionsLabel.setText("-");
        accessWidthsLabel.setText("-");
        endpointLabel.setText("-");
        alignmentLabel.setText("-");
        issuesLabel.setText("-");

        statusLabel.setText(
                message);

        if (memoryViewer != null) {

            memoryViewer.setSelection(
                    StructuredSelection.EMPTY);
        }

        relayoutView();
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

        permissionsLabel.setText("-");
        accessWidthsLabel.setText("-");
        endpointLabel.setText("-");
        alignmentLabel.setText("-");
        issuesLabel.setText("-");

        statusLabel.setText(
                "Waiting for C source code.");

        relayoutView();
    }

    /**
     * Recalculates the layout after dynamic labels
     * change their contents.
     *
     * This is especially useful for long known-issue
     * descriptions in the right column.
     */
    private void relayoutView() {

        if (mainSashForm == null
                || mainSashForm.isDisposed()) {

            return;
        }

        mainSashForm.layout(
                true,
                true);

        Composite parent =
                mainSashForm.getParent();

        if (parent != null
                && !parent.isDisposed()) {

            parent.layout(
                    true,
                    true);
        }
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
     * volatile unsigned int *spi =
     *     (volatile unsigned int *)0x00800000;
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

            builder.append(
                    '\n');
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
                && (extension.equalsIgnoreCase(
                        "c")
                || extension.equalsIgnoreCase(
                        "h"));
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
     * Converts a byte count to a readable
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

    /**
     * Formats R/W/X permissions.
     */
    private static String formatPermissions(
            SiwaMemoryRegion region) {

        StringBuilder builder =
                new StringBuilder();

        if (region.isReadable()) {

            builder.append(
                    "R");
        }

        if (region.isWritable()) {

            if (builder.length() > 0) {

                builder.append(
                        "/");
            }

            builder.append(
                    "W");
        }

        if (region.isExecutable()) {

            if (builder.length() > 0) {

                builder.append(
                        "/");
            }

            builder.append(
                    "X");
        }

        if (builder.length() == 0) {

            return "None";
        }

        return builder.toString();
    }

    /**
     * Formats supported access widths.
     */
    private static String formatAccessWidths(
            SiwaMemoryRegion region) {

        if (region.getAccessWidths().isEmpty()) {

            return "None";
        }

        return region
                .getAccessWidths()
                .stream()
                .map(Enum::name)
                .reduce(
                        (left, right) ->
                                left
                                        + ", "
                                        + right)
                .orElse(
                        "None");
    }

    /**
     * Formats known architectural/RTL issues.
     */
    private static String formatKnownIssues(
            SiwaMemoryRegion region) {

        if (region.getKnownIssues().isEmpty()) {

            return "None";
        }

        return region
                .getKnownIssues()
                .stream()
                .map(issue ->
                        issue.getId()
                                + " ["
                                + issue
                                        .getStatus()
                                        .name()
                                + "]")
                .reduce(
                        (left, right) ->
                                left
                                        + "; "
                                        + right)
                .orElse(
                        "None");
    }

    // =========================================================
    // TREE CONTENT PROVIDER
    // =========================================================

    /**
     * Provides expandable children displayed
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

            if (!(parentElement
                    instanceof SiwaMemoryRegion region)) {

                return new Object[0];
            }

            List<String> children =
                    new ArrayList<>();

            children.add(
                    "Start: "
                            + formatAddress(
                                    region
                                            .getStartAddress()));

            children.add(
                    "Declared End: "
                            + formatAddress(
                                    region
                                            .getDeclaredEnd()));

            children.add(
                    "Size: "
                            + formatSize(
                                    region
                                            .getSize()));

            children.add(
                    "Type: "
                            + region
                                    .getRegionType()
                                    .name());

            children.add(
                    "Permissions: "
                            + formatPermissions(
                                    region));

            children.add(
                    "Access Widths: "
                            + formatAccessWidths(
                                    region));

            children.add(
                    "Alignment: "
                            + (region
                                    .getAlignmentPolicy()
                                    == null
                                            ? "-"
                                            : region
                                                    .getAlignmentPolicy()
                                                    .name()));

            if (region.getDescription()
                    != null
                    && !region
                            .getDescription()
                            .isBlank()) {

                children.add(
                        "Description: "
                                + region
                                        .getDescription());
            }

            if (region.getBackingMemoryId()
                    != null) {

                children.add(
                        "Backing Memory: "
                                + region
                                        .getBackingMemoryId());
            }

            if (region.isRoutingWindow()) {

                children.add(
                        "Routing Window: Yes");

                if (region
                        .getRoutingWindowSizeBytes()
                        != null) {

                    children.add(
                            "Routing Size: "
                                    + formatSize(
                                            region
                                                    .getRoutingWindowSizeBytes()));
                }
            }

            if (region.getPhysicalCapacityBytes()
                    != null) {

                children.add(
                        "Physical Capacity: "
                                + formatSize(
                                        region
                                                .getPhysicalCapacityBytes()));
            }

            if (region.getBusEndpoint()
                    != null) {

                children.add(
                        "Bus Endpoint: "
                                + region
                                        .getBusEndpoint());
            }

            for (SiwaMemoryRegion.KnownIssue issue
                    : region.getKnownIssues()) {

                children.add(
                        "Known Issue: "
                                + issue.getId()
                                + " ["
                                + issue
                                        .getStatus()
                                        .name()
                                + "]");

                if (issue.getDescription()
                        != null
                        && !issue
                                .getDescription()
                                .isBlank()) {

                    children.add(
                            "  "
                                    + issue
                                            .getDescription());
                }
            }

            for (SiwaMemoryRegion.SpecialAccessSemantic
                    semantic
                    : region
                            .getSpecialAccessSemantics()) {

                children.add(
                        semantic
                                .getOperation()
                                .name()
                                + " "
                                + semantic
                                        .getAccessWidth()
                                        .name()
                                + " -> "
                                + semantic
                                        .getSemantic()
                                + " ["
                                + semantic
                                        .getRisk()
                                        .name()
                                + "]");
            }

            children.add(
                    "Status: "
                            + (region.isValid()
                                    ? "Valid"
                                    : "Invalid"));

            return children.toArray();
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
                        + region
                                .getRegionType()
                                .name()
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
                && !memoryViewer
                        .getControl()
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

            partListener =
                    null;
        }

        mainSashForm =
                null;

        super.dispose();
    }
}