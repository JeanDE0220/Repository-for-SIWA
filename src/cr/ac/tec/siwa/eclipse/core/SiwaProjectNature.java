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
 * Project nature used to enable SIWA-specific behavior
 * in an Eclipse project.
 */
public final class SiwaProjectNature implements IProjectNature {

    public static final String NATURE_ID =
            "cr.ac.tec.siwa.eclipse.siwaNature";

    private IProject project;

    /**
     * Configures the SIWA nature by adding the SIWA builder
     * to the project's build specification.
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
     * Removes the SIWA builder when the SIWA nature
     * is removed from the project.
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

    @Override
    public IProject getProject() {
        return project;
    }

    @Override
    public void setProject(IProject project) {
        this.project = project;
    }
}