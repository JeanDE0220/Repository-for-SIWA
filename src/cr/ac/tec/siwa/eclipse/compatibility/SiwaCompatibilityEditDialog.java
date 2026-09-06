/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.compatibility;

import org.eclipse.jface.dialogs.TitleAreaDialog;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import cr.ac.tec.siwa.eclipse.validation.SiwaUnsupportedElementType;

/**
 * Dialog used to edit a project-specific
 * SIWA compatibility registration.
 */
public final class SiwaCompatibilityEditDialog
        extends TitleAreaDialog {

    private final SiwaRegisteredElement element;

    private Text nameText;
    private Text descriptionText;

    private String resultName;
    private String resultDescription;

    public SiwaCompatibilityEditDialog(
            Shell parentShell,
            SiwaRegisteredElement element) {

        super(parentShell);

        this.element =
                element;
    }

    @Override
    protected void configureShell(
            Shell newShell) {

        super.configureShell(
                newShell);

        newShell.setText(
                "Edit SIWA Compatibility");
    }

    @Override
    protected Control createDialogArea(
            Composite parent) {

        Composite area =
                (Composite) super.createDialogArea(
                        parent);

        setTitle(
                element.type()
                        == SiwaUnsupportedElementType.FUNCTION
                                ? "Edit SIWA Function"
                                : "Edit SIWA Library");

        setMessage(
                "Modify this project-specific "
                        + "SIWA compatibility registration.");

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

        container.setLayout(
                new GridLayout(
                        2,
                        false));

        /*
         * Name.
         */
        Label nameLabel =
                new Label(
                        container,
                        SWT.NONE);

        nameLabel.setText(
                "Name:");

        nameText =
                new Text(
                        container,
                        SWT.BORDER);

        nameText.setLayoutData(
                new GridData(
                        SWT.FILL,
                        SWT.CENTER,
                        true,
                        false));

        nameText.setText(
                element.name());

        /*
         * Description is currently part of the
         * function model only.
         */
        if (element.type()
                == SiwaUnsupportedElementType.FUNCTION) {

            Label descriptionLabel =
                    new Label(
                            container,
                            SWT.NONE);

            descriptionLabel.setText(
                    "Description:");

            descriptionLabel.setLayoutData(
                    new GridData(
                            SWT.LEFT,
                            SWT.TOP,
                            false,
                            false));

            descriptionText =
                    new Text(
                            container,
                            SWT.BORDER
                                    | SWT.MULTI
                                    | SWT.WRAP
                                    | SWT.V_SCROLL);

            GridData descriptionData =
                    new GridData(
                            SWT.FILL,
                            SWT.FILL,
                            true,
                            true);

            descriptionData.heightHint =
                    100;

            descriptionText.setLayoutData(
                    descriptionData);

            descriptionText.setText(
                    element.description() == null
                            ? ""
                            : element.description());
        }

        return area;
    }

    @Override
    protected void okPressed() {

        String name =
                nameText
                        .getText()
                        .trim();

        if (name.isBlank()) {

            setErrorMessage(
                    "The name cannot be empty.");

            return;
        }

        resultName =
                name;

        if (descriptionText != null) {

            resultDescription =
                    descriptionText
                            .getText()
                            .trim();

        } else {

            resultDescription =
                    "";
        }

        super.okPressed();
    }

    public String getResultName() {

        return resultName;
    }

    public String getResultDescription() {

        return resultDescription;
    }

    @Override
    protected Point getInitialSize() {

        return new Point(
                520,
                element.type()
                        == SiwaUnsupportedElementType.FUNCTION
                                ? 360
                                : 260);
    }
}