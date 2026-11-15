/* Created by: Jean Paul Dobrosky Espinoza */

/*
 * Proyecto: SIWA - complemento Eclipse.
 * Objetivo: OE3 - sistema de compatibilidad multifichero.
 *
 * Responsabilidad:
 * Administrar la vista de compatibilidad de funciones
 * y bibliotecas SIWA para proyectos Eclipse.
 *
 * Funcionalidades conservadas:
 *
 * - Identificación de elementos no registrados.
 * - Register as SIWA Compatible.
 * - Visualización de elementos registrados.
 * - Edit.
 * - Remove.
 * - Actualización del análisis.
 * - Asociación con el editor activo.
 * - Seguimiento de modificaciones del documento.
 * - Reconstrucción de validaciones del proyecto.
 *
 * Mejora OE3:
 *
 * Los elementos no reconocidos se agrupan
 * por identidad: tipo y nombre.
 *
 * Cada elemento agrupado conserva una lista
 * de ocurrencias con archivo y línea.
 *
 * El registro de un elemento se realiza una
 * sola vez, aunque aparezca en varios archivos.
 *
 * Importancia de los métodos:
 *
 * createPartControl:
 *   Construye la interfaz.
 *
 * attachEditor:
 *   Asocia el editor C activo.
 *
 * refreshAnalysis:
 *   Analiza los archivos C/H del proyecto
 *   y agrupa elementos repetidos.
 *
 * asyncRefresh:
 *   Evita reconstrucciones inmediatas
 *   después de cada carácter introducido.
 *
 * registerSelectedElement:
 *   Registra una identidad como compatible.
 *
 * editSelectedElement:
 *   Modifica un registro existente.
 *
 * removeSelectedElement:
 *   Elimina un registro y permite redetectarlo.
 *
 * rebuildProject:
 *   Solicita al builder la actualización
 *   de los diagnósticos SIWA.
 *
 * Variables importantes:
 *
 * trackedEditor:
 *   Editor asociado con la vista.
 *
 * trackedDocument:
 *   Texto actual del editor, incluso sin guardar.
 *
 * unrecognizedElements:
 *   Identidades no registradas agrupadas.
 *
 * registeredElements:
 *   Elementos registrados en el proyecto.
 *
 * refreshRevision:
 *   Identifica actualizaciones obsoletas del documento.
 *
 * partListener:
 *   Detecta cambios de editores Eclipse.
 */

package cr.ac.tec.siwa.eclipse.compatibility;

import java.io.IOException;
import java.io.InputStream;

import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IncrementalProjectBuilder;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Status;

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
 * Vista Eclipse para administrar compatibilidad SIWA.
 *
 * Los elementos se reconocen a nivel de proyecto.
 * Las ocurrencias conservan archivo y línea.
 *
 * Register, Edit y Remove mantienen los servicios
 * de persistencia existentes.
 */
public final class SiwaUnsupportedElementsView
        extends ViewPart {

    /**
     * Identificador de la vista registrado en plugin.xml.
     */
    public static final String VIEW_ID =
            "cr.ac.tec.siwa.eclipse.views.unsupportedElements";

    /**
     * Categorías principales de los árboles.
     */
    private static final String LIBRARIES =
            "Libraries";

    private static final String FUNCTIONS =
            "Functions";

    // =========================================================
    // CABECERA DE LA VISTA
    // =========================================================

    /**
     * Identifica el proyecto y el editor asociado.
     */
    private Label fileLabel;

    /**
     * Presenta el resumen del análisis.
     */
    private Label summaryLabel;

    // =========================================================
    // ELEMENTOS NO REGISTRADOS
    // =========================================================

    /**
     * Árbol de elementos pendientes de registro.
     */
    private TreeViewer unrecognizedViewer;

    /**
     * Botón que permite registrar compatibilidad.
     */
    private Button registerButton;

    /**
     * Identidades no reconocidas del proyecto.
     *
     * Cada identidad contiene sus ocurrencias.
     */
    private List<UnsupportedGroup> unrecognizedElements =
            new ArrayList<>();

    // =========================================================
    // ELEMENTOS REGISTRADOS
    // =========================================================

    /**
     * Árbol de registros específicos del proyecto.
     */
    private TreeViewer registeredViewer;

    private Button editButton;
    private Button removeButton;

    /**
     * Registros almacenados en el proyecto.
     */
    private List<SiwaRegisteredElement> registeredElements =
            new ArrayList<>();

    // =========================================================
    // SEGUIMIENTO DEL EDITOR
    // =========================================================

    /**
     * Editor actualmente asociado.
     */
    private ITextEditor trackedEditor;

    /**
     * Documento actual del editor.
     */
    private IDocument trackedDocument;

    private IDocumentListener documentListener;
    private IPartListener2 partListener;

    /**
     * Controla las actualizaciones pendientes.
     *
     * Evita analizar todo el proyecto después
     * de cada carácter durante una edición rápida.
     */
    private long refreshRevision;

    // =========================================================
    // CREACIÓN DE LA VISTA
    // =========================================================

    /**
     * Construye los componentes SWT de la vista.
     *
     * @param parent componente contenedor
     */
    @Override
    public void createPartControl(
            Composite parent) {

        parent.setLayout(
                new GridLayout(
                        1,
                        false));

        /*
         * Construir la cabecera de estado.
         */
        createHeader(parent);

        /*
         * Construir elementos no registrados.
         */
        createUnrecognizedSection(parent);

        /*
         * Construir elementos registrados.
         */
        createRegisteredSection(parent);

        /*
         * Detectar cambios en los editores.
         */
        createPartListener();

        /*
         * Asociar el editor activo si existe.
         */
        IWorkbenchPart activePart =
                getSite()
                        .getPage()
                        .getActivePart();

        attachEditor(activePart);
    }

    /**
     * Construye las etiquetas superiores.
     *
     * @param parent contenedor SWT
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
                "Proyecto: -");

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
                "Abre un archivo C para administrar compatibilidad.");
    }

    // =========================================================
    // SECCIÓN DE ELEMENTOS NO RECONOCIDOS
    // =========================================================

    /**
     * Construye el árbol de elementos no registrados
     * y su botón de registro.
     *
     * @param parent contenedor SWT
     */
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

        /*
         * Árbol de elementos por tipo e identidad.
         */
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

        treeData.heightHint = 130;

        unrecognizedViewer
                .getTree()
                .setLayoutData(treeData);

        unrecognizedViewer.setContentProvider(
                new UnsupportedContentProvider());

        unrecognizedViewer.setLabelProvider(
                new UnsupportedLabelProvider());

        unrecognizedViewer.setInput(
                unrecognizedElements);

        /*
         * Botón de registro.
         */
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

        registerButton.setEnabled(false);

        /*
         * Mantener la selección de ambos árboles
         * independiente.
         *
         * No modificar la selección del segundo
         * árbol desde este listener.
         */
        unrecognizedViewer.addSelectionChangedListener(
                event -> {

                    editButton.setEnabled(false);
                    removeButton.setEnabled(false);

                    updateRegisterButton();
                });

        /*
         * Registrar la identidad seleccionada.
         */
        registerButton.addListener(
                SWT.Selection,
                event -> registerSelectedElement());
    }

    // =========================================================
    // SECCIÓN DE ELEMENTOS REGISTRADOS
    // =========================================================

    /**
     * Construye el árbol de registros
     * y los botones Edit y Remove.
     *
     * @param parent contenedor SWT
     */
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

        treeData.heightHint = 130;

        registeredViewer
                .getTree()
                .setLayoutData(treeData);

        registeredViewer.setContentProvider(
                new RegisteredContentProvider());

        registeredViewer.setLabelProvider(
                new RegisteredLabelProvider());

        registeredViewer.setInput(
                registeredElements);

        /*
         * Barra de botones.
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

        /*
         * Botón Edit.
         */
        editButton =
                new Button(
                        buttonBar,
                        SWT.PUSH);

        editButton.setText("Edit...");
        editButton.setEnabled(false);

        /*
         * Botón Remove.
         */
        removeButton =
                new Button(
                        buttonBar,
                        SWT.PUSH);

        removeButton.setText("Remove");
        removeButton.setEnabled(false);

        /*
         * Actualizar los botones según
         * el elemento registrado seleccionado.
         */
        registeredViewer.addSelectionChangedListener(
                event -> {

                    registerButton.setEnabled(false);

                    updateRegisteredButtons();
                });

        editButton.addListener(
                SWT.Selection,
                event -> editSelectedElement());

        removeButton.addListener(
                SWT.Selection,
                event -> removeSelectedElement());
    }

    // =========================================================
    // SEGUIMIENTO DE COMPONENTES ECLIPSE
    // =========================================================

    /**
     * Registra los eventos de apertura, activación,
     * cambio y cierre de los editores Eclipse.
     */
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
                        // No requiere acción.
                    }

                    @Override
                    public void partDeactivated(
                            IWorkbenchPartReference partRef) {
                        // No requiere acción.
                    }

                    @Override
                    public void partHidden(
                            IWorkbenchPartReference partRef) {
                        // No requiere acción.
                    }

                    @Override
                    public void partVisible(
                            IWorkbenchPartReference partRef) {
                        // No requiere acción.
                    }
                };

        getSite()
                .getWorkbenchWindow()
                .getPartService()
                .addPartListener(partListener);
    }

    // =========================================================
    // ASOCIACIÓN CON EL EDITOR
    // =========================================================

    /**
     * Asocia un editor C con la vista.
     *
     * El documento permite incluir modificaciones
     * que todavía no están guardadas en disco.
     *
     * @param workbenchPart componente Eclipse
     */
    private void attachEditor(
            IWorkbenchPart workbenchPart) {

        if (!(workbenchPart
                instanceof ITextEditor textEditor)) {

            return;
        }

        IFile file =
                resolveFile(textEditor);

        if (!isCFile(file)) {

            return;
        }

        /*
         * Si es el mismo editor,
         * actualizar únicamente el análisis.
         */
        if (trackedEditor == textEditor) {

            refreshAnalysis();
            return;
        }

        /*
         * Retirar listeners anteriores
         * antes de asociar el nuevo documento.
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

            showNoFile();
            return;
        }

        /*
         * Seguir las modificaciones del documento.
         */
        documentListener =
                new IDocumentListener() {

                    @Override
                    public void documentAboutToBeChanged(
                            DocumentEvent event) {
                        // No requiere acción.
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

    /**
     * Desvincula el editor y sus listeners.
     *
     * Evita conservar referencias a documentos
     * de editores cerrados.
     */
    private void detachEditor() {

        /*
         * Invalidar actualizaciones pendientes.
         */
        refreshRevision++;

        if (trackedDocument != null
                && documentListener != null) {

            trackedDocument.removeDocumentListener(
                    documentListener);
        }

        trackedEditor = null;
        trackedDocument = null;
        documentListener = null;
    }

    /**
     * Programa una actualización del análisis.
     *
     * La espera breve evita recorrer todo el proyecto
     * después de cada tecla durante una edición rápida.
     */
    private void asyncRefresh() {

        if (getSite() == null
                || getSite().getShell() == null
                || getSite().getShell().isDisposed()) {

            return;
        }

        long revision =
                ++refreshRevision;

        getSite()
                .getShell()
                .getDisplay()
                .timerExec(
                        180,
                        () -> {

                            if (revision != refreshRevision) {
                                return;
                            }

                            if (getSite() == null
                                    || getSite().getShell() == null
                                    || getSite().getShell().isDisposed()) {

                                return;
                            }

                            refreshAnalysis();
                        });
    }

    // =========================================================
    // ANÁLISIS INTEGRAL DEL PROYECTO
    // =========================================================

    /**
     * Actualiza los elementos de compatibilidad
     * considerando todos los archivos C/H del proyecto.
     *
     * OE3:
     *
     * Un mismo nombre se representa una sola vez
     * dentro de su categoría.
     *
     * Las referencias conservan su archivo y línea.
     *
     * El texto del editor activo tiene prioridad
     * sobre el contenido guardado de ese archivo.
     */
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

        IFile activeFile =
                resolveFile(trackedEditor);

        if (!isCFile(activeFile)) {

            showNoFile();
            return;
        }

        IProject project =
                activeFile.getProject();

        String activeSource =
                trackedDocument.get();

        /*
         * Agrupar por tipo y nombre.
         *
         * Una función y una biblioteca pueden
         * compartir texto, pero no identidad.
         */
        Map<ElementKey, UnsupportedGroup> grouped =
                new LinkedHashMap<>();

        try {

            /*
             * Obtener implementaciones externas
             * de los archivos C del proyecto.
             */
            Set<String> projectDefinitions =
                    UnsupportedElementAnalyzer
                            .collectProjectFunctionDefinitions(
                                    project,
                                    activeFile,
                                    activeSource);

            /*
             * Recorrer los archivos C/H.
             *
             * Mantener cada ocurrencia asociada
             * con su recurso de origen.
             */
            project.accept(
                    resource -> {

                        if (!(resource instanceof IFile file)
                                || !isCFile(file)) {

                            return true;
                        }

                        /*
                         * El editor activo puede contener
                         * cambios todavía sin guardar.
                         */
                        String source;

                        if (file.equals(activeFile)) {

                            source =
                                    activeSource;

                        } else {

                            source =
                                    readSource(file);
                        }

                        /*
                         * Analizar utilizando el mismo
                         * índice externo del proyecto.
                         */
                        List<SiwaUnsupportedElement> detected =
                                UnsupportedElementAnalyzer
                                        .analyze(
                                                source,
                                                project,
                                                projectDefinitions);

                        for (SiwaUnsupportedElement element
                                : detected) {

                            ElementKey key =
                                    new ElementKey(
                                            element.type(),
                                            element.name());

                            /*
                             * Crear una identidad solamente
                             * en su primera aparición.
                             */
                            UnsupportedGroup group =
                                    grouped.computeIfAbsent(
                                            key,
                                            ignored ->
                                                    new UnsupportedGroup(
                                                            element.type(),
                                                            element.name()));

                            /*
                             * Conservar la ubicación exacta.
                             */
                            group.addOccurrence(
                                    file.getProjectRelativePath()
                                            .toString(),
                                    element.line());
                        }

                        return true;
                    });

            /*
             * Conservar la lectura original de registros.
             *
             * No modificar la persistencia JSON.
             */
            registeredElements =
                    SiwaCompatibilityStore
                            .getRegisteredElements(
                                    project);

            unrecognizedElements =
                    new ArrayList<>(
                            grouped.values());

        } catch (CoreException
                | IllegalStateException exception) {

            /*
             * No presentar resultados incompletos
             * como una validación satisfactoria.
             */
            unrecognizedElements =
                    new ArrayList<>();

            registeredElements =
                    new ArrayList<>();

            fileLabel.setText(
                    "Proyecto: "
                    + project.getName());

            summaryLabel.setText(
                    "Error al analizar compatibilidad SIWA: "
                    + exception.getMessage());

            refreshViewers();
            return;
        }

        /*
         * Identificar el proyecto y el editor.
         */
        fileLabel.setText(
                "Proyecto: "
                + project.getName()
                + " | Editor: "
                + activeFile.getName());

        int functionCount = 0;
        int libraryCount = 0;
        int occurrenceCount = 0;

        /*
         * Contar identidades y ocurrencias.
         */
        for (UnsupportedGroup element
                : unrecognizedElements) {

            occurrenceCount +=
                    element.occurrences.size();

            if (element.type
                    == SiwaUnsupportedElementType.LIBRARY) {

                libraryCount++;

            } else if (element.type
                    == SiwaUnsupportedElementType.FUNCTION) {

                functionCount++;
            }
        }

        /*
         * Presentar el resumen de proyecto.
         */
        if (unrecognizedElements.isEmpty()) {

            summaryLabel.setText(
                    "Sin elementos de compatibilidad SIWA no registrados.");

        } else {

            summaryLabel.setText(
                    unrecognizedElements.size()
                    + " elementos únicos: "
                    + functionCount
                    + " funciones, "
                    + libraryCount
                    + " bibliotecas; "
                    + occurrenceCount
                    + " ocurrencias en el proyecto.");
        }

        refreshViewers();
    }

    /**
     * Lee un archivo del workspace utilizando UTF-8.
     *
     * @param file archivo Eclipse
     * @return contenido del archivo
     * @throws CoreException si falla la lectura
     */
    private static String readSource(
            IFile file)
            throws CoreException {

        try (InputStream input =
                file.getContents()) {

            return new String(
                    input.readAllBytes(),
                    StandardCharsets.UTF_8);

        } catch (IOException exception) {

            throw new CoreException(
                    Status.error(
                            "No se pudo leer "
                            + file.getFullPath(),
                            exception));
        }
    }

    // =========================================================
    // MODELOS INTERNOS DE AGRUPACIÓN
    // =========================================================

    /**
     * Identifica un elemento mediante tipo y nombre.
     *
     * No se modifica SiwaUnsupportedElement,
     * porque su contrato ya es utilizado por
     * otros componentes del plugin.
     */
    private record ElementKey(
            SiwaUnsupportedElementType type,
            String name) {
    }

    /**
     * Representa una única identidad no registrada.
     *
     * Contiene todas las ubicaciones donde aparece
     * dentro de los archivos del proyecto.
     */
    private static final class UnsupportedGroup {

        /**
         * Tipo de elemento: función o biblioteca.
         */
        private final SiwaUnsupportedElementType type;

        /**
         * Nombre utilizado para el registro.
         */
        private final String name;

        /**
         * Ubicaciones de todas sus ocurrencias.
         */
        private final List<SourceOccurrence> occurrences =
                new ArrayList<>();

        /**
         * Construye una identidad de compatibilidad.
         */
        private UnsupportedGroup(
                SiwaUnsupportedElementType type,
                String name) {

            this.type = type;
            this.name = name;
        }

        /**
         * Agrega una ubicación al elemento.
         *
         * @param source ruta relativa al proyecto
         * @param line línea de la ocurrencia
         */
        private void addOccurrence(
                String source,
                int line) {

            occurrences.add(
                    new SourceOccurrence(
                            this,
                            source,
                            line));
        }
    }

    /**
     * Representa una ubicación de un elemento.
     *
     * parent permite reconstruir la jerarquía
     * del árbol Eclipse.
     */
    private record SourceOccurrence(
            UnsupportedGroup parent,
            String source,
            int line) {
    }

    // =========================================================
    // ACTUALIZACIÓN DE LOS ÁRBOLES
    // =========================================================

    /**
     * Actualiza los dos árboles de compatibilidad.
     *
     * No modifica el estado persistente del proyecto.
     */
    private void refreshViewers() {

        unrecognizedViewer.setInput(
                unrecognizedElements);

        unrecognizedViewer.refresh();
        unrecognizedViewer.expandAll();

        registeredViewer.setInput(
                registeredElements);

        registeredViewer.refresh();
        registeredViewer.expandAll();

        /*
         * Desactivar acciones hasta que
         * exista una selección válida.
         */
        registerButton.setEnabled(false);
        editButton.setEnabled(false);
        removeButton.setEnabled(false);

        parentLayout();
    }

    // =========================================================
    // REGISTER
    // =========================================================

    /**
     * Habilita Register únicamente cuando
     * se selecciona una identidad completa.
     *
     * Las filas archivo/línea son ocurrencias,
     * no registros independientes.
     */
    private void updateRegisterButton() {

        IStructuredSelection selection =
                unrecognizedViewer
                        .getStructuredSelection();

        boolean valid =
                selection.size() == 1
                        && selection.getFirstElement()
                                instanceof UnsupportedGroup;

        registerButton.setEnabled(valid);
    }

    /**
     * Registra la identidad seleccionada
     * como compatible con SIWA.
     *
     * OE3:
     * El registro se realiza una sola vez
     * aunque existan varias ocurrencias.
     *
     * Se conserva SiwaCompatibilityStore.
     */
    private void registerSelectedElement() {

        IStructuredSelection selection =
                unrecognizedViewer
                        .getStructuredSelection();

        if (!(selection.getFirstElement()
                instanceof UnsupportedGroup element)) {

            return;
        }

        IProject project =
                getCurrentProject();

        if (project == null) {

            return;
        }

        try {

            /*
             * Adaptar la identidad agrupada
             * al contrato original del Store.
             *
             * No es necesario modificar
             * SiwaUnsupportedElement.java.
             */
            SiwaCompatibilityStore.register(
                    project,
                    new SiwaUnsupportedElement(
                            element.type,
                            element.name,
                            element.occurrences.get(0).line()));

            /*
             * Actualizar registros y elementos
             * pendientes de compatibilidad.
             */
            refreshAnalysis();

            /*
             * Actualizar los marcadores SIWA
             * del proyecto.
             */
            rebuildProject(project);

        } catch (CoreException exception) {

            showOperationError(
                    "No fue posible registrar '"
                    + element.name
                    + "'.",
                    exception);
        }
    }

    // =========================================================
    // EDIT
    // =========================================================

    /**
     * Habilita Edit y Remove únicamente
     * cuando se selecciona un registro.
     */
    private void updateRegisteredButtons() {

        IStructuredSelection selection =
                registeredViewer
                        .getStructuredSelection();

        boolean valid =
                selection.size() == 1
                        && selection.getFirstElement()
                                instanceof SiwaRegisteredElement;

        editButton.setEnabled(valid);
        removeButton.setEnabled(valid);
    }

    /**
     * Edita un registro de compatibilidad.
     *
     * Se conserva el diálogo original y
     * SiwaCompatibilityStore.update.
     */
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

        if (dialog.open() != Window.OK) {

            return;
        }

        try {

            /*
             * Conservar la actualización
             * de nombre y descripción.
             */
            SiwaCompatibilityStore.update(
                    project,
                    element,
                    dialog.getResultName(),
                    dialog.getResultDescription());

            /*
             * Recalcular las identidades
             * y sus ocurrencias.
             */
            refreshAnalysis();

            rebuildProject(project);

        } catch (CoreException exception) {

            showOperationError(
                    "No fue posible editar '"
                    + element.name()
                    + "'.",
                    exception);
        }
    }

    // =========================================================
    // REMOVE
    // =========================================================

    /**
     * Elimina un registro específico del proyecto.
     *
     * OE3:
     * Si el elemento continúa presente en el código
     * y no pertenece a la configuración base,
     * debe reaparecer entre los no reconocidos.
     */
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

        /*
         * Mantener la confirmación original.
         */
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

            /*
             * Eliminar exclusivamente
             * el registro del proyecto.
             */
            SiwaCompatibilityStore.remove(
                    project,
                    element);

            /*
             * Volver a analizar los archivos.
             *
             * No se elimina la referencia
             * que todavía existe en el código.
             */
            refreshAnalysis();

            /*
             * Actualizar los marcadores SIWA.
             */
            rebuildProject(project);

        } catch (CoreException exception) {

            showOperationError(
                    "No fue posible eliminar '"
                    + element.name()
                    + "'.",
                    exception);
        }
    }

    // =========================================================
    // UTILIDADES DEL PROYECTO
    // =========================================================

    /**
     * Recupera el proyecto del editor asociado.
     *
     * @return proyecto actual o null
     */
    private IProject getCurrentProject() {

        if (trackedEditor == null) {

            return null;
        }

        IFile file =
                resolveFile(trackedEditor);

        return file == null
                ? null
                : file.getProject();
    }

    /**
     * Solicita la reconstrucción de validaciones.
     *
     * Se conserva la operación original.
     *
     * No debe confundirse con ejecutar GCC
     * ni con construir directamente el ELF.
     *
     * @param project proyecto Eclipse
     * @throws CoreException si falla el builder
     */
    private static void rebuildProject(
            IProject project)
            throws CoreException {

        project.build(
                IncrementalProjectBuilder.FULL_BUILD,
                new NullProgressMonitor());
    }

    /**
     * Muestra errores reales de las operaciones
     * de compatibilidad.
     *
     * No silencia fallos de lectura o persistencia.
     */
    private void showOperationError(
            String message,
            Exception exception) {

        MessageDialog.openError(
                getSite().getShell(),
                "SIWA Compatibility",
                message
                + "\n\n"
                + (exception.getMessage() == null
                        ? "Error desconocido."
                        : exception.getMessage()));
    }

    // =========================================================
    // ESTADO SIN ARCHIVO
    // =========================================================

    /**
     * Restablece visualmente la vista cuando
     * no existe un editor C asociado.
     */
    private void showNoFile() {

        if (fileLabel == null
                || fileLabel.isDisposed()) {

            return;
        }

        fileLabel.setText(
                "Proyecto: -");

        summaryLabel.setText(
                "Abre un archivo C para administrar compatibilidad.");

        unrecognizedElements =
                new ArrayList<>();

        registeredElements =
                new ArrayList<>();

        /*
         * Limpiar árbol de elementos no registrados.
         */
        if (unrecognizedViewer != null
                && !unrecognizedViewer
                        .getControl()
                        .isDisposed()) {

            unrecognizedViewer.setInput(
                    unrecognizedElements);

            unrecognizedViewer.refresh();
        }

        /*
         * Limpiar árbol de registros.
         */
        if (registeredViewer != null
                && !registeredViewer
                        .getControl()
                        .isDisposed()) {

            registeredViewer.setInput(
                    registeredElements);

            registeredViewer.refresh();
        }

        /*
         * Desactivar acciones.
         */
        if (registerButton != null
                && !registerButton.isDisposed()) {

            registerButton.setEnabled(false);
        }

        if (editButton != null
                && !editButton.isDisposed()) {

            editButton.setEnabled(false);
        }

        if (removeButton != null
                && !removeButton.isDisposed()) {

            removeButton.setEnabled(false);
        }
    }

    /**
     * Solicita recalcular la distribución SWT
     * después de actualizar las etiquetas.
     */
    private void parentLayout() {

        if (fileLabel != null
                && !fileLabel.isDisposed()) {

            fileLabel.getParent().layout(
                    true,
                    true);
        }
    }

    // =========================================================
    // UTILIDADES DE ARCHIVO
    // =========================================================

    /**
     * Recupera el recurso IFile de un editor.
     *
     * @param editor editor Eclipse
     * @return IFile o null
     */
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

    /**
     * Identifica archivos C/H.
     *
     * @param file archivo Eclipse
     * @return true cuando se trata de C o H
     */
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
    // ÁRBOL DE ELEMENTOS NO REGISTRADOS
    // =========================================================

    /**
     * Organiza las identidades y sus ocurrencias.
     *
     * Jerarquía:
     *
     * Libraries / Functions
     *     Elemento único
     *         Archivo y línea
     */
    private final class UnsupportedContentProvider
            implements ITreeContentProvider {

        /**
         * Devuelve las categorías raíz.
         */
        @Override
        public Object[] getElements(
                Object inputElement) {

            return new Object[] {
                    LIBRARIES,
                    FUNCTIONS
            };
        }

        /**
         * Devuelve las identidades de una categoría
         * o las ocurrencias de una identidad.
         */
        @Override
        public Object[] getChildren(
                Object parentElement) {

            if (LIBRARIES.equals(parentElement)) {

                return unrecognizedElements.stream()
                        .filter(element ->
                                element.type
                                        == SiwaUnsupportedElementType.LIBRARY)
                        .toArray();
            }

            if (FUNCTIONS.equals(parentElement)) {

                return unrecognizedElements.stream()
                        .filter(element ->
                                element.type
                                        == SiwaUnsupportedElementType.FUNCTION)
                        .toArray();
            }

            if (parentElement instanceof UnsupportedGroup group) {

                return group.occurrences.toArray();
            }

            return new Object[0];
        }

        /**
         * Recupera el padre de un nodo.
         */
        @Override
        public Object getParent(
                Object element) {

            if (element instanceof SourceOccurrence occurrence) {

                return occurrence.parent();
            }

            if (element instanceof UnsupportedGroup group) {

                return group.type
                        == SiwaUnsupportedElementType.LIBRARY
                                ? LIBRARIES
                                : FUNCTIONS;
            }

            return null;
        }

        /**
         * Determina si un nodo tiene hijos.
         */
        @Override
        public boolean hasChildren(
                Object element) {

            if (element instanceof UnsupportedGroup group) {

                return !group.occurrences.isEmpty();
            }

            if (LIBRARIES.equals(element)) {

                return unrecognizedElements.stream()
                        .anyMatch(item ->
                                item.type
                                        == SiwaUnsupportedElementType.LIBRARY);
            }

            if (FUNCTIONS.equals(element)) {

                return unrecognizedElements.stream()
                        .anyMatch(item ->
                                item.type
                                        == SiwaUnsupportedElementType.FUNCTION);
            }

            return false;
        }
    }

    /**
     * Presenta el texto de identidades
     * y ocurrencias en el árbol.
     */
    private static final class UnsupportedLabelProvider
            extends LabelProvider {

        @Override
        public String getText(
                Object element) {

            /*
             * Identidad única y cantidad de ocurrencias.
             */
            if (element instanceof UnsupportedGroup group) {

                return group.name
                        + "  ("
                        + group.occurrences.size()
                        + " ocurrencia(s))";
            }

            /*
             * Ubicación específica del elemento.
             */
            if (element instanceof SourceOccurrence occurrence) {

                return occurrence.source()
                        + "  [línea "
                        + occurrence.line()
                        + "]";
            }

            return String.valueOf(element);
        }
    }

    // =========================================================
    // ÁRBOL DE REGISTROS EXISTENTES
    // =========================================================

    /**
     * Conserva el árbol de compatibilidad registrada.
     *
     * No se modifica el modelo de persistencia.
     */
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

            if (LIBRARIES.equals(parentElement)) {

                return registeredElements.stream()
                        .filter(element ->
                                element.type()
                                        == SiwaUnsupportedElementType.LIBRARY)
                        .toArray();
            }

            if (FUNCTIONS.equals(parentElement)) {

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

            if (element instanceof SiwaRegisteredElement registered) {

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

            if (LIBRARIES.equals(element)) {

                return registeredElements.stream()
                        .anyMatch(item ->
                                item.type()
                                        == SiwaUnsupportedElementType.LIBRARY);
            }

            if (FUNCTIONS.equals(element)) {

                return registeredElements.stream()
                        .anyMatch(item ->
                                item.type()
                                        == SiwaUnsupportedElementType.FUNCTION);
            }

            return false;
        }
    }

    /**
     * Mantiene la presentación de nombres
     * y descripciones de los registros existentes.
     */
    private static final class RegisteredLabelProvider
            extends LabelProvider {

        @Override
        public String getText(
                Object element) {

            if (element instanceof SiwaRegisteredElement registered) {

                if (registered.type()
                        == SiwaUnsupportedElementType.FUNCTION
                        && registered.description() != null
                        && !registered.description().isBlank()) {

                    return registered.name()
                            + "  -  "
                            + registered.description();
                }

                return registered.name();
            }

            return String.valueOf(element);
        }
    }

    // =========================================================
    // CICLO DE VIDA DE LA VISTA
    // =========================================================

    /**
     * Establece el foco en el árbol principal.
     */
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

    /**
     * Libera los listeners registrados.
     *
     * Evita mantener referencias a editores
     * y componentes que ya no existen.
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