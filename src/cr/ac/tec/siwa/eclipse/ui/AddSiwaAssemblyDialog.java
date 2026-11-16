/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import cr.ac.tec.siwa.eclipse.assembly.SiwaAssemblyCodeService;

/**
 * Ventana del asistente para agregar código Assembly a un proyecto SIWA.
 *
 * <p>Permite trabajar en dos modalidades:
 * <ul>
 *   <li>Assembly inline dentro de un archivo C.</li>
 *   <li>Creación de una función Assembly externa en un archivo .S.</li>
 * </ul>
 *
 * <p>En el modo externo, el usuario define el nombre del símbolo exportado
 * sin alterar el punto de entrada administrado por el runtime SIWA.
 */
public final class AddSiwaAssemblyDialog
        extends TitleAreaDialog {

    /** Botón para seleccionar Assembly inline. */
    private Button inlineButton;

    /** Botón para crear un archivo Assembly externo. */
    private Button assemblyFileButton;

    /** Campo para introducir el nombre del archivo .S. */
    private Text fileNameText;

    /** Campo para introducir el nombre de la función. */
    private Text functionNameText;

    /** Editor del cuerpo Assembly. */
    private Text assemblyCodeText;

    /** Vista previa del código que se generará. */
    private Text previewText;

    /** Indica si se seleccionó el modo Assembly inline. */
    private boolean inlineMode = true;

    /** Nombre del archivo solicitado por el usuario. */
    private String fileName;

    /** Nombre del símbolo Assembly exportado. */
    private String functionName;

    /** Instrucciones introducidas por el usuario. */
    private String assemblyCode;

    /**
     * Construye la ventana del asistente Assembly.
     *
     * @param parentShell ventana principal de Eclipse
     */
    public AddSiwaAssemblyDialog(Shell parentShell) {
        super(parentShell);
    }

    /**
     * Configura el título de la ventana.
     *
     * @param newShell ventana que se configurará
     */
    @Override
    protected void configureShell(Shell newShell) {

        super.configureShell(newShell);

        newShell.setText("Add SIWA Assembly Code");
    }

    /**
     * Construye los controles gráficos del asistente.
     *
     * @param parent contenedor principal
     * @return área gráfica creada
     */
    @Override
    protected Control createDialogArea(
            Composite parent) {

        Composite area =
                (Composite) super.createDialogArea(parent);

        setTitle("Add SIWA Assembly Code");

        setMessage(
                "Choose how the Assembly code should "
                        + "be added to the SIWA project.");

        /*
         * Contenedor principal de las secciones.
         */
        Composite container =
                new Composite(area, SWT.NONE);

        container.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true));

        /*
         * Distribución vertical de los controles.
         */
        GridLayout layout =
                new GridLayout(1, false);

        layout.marginWidth = 12;
        layout.marginHeight = 12;
        layout.verticalSpacing = 10;

        container.setLayout(layout);

        createModeSection(container);
        createFileNameSection(container);
        createFunctionNameSection(container);
        createAssemblySection(container);
        createPreviewSection(container);

        updateInterface();
        updatePreview();

        return area;
    }

    /**
     * Crea los controles para seleccionar el modo
     * de inserción Assembly.
     *
     * @param parent contenedor de los controles
     */
    private void createModeSection(Composite parent) {

        /*
         * Grupo de selección del modo Assembly.
         */
        Group modeGroup =
                new Group(parent, SWT.NONE);

        modeGroup.setText("Assembly mode");

        modeGroup.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        modeGroup.setLayout(
                new GridLayout(1, false));

        inlineButton =
                new Button(modeGroup, SWT.RADIO);

        inlineButton.setText(
                "Inline Assembly in selected C file");

        inlineButton.setSelection(true);

        assemblyFileButton =
                new Button(modeGroup, SWT.RADIO);

        assemblyFileButton.setText(
                "Create new Assembly (.S) file");

        /*
         * Escucha los cambios entre ambos modos.
         */
        SelectionAdapter modeListener =
                new SelectionAdapter() {

                    @Override
                    public void widgetSelected(
                            SelectionEvent event) {

                        inlineMode =
                                inlineButton.getSelection();

                        updateInterface();

                        /*
                         * Sustituye únicamente el ejemplo
                         * inicial de Assembly inline.
                         *
                         * No modifica código personalizado.
                         */
                        if (!inlineMode
                                && "addi x5, x0, 10".equals(
                                        assemblyCodeText.getText())) {

                            assemblyCodeText.setText(
                                    "addi a0, a0, 7\nret");
                        }

                        updatePreview();
                    }
                };

        inlineButton.addSelectionListener(modeListener);
        assemblyFileButton.addSelectionListener(modeListener);
    }

    /**
     * Crea el campo para indicar el nombre del archivo.
     *
     * @param parent contenedor de los controles
     */
    private void createFileNameSection(
            Composite parent) {

        Composite fileContainer =
                new Composite(parent, SWT.NONE);

        fileContainer.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        fileContainer.setLayout(
                new GridLayout(2, false));

        Label fileLabel =
                new Label(fileContainer, SWT.NONE);

        fileLabel.setText("Assembly file name:");

        fileNameText =
                new Text(fileContainer, SWT.BORDER);

        fileNameText.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        fileNameText.setText("siwa_assembly.S");

        fileNameText.addModifyListener(
                event -> updatePreview());
    }

    /**
     * Crea el campo que define el símbolo Assembly
     * que será invocado desde código C.
     *
     * <p>El nombre del símbolo no depende del nombre
     * del archivo.
     *
     * @param parent contenedor de los controles
     */
    private void createFunctionNameSection(
            Composite parent) {

        /*
         * Contenedor del nombre de la función.
         */
        Composite symbolContainer =
                new Composite(parent, SWT.NONE);

        symbolContainer.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        symbolContainer.setLayout(
                new GridLayout(2, false));

        Label symbolLabel =
                new Label(symbolContainer, SWT.NONE);

        symbolLabel.setText(
                "C-callable function name:");

        functionNameText =
                new Text(symbolContainer, SWT.BORDER);

        functionNameText.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        functionNameText.setText("siwa_function");

        functionNameText.addModifyListener(
                event -> updatePreview());
    }

    /**
     * Crea el editor donde se introducen
     * las instrucciones Assembly.
     *
     * @param parent contenedor de los controles
     */
    private void createAssemblySection(
            Composite parent) {

        Label assemblyLabel =
                new Label(parent, SWT.NONE);

        assemblyLabel.setText("SIWA Assembly code:");

        assemblyCodeText =
                new Text(
                        parent,
                        SWT.BORDER
                                | SWT.MULTI
                                | SWT.V_SCROLL
                                | SWT.H_SCROLL);

        /*
         * Dimensiones del editor Assembly.
         */
        GridData assemblyData =
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true);

        assemblyData.heightHint = 130;

        assemblyCodeText.setLayoutData(assemblyData);

        /*
         * Ejemplo inicial conservado del asistente.
         */
        assemblyCodeText.setText(
                "addi x5, x0, 10");

        assemblyCodeText.addModifyListener(
                event -> updatePreview());
    }

    /**
     * Crea la vista previa de solo lectura.
     *
     * @param parent contenedor de los controles
     */
    private void createPreviewSection(
            Composite parent) {

        Label previewLabel =
                new Label(parent, SWT.NONE);

        previewLabel.setText(
                "Generated code preview:");

        previewText =
                new Text(
                        parent,
                        SWT.BORDER
                                | SWT.MULTI
                                | SWT.V_SCROLL
                                | SWT.H_SCROLL
                                | SWT.READ_ONLY);

        /*
         * Dimensiones del panel de vista previa.
         */
        GridData previewData =
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true);

        previewData.heightHint = 130;

        previewText.setLayoutData(previewData);
    }

    /**
     * Habilita los campos correspondientes al modo
     * seleccionado por el usuario.
     */
    private void updateInterface() {

        if (fileNameText == null
                || fileNameText.isDisposed()) {
            return;
        }

        /*
         * Los nombres solo son necesarios cuando
         * se crea una función externa.
         */
        fileNameText.setEnabled(!inlineMode);

        if (functionNameText != null
                && !functionNameText.isDisposed()) {

            functionNameText.setEnabled(!inlineMode);
        }
    }

    /**
     * Actualiza la vista previa del código generado.
     *
     * <p>En modo externo utiliza el nombre de función
     * introducido por el usuario.
     */
    private void updatePreview() {

        if (previewText == null
                || previewText.isDisposed()
                || assemblyCodeText == null
                || assemblyCodeText.isDisposed()) {
            return;
        }

        /*
         * Instrucciones actuales del editor.
         */
        String code = assemblyCodeText.getText();

        /*
         * Resultado que se mostrará en la vista previa.
         */
        String preview;

        if (inlineMode) {

            preview =
                    SiwaAssemblyCodeService
                            .buildInlineAssemblyBlock(code);

        } else {

            try {

                preview =
                        SiwaAssemblyCodeService
                                .buildExternalFunctionContent(
                                        functionNameText.getText(),
                                        code);

            } catch (IllegalArgumentException exception) {

                preview =
                        "Preview unavailable: "
                                + exception.getMessage();
            }
        }

        previewText.setText(preview);
    }

    /**
     * Crea los botones de aceptación y cancelación.
     *
     * @param parent contenedor de los botones
     */
    @Override
    protected void createButtonsForButtonBar(
            Composite parent) {

        createButton(
                parent,
                IDialogConstants.OK_ID,
                "Add Assembly",
                true);

        createButton(
                parent,
                IDialogConstants.CANCEL_ID,
                IDialogConstants.CANCEL_LABEL,
                false);
    }

    /**
     * Valida los datos y almacena las opciones
     * seleccionadas antes de cerrar la ventana.
     */
    @Override
    protected void okPressed() {

        /*
         * Instrucciones que se entregarán al controlador.
         */
        assemblyCode =
                assemblyCodeText.getText().trim();

        /*
         * Nombre del archivo solicitado.
         */
        fileName =
                fileNameText.getText().trim();

        /*
         * Nombre del símbolo Assembly externo.
         */
        functionName =
                functionNameText.getText().trim();

        if (assemblyCode.isBlank()) {

            setErrorMessage(
                    "Enter at least one Assembly instruction.");

            return;
        }

        if (!inlineMode && fileName.isBlank()) {

            setErrorMessage(
                    "Enter a name for the Assembly file.");

            return;
        }

        /*
         * Validar la función externa antes de crear
         * cualquier archivo en el proyecto.
         */
        if (!inlineMode) {

            try {

                SiwaAssemblyCodeService
                        .buildExternalFunctionContent(
                                functionName,
                                assemblyCode);

            } catch (IllegalArgumentException exception) {

                setErrorMessage(exception.getMessage());

                return;
            }
        }

        super.okPressed();
    }

    /**
     * Indica si se seleccionó Assembly inline.
     *
     * @return true para Assembly inline
     */
    public boolean isInlineMode() {
        return inlineMode;
    }

    /**
     * Obtiene el nombre del archivo Assembly.
     *
     * @return nombre solicitado
     */
    public String getFileName() {
        return fileName;
    }

    /**
     * Obtiene el nombre de la función externa.
     *
     * @return símbolo exportado
     */
    public String getFunctionName() {
        return functionName;
    }

    /**
     * Obtiene las instrucciones Assembly.
     *
     * @return cuerpo de código introducido
     */
    public String getAssemblyCode() {
        return assemblyCode;
    }
}