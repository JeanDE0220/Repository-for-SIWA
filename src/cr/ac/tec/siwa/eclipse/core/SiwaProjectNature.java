/* Creado por: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.eclipse.core.resources.ICommand;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.IProjectNature;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;

import cr.ac.tec.siwa.eclipse.build.SiwaBuilder;

/**
 * Naturaleza de proyecto Eclipse utilizada para habilitar el
 * comportamiento específico de SIWA.
 *
 * <p>La naturaleza administra la presencia del constructor
 * {@link SiwaBuilder} dentro de la especificación de construcción
 * del proyecto. Eclipse invoca {@link #configure()} al habilitar la
 * naturaleza y {@link #deconfigure()} al retirarla.
 */
public final class SiwaProjectNature implements IProjectNature {

    /**
     * Identificador de la naturaleza SIWA registrado en Eclipse.
     */
    public static final String NATURE_ID =
            "cr.ac.tec.siwa.eclipse.siwaNature";

    /**
     * Proyecto Eclipse asociado con esta instancia de la naturaleza.
     */
    private IProject project;

    /**
     * Configura la naturaleza SIWA agregando el constructor
     * {@link SiwaBuilder} a la especificación de construcción del proyecto.
     *
     * <p>Si el constructor ya se encuentra registrado, el método finaliza
     * sin crear una entrada duplicada.
     *
     * @throws CoreException si Eclipse no puede leer o actualizar
     *         la descripción del proyecto
     */
    @Override
    public void configure() throws CoreException {

        IProjectDescription description =
                project.getDescription();

        ICommand[] commands =
                description.getBuildSpec();

        for (ICommand command : commands) {

            if (SiwaBuilder.BUILDER_ID.equals(
                    command.getBuilderName())) {

                return;
            }
        }

        ICommand command =
                description.newCommand();

        command.setBuilderName(
                SiwaBuilder.BUILDER_ID);

        ICommand[] newCommands =
                Arrays.copyOf(
                        commands,
                        commands.length + 1);

        newCommands[commands.length] =
                command;

        description.setBuildSpec(
                newCommands);

        project.setDescription(
                description,
                IResource.KEEP_HISTORY,
                null);
    }

    /**
     * Elimina el constructor SIWA de la especificación de construcción
     * cuando la naturaleza SIWA se retira del proyecto.
     *
     * <p>Si el constructor no está presente, no se realizan cambios.
     *
     * @throws CoreException si Eclipse no puede leer o actualizar
     *         la descripción del proyecto
     */
    @Override
    public void deconfigure() throws CoreException {

        IProjectDescription description =
                project.getDescription();

        ICommand[] commands =
                description.getBuildSpec();

        List<ICommand> remainingCommands =
                new ArrayList<>();

        boolean builderFound = false;

        for (ICommand command : commands) {

            if (SiwaBuilder.BUILDER_ID.equals(
                    command.getBuilderName())) {

                builderFound = true;

            } else {

                remainingCommands.add(command);
            }
        }

        if (!builderFound) {
            return;
        }

        description.setBuildSpec(
                remainingCommands.toArray(
                        new ICommand[0]));

        project.setDescription(
                description,
                IResource.KEEP_HISTORY,
                null);
    }

    /**
     * Obtiene el proyecto asociado con la naturaleza.
     *
     * @return proyecto Eclipse actual
     */
    @Override
    public IProject getProject() {
        return project;
    }

    /**
     * Asocia un proyecto Eclipse con esta naturaleza.
     *
     * @param project proyecto que Eclipse asigna a la naturaleza
     */
    @Override
    public void setProject(IProject project) {
        this.project = project;
    }
}