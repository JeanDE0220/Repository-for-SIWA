/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Vista de Eclipse que muestra el mapa de memoria de SIWA y relaciona
 * los accesos de memoria escritos en C con las regiones definidas por
 * la arquitectura.
 *
 * La interfaz principal se divide en dos columnas horizontales cuyo
 * tamaño puede ajustar el usuario:
 *
 * IZQUIERDA:
 *     SIWA Memory Regions
 *
 * DERECHA:
 *     Current C Mapping
 *
 * La vista muestra:
 *
 * - rango arquitectónico
 * - tipo de región
 * - permisos
 * - anchos de acceso soportados
 * - política de alineamiento
 * - endpoint del bus
 * - información de la ventana de enrutamiento
 * - capacidad física, cuando se conoce
 * - memoria física de respaldo
 * - problemas conocidos de RTL/diseño
 * - semántica de acceso específica del endpoint
 *
 * La vista no define direcciones arquitectónicas por sí misma.
 * Toda la información de arquitectura proviene de
 * SiwaArchitecture / memory.json.
 */
public final class SiwaMemoryMapView extends ViewPart {

    /**
     * Identificador de la vista en Eclipse.
     */
    public static final String VIEW_ID =
            "cr.ac.tec.siwa.eclipse.views.memoryMap";

    /**
     * Detecta direcciones expresadas en hexadecimal.
     *
     * Ejemplos:
     *
     * 0x00000800
     * 0x00800000
     * 0x01FFFFFF
     */
    private static final Pattern HEX_ADDRESS_PATTERN =
            Pattern.compile(
                    "0[xX][0-9a-fA-F]+");

    /**
     * Heurística sencilla para detectar declaraciones ordinarias
     * de variables en C.
     *
     * Se utiliza únicamente para indicar que una variable
     * probablemente estará ubicada en la memoria DATA.
     *
     * La dirección exacta no puede conocerse hasta completar
     * el enlazado.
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
    // CAMPOS DE LA INTERFAZ
    // =========================================================

    /**
     * Contenedor principal redimensionable de dos columnas.
     */
    private SashForm mainSashForm;

    /**
     * Árbol de regiones de memoria.
     */
    private TreeViewer memoryViewer;

    /**
     * Información del mapeo C actual.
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
    // EDITOR MONITOREADO ACTUALMENTE
    // =========================================================

    private ITextEditor trackedEditor;
    private IDocument trackedDocument;

    // =========================================================
    // LISTENERS DEL EDITOR
    // =========================================================

    private IDocumentListener documentListener;

    private org.eclipse.jface.viewers.ISelectionChangedListener
            selectionListener;

    private IPartListener2 partListener;

    // =========================================================
    // CREACIÓN DE LA VISTA
    // =========================================================

    /**
     * Crea el contenido de la vista SIWA Memory Map.
     *
     * La vista se divide horizontalmente mediante un {@link SashForm}.
     *
     * Izquierda:
     * SIWA Memory Regions
     *
     * Derecha:
     * Current C Mapping
     *
     * El usuario puede desplazar el separador entre ambas áreas.
     */
    @Override
    public void createPartControl(
            Composite parent) {

        parent.setLayout(
                new GridLayout(
                        1,
                        false));

        /*
         * Contenedor principal redimensionable de dos columnas.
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
         * COLUMNA IZQUIERDA:
         *
         * Mapa expandible de memoria SIWA.
         */
        createMemoryMapSection(
                mainSashForm);

        /*
         * COLUMNA DERECHA:
         *
         * Información del mapeo C actual.
         */
        createCurrentMappingSection(
                mainSashForm);

        /*
         * Proporción inicial:
         *
         * 55% -> SIWA Memory Regions
         * 45% -> Current C Mapping
         *
         * El usuario puede arrastrar el divisor durante la ejecución.
         */
        mainSashForm.setWeights(
                new int[] {
                        55,
                        45
                });

        /*
         * Escuchar cambios del editor.
         */
        createEditorListeners();

        /*
         * Si al iniciar la vista ya existe un editor C abierto,
         * se asocia inmediatamente con él.
         */
        IEditorPart activeEditor =
                getSite()
                        .getPage()
                        .getActiveEditor();

        attachEditor(
                activeEditor);
    }

    // =========================================================
    // ÁRBOL DEL MAPA DE MEMORIA
    // =========================================================

    /**
     * Crea el árbol expandible de regiones de memoria de SIWA.
     *
     * Esta sección ocupa el lado izquierdo del SashForm horizontal.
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
         * El Group es un hijo directo de SashForm.
         *
         * SashForm controla el tamaño exterior, mientras que
         * GridLayout organiza el contenido interno.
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
         * Altura mínima práctica.
         *
         * SashForm continúa controlando el área disponible.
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
         * La vista NO define su propio mapa de memoria.
         *
         * Utiliza la misma arquitectura consumida por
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
    // MAPEO C ACTUAL
    // =========================================================

    /**
     * Crea la sección que muestra la relación de memoria del código C
     * cercano al cursor.
     *
     * Esta sección ocupa el lado derecho del SashForm horizontal.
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
         * Dos columnas internas:
         *
         * nombre del campo | valor del campo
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
     * Crea una etiqueta de nombre fijo.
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
         * Mantener los nombres de los campos alineados en la parte
         * superior cuando el valor ocupa varias líneas.
         */
        label.setLayoutData(
                new GridData(
                        SWT.LEFT,
                        SWT.TOP,
                        false,
                        false));
    }

    /**
     * Crea una etiqueta de valor dinámico.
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
         * Evitar que la columna derecha fuerce un ancho excesivo
         * de la vista cuando se muestran nombres largos de
         * problemas conocidos.
         */
        layoutData.widthHint =
                260;

        label.setLayoutData(
                layoutData);

        label.setText("-");

        return label;
    }

    // =========================================================
    // SEGUIMIENTO DEL EDITOR DE ECLIPSE
    // =========================================================

    /**
     * Registra escuchas para reaccionar cuando el usuario cambia
     * la parte activa de Eclipse.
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

                        // No se requiere ninguna acción.
                    }

                    @Override
                    public void partDeactivated(
                            IWorkbenchPartReference partRef) {

                        // No se requiere ninguna acción.
                    }

                    @Override
                    public void partHidden(
                            IWorkbenchPartReference partRef) {

                        // No se requiere ninguna acción.
                    }

                    @Override
                    public void partVisible(
                            IWorkbenchPartReference partRef) {

                        // No se requiere ninguna acción.
                    }
                };

        getSite()
                .getWorkbenchWindow()
                .getPartService()
                .addPartListener(
                        partListener);
    }

    /**
     * Comienza a monitorear una parte del Workbench de Eclipse cuando
     * corresponde a un editor de texto C.
     *
     * @param workbenchPart parte activa de Eclipse
     */
    private void attachEditor(
            IWorkbenchPart workbenchPart) {

        /*
         * Project Explorer, Problems, Console y otras partes
         * que no sean editores de texto se ignoran.
         */
        if (!(workbenchPart
                instanceof ITextEditor textEditor)) {

            return;
        }

        IFile file =
                resolveEditorFile(
                        textEditor);

        /*
         * La vista monitorea únicamente archivos C y de encabezado.
         */
        if (!isCSourceFile(
                file)) {

            return;
        }

        /*
         * El mismo editor ya está siendo monitoreado.
         * Solo es necesario actualizar la información mostrada.
         */
        if (trackedEditor == textEditor) {

            updateCurrentMapping();

            return;
        }

        /*
         * Dejar de escuchar el editor anterior.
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
         * Detectar modificaciones en el código fuente.
         */
        documentListener =
                new IDocumentListener() {

                    @Override
                    public void documentAboutToBeChanged(
                            DocumentEvent event) {

                        // No se requiere ninguna acción.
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
         * Detectar movimientos del cursor.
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
         * Realizar el mapeo inicial.
         */
        updateCurrentMapping();
    }

    /**
     * Deja de monitorear el editor activo previamente.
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
     * Programa una actualización de la vista en el hilo de interfaz SWT.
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
    // ANÁLISIS DEL CÓDIGO FUENTE
    // =========================================================

    /**
     * Determina cómo se relaciona el código C cercano al cursor con
     * el mapa de memoria de SIWA.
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
             * Se analiza un contexto pequeño porque las declaraciones
             * de punteros pueden abarcar varias líneas de C.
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
             * Primera prioridad:
             * dirección hexadecimal explícita.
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
             * Segundo caso:
             * declaración ordinaria de una variable C.
             *
             * Puede estimarse la memoria DATA, pero la dirección exacta
             * no se conoce hasta completar el enlazado.
             */
            if (VARIABLE_PATTERN
                    .matcher(
                            currentLine)
                    .find()) {

                showProbableRamMapping();

                return;
            }

            /*
             * No se detectó una relación con memoria.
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
    // DIRECCIÓN DE MEMORIA EXPLÍCITA
    // =========================================================

    /**
     * Muestra la región SIWA asociada con una dirección hexadecimal
     * explícita.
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
         * La dirección no está representada por el modelo
         * arquitectónico actual.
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
         * Región arquitectónica conocida.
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
         * Resaltar y expandir la región correspondiente.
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
    // VARIABLE C ORDINARIA
    // =========================================================

    /**
     * Muestra una estimación conservadora para una declaración
     * ordinaria de variable en C.
     *
     * Las direcciones exactas solo pueden determinarse después
     * del enlazado.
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
    // ESTADOS NEUTRALES
    // =========================================================

    /**
     * Muestra un estado en el que no se detectó un mapeo explícito.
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
     * Muestra el estado utilizado cuando no existe un editor C
     * monitoreado actualmente.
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
     * Recalcula la disposición después de cambios en el contenido de
     * las etiquetas dinámicas.
     *
     * Esto resulta especialmente útil cuando la columna derecha
     * muestra descripciones extensas de problemas conocidos.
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
    // UTILIDADES DEL DOCUMENTO
    // =========================================================

    /**
     * Obtiene una única línea de código fuente.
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
     * Obtiene varias líneas alrededor del cursor.
     *
     * Esto permite que la vista interprete declaraciones como:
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
     * Resuelve el archivo del workspace de Eclipse asociado con
     * un editor de texto.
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
     * Determina si el archivo debe ser analizado por la vista
     * de mapeo de memoria C.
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
    // UTILIDADES DE FORMATO
    // =========================================================

    /**
     * Formatea una dirección de memoria SIWA utilizando ocho
     * dígitos hexadecimales.
     */
    private static String formatAddress(
            long address) {

        return String.format(
                "0x%08X",
                address);
    }

    /**
     * Convierte una cantidad de bytes a una representación legible.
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
     * Formatea los permisos R/W/X de una región.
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
     * Formatea los anchos de acceso soportados.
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
     * Formatea los problemas arquitectónicos o de RTL conocidos.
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
    // PROVEEDOR DE CONTENIDO DEL ÁRBOL
    // =========================================================

    /**
     * Proporciona los elementos hijos expandibles mostrados para
     * cada región de memoria SIWA.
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
    // PROVEEDOR DE ETIQUETAS DEL ÁRBOL
    // =========================================================

    /**
     * Controla cómo se muestran las regiones de memoria SIWA en
     * el árbol expandible.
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
    // CICLO DE VIDA DE LA VISTA
    // =========================================================

    /**
     * Entrega el foco del teclado al árbol de regiones de memoria.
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
     * Libera las escuchas de Eclipse cuando se cierra la vista.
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