/* Creado por: Jean Paul Dobrosky Espinoza */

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
 * Diálogo utilizado para editar un registro de compatibilidad SIWA
 * específico de un proyecto Eclipse.
 *
 * <p>Permite modificar el nombre del elemento registrado y, en el caso
 * de funciones, también su descripción. Los valores editados se exponen
 * únicamente cuando el usuario confirma la operación mediante
 * {@link #okPressed()}.
 */
public final class SiwaCompatibilityEditDialog
        extends TitleAreaDialog {

    /** Elemento de compatibilidad que se está editando. */
    private final SiwaRegisteredElement element;

    /** Campo de texto utilizado para editar el nombre registrado. */
    private Text nameText;

    /** Campo opcional utilizado para editar la descripción de una función. */
    private Text descriptionText;

    /** Nombre resultante después de confirmar el diálogo. */
    private String resultName;

    /** Descripción resultante después de confirmar el diálogo. */
    private String resultDescription;

    /**
     * Crea el diálogo para editar un elemento registrado.
     *
     * @param parentShell ventana padre de Eclipse
     * @param element elemento de compatibilidad que se desea editar
     */
    public SiwaCompatibilityEditDialog(
            Shell parentShell,
            SiwaRegisteredElement element) {

        super(parentShell);

        this.element =
                element;
    }

    /**
     * Configura el título de la ventana del diálogo.
     *
     * @param newShell shell creado por Eclipse
     */
    @Override
    protected void configureShell(
            Shell newShell) {

        super.configureShell(
                newShell);

        newShell.setText(
                "Edit SIWA Compatibility");
    }

    /**
     * Construye los controles utilizados para editar el registro.
     *
     * <p>Las bibliotecas permiten modificar únicamente el nombre.
     * Las funciones permiten modificar además su descripción.
     *
     * @param parent contenedor proporcionado por Eclipse
     * @return área principal del diálogo
     */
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
         * Nombre del elemento registrado.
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
         * La descripción forma parte únicamente
         * del modelo de funciones.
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

    /**
     * Valida y almacena los valores introducidos antes de cerrar
     * el diálogo con resultado satisfactorio.
     */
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

    /**
     * Obtiene el nombre confirmado por el usuario.
     *
     * @return nombre resultante
     */
    public String getResultName() {

        return resultName;
    }

    /**
     * Obtiene la descripción confirmada por el usuario.
     *
     * @return descripción resultante
     */
    public String getResultDescription() {

        return resultDescription;
    }

    /**
     * Define el tamaño inicial del diálogo según el tipo de elemento.
     *
     * @return dimensiones iniciales de la ventana
     */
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