/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.ui;

import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.ModifyEvent;
import org.eclipse.swt.events.ModifyListener;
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
 * Dialog used to help the user add SIWA assembly code.
 *
 * The user can choose between:
 *
 * - Inline assembly inside a C source file.
 * - A new standalone .S assembly file.
 */
public final class AddSiwaAssemblyDialog
        extends TitleAreaDialog {

    private Button inlineButton;
    private Button assemblyFileButton;

    private Text fileNameText;
    private Text assemblyCodeText;
    private Text previewText;

    private boolean inlineMode = true;

    private String fileName;
    private String assemblyCode;

    /**
     * Creates the SIWA assembly dialog.
     *
     * @param parentShell parent Eclipse shell
     */
    public AddSiwaAssemblyDialog(
            Shell parentShell) {

        super(parentShell);
    }

    /**
     * Configures the dialog window.
     */
    @Override
    protected void configureShell(
            Shell newShell) {

        super.configureShell(newShell);

        newShell.setText(
                "Add SIWA Assembly Code");
    }

    /**
     * Creates the graphical contents of the dialog.
     */
    @Override
    protected Control createDialogArea(
            Composite parent) {

        Composite area =
                (Composite) super.createDialogArea(
                        parent);

        setTitle(
                "Add SIWA Assembly Code");

        setMessage(
                "Choose how the Assembly code should "
                        + "be added to the SIWA project.");

        Composite container =
                new Composite(
                        area,
                        SWT.NONE);

        container.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true));

        GridLayout layout =
                new GridLayout(1, false);

        layout.marginWidth = 12;
        layout.marginHeight = 12;
        layout.verticalSpacing = 10;

        container.setLayout(layout);

        createModeSection(container);
        createFileNameSection(container);
        createAssemblySection(container);
        createPreviewSection(container);

        updateInterface();
        updatePreview();

        return area;
    }

    /**
     * Creates the section used to select how
     * Assembly code will be added.
     */
    private void createModeSection(
            Composite parent) {

        Group modeGroup =
                new Group(
                        parent,
                        SWT.NONE);

        modeGroup.setText(
                "Assembly mode");

        modeGroup.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        modeGroup.setLayout(
                new GridLayout(
                        1,
                        false));

        inlineButton =
                new Button(
                        modeGroup,
                        SWT.RADIO);

        inlineButton.setText(
                "Inline Assembly in selected C file");

        inlineButton.setSelection(true);

        assemblyFileButton =
                new Button(
                        modeGroup,
                        SWT.RADIO);

        assemblyFileButton.setText(
                "Create new Assembly (.S) file");

        SelectionAdapter modeListener =
                new SelectionAdapter() {

                    @Override
                    public void widgetSelected(
                            SelectionEvent event) {

                        inlineMode =
                                inlineButton
                                        .getSelection();

                        updateInterface();
                        updatePreview();
                    }
                };

        inlineButton.addSelectionListener(
                modeListener);

        assemblyFileButton.addSelectionListener(
                modeListener);
    }

    /**
     * Creates the assembly file name input.
     */
    private void createFileNameSection(
            Composite parent) {

        Composite fileContainer =
                new Composite(
                        parent,
                        SWT.NONE);

        fileContainer.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        fileContainer.setLayout(
                new GridLayout(
                        2,
                        false));

        Label fileLabel =
                new Label(
                        fileContainer,
                        SWT.NONE);

        fileLabel.setText(
                "Assembly file name:");

        fileNameText =
                new Text(
                        fileContainer,
                        SWT.BORDER);

        fileNameText.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        fileNameText.setText(
                "siwa_assembly.S");

        fileNameText.addModifyListener(
                event -> updatePreview());
    }

    /**
     * Creates the Assembly code editor.
     */
    private void createAssemblySection(
            Composite parent) {

        Label assemblyLabel =
                new Label(
                        parent,
                        SWT.NONE);

        assemblyLabel.setText(
                "SIWA Assembly code:");

        assemblyCodeText =
                new Text(
                        parent,
                        SWT.BORDER
                                | SWT.MULTI
                                | SWT.V_SCROLL
                                | SWT.H_SCROLL);

        GridData assemblyData =
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true);

        assemblyData.heightHint = 130;

        assemblyCodeText.setLayoutData(
                assemblyData);

        /*
         * Initial example shown to the user.
         */
        assemblyCodeText.setText(
                "addi x5, x0, 10");

        assemblyCodeText.addModifyListener(
                new ModifyListener() {

                    @Override
                    public void modifyText(
                            ModifyEvent event) {

                        updatePreview();
                    }
                });
    }

    /**
     * Creates a read-only preview showing what
     * the plugin will generate.
     */
    private void createPreviewSection(
            Composite parent) {

        Label previewLabel =
                new Label(
                        parent,
                        SWT.NONE);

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

        GridData previewData =
                new GridData(
                        SWT.FILL,
                        SWT.FILL,
                        true,
                        true);

        previewData.heightHint = 130;

        previewText.setLayoutData(
                previewData);
    }

    /**
     * Enables or disables controls according
     * to the selected Assembly mode.
     */
    private void updateInterface() {

        if (fileNameText == null
                || fileNameText.isDisposed()) {

            return;
        }

        /*
         * File name is only needed when creating
         * a standalone Assembly file.
         */
        fileNameText.setEnabled(
                !inlineMode);
    }

    /**
     * Updates the generated code preview.
     */
    private void updatePreview() {

        if (previewText == null
                || previewText.isDisposed()
                || assemblyCodeText == null
                || assemblyCodeText.isDisposed()) {

            return;
        }

        String code =
                assemblyCodeText.getText();

        String preview;

        if (inlineMode) {

            preview =
                    SiwaAssemblyCodeService
                            .buildInlineAssemblyBlock(
                                    code);

        } else {

            preview =
                    SiwaAssemblyCodeService
                            .buildAssemblyFileContent(
                                    code);
        }

        previewText.setText(
                preview);
    }

    /**
     * Creates the buttons displayed at the bottom
     * of the dialog.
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
     * Stores the values entered by the user
     * before the dialog closes.
     */
    @Override
    protected void okPressed() {

        assemblyCode =
                assemblyCodeText
                        .getText()
                        .trim();

        fileName =
                fileNameText
                        .getText()
                        .trim();

        /*
         * Do not allow completely empty
         * Assembly code.
         */
        if (assemblyCode.isBlank()) {

            setErrorMessage(
                    "Enter at least one Assembly instruction.");

            return;
        }

        /*
         * File name is mandatory when the user
         * wants to create a .S file.
         */
        if (!inlineMode
                && fileName.isBlank()) {

            setErrorMessage(
                    "Enter a name for the Assembly file.");

            return;
        }

        super.okPressed();
    }

    /**
     * Returns true when the user selected
     * inline Assembly mode.
     *
     * @return true for inline Assembly
     */
    public boolean isInlineMode() {
        return inlineMode;
    }

    /**
     * Returns the requested Assembly file name.
     *
     * @return Assembly file name
     */
    public String getFileName() {
        return fileName;
    }

    /**
     * Returns the Assembly instructions entered
     * by the user.
     *
     * @return Assembly source code
     */
    public String getAssemblyCode() {
        return assemblyCode;
    }
}