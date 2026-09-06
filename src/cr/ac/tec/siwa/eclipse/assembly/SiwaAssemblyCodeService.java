/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.assembly;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;

/**
 * Provides services for generating SIWA assembly code.
 *
 * This class is used by the graphical interface so
 * users do not need to manually create the complete
 * assembly structure.
 */
public final class SiwaAssemblyCodeService {

    private SiwaAssemblyCodeService() {
        // Utility class.
    }

    /**
     * Creates a new SIWA assembly file inside
     * the specified Eclipse project.
     *
     * @param project target Eclipse project
     * @param fileName requested file name
     * @param assemblyCode assembly instructions
     * @return created assembly file
     * @throws CoreException if the file cannot be created
     */
    public static IFile createAssemblyFile(
            IProject project,
            String fileName,
            String assemblyCode)
            throws CoreException {

        if (project == null
                || !project.isAccessible()) {

            throw new CoreException(
                    Status.error(
                            "The selected project is not accessible."));
        }

        String normalizedFileName =
                normalizeAssemblyFileName(fileName);

        IFile file =
                project.getFile(
                        normalizedFileName);

        /*
         * Do not silently overwrite an existing
         * source file.
         */
        if (file.exists()) {

            throw new CoreException(
                    Status.error(
                            "The file '"
                                    + normalizedFileName
                                    + "' already exists."));
        }

        String content =
                buildAssemblyFileContent(
                        assemblyCode);

        ByteArrayInputStream input =
                new ByteArrayInputStream(
                        content.getBytes(
                                StandardCharsets.UTF_8));

        file.create(
                input,
                true,
                null);

        return file;
    }

    /**
     * Generates the basic structure of a SIWA
     * standalone assembly file.
     *
     * @param assemblyCode instructions to insert
     * @return complete assembly file contents
     */
    public static String buildAssemblyFileContent(
            String assemblyCode) {

        StringBuilder builder =
                new StringBuilder();

        builder.append(".text\n");
        builder.append(".globl _start\n");
        builder.append("\n");
        builder.append("_start:\n");

        appendIndentedAssembly(
                builder,
                assemblyCode);

        return builder.toString();
    }

    /**
     * Generates an inline C assembly block.
     *
     * Example:
     *
     * __asm__ volatile(
     *     "addi x5, x0, 10"
     * );
     *
     * @param assemblyCode assembly instructions
     * @return C inline assembly block
     */
    public static String buildInlineAssemblyBlock(
            String assemblyCode) {

        String[] lines =
                normalizeAssemblyCode(
                        assemblyCode)
                        .split("\\R");

        StringBuilder builder =
                new StringBuilder();

        builder.append("__asm__ volatile(\n");

        for (int index = 0;
                index < lines.length;
                index++) {

            String escapedLine =
                    escapeCString(
                            lines[index].trim());

            builder.append("    \"");
            builder.append(escapedLine);

            /*
             * More assembly instructions follow.
             */
            if (index < lines.length - 1) {
                builder.append("\\n\\t");
            }

            builder.append("\"");
            builder.append("\n");
        }

        builder.append(");");

        return builder.toString();
    }

    /**
     * Ensures that an assembly file uses the
     * .S extension.
     */
    private static String normalizeAssemblyFileName(
            String fileName) {

        if (fileName == null
                || fileName.isBlank()) {

            return "siwa_assembly.S";
        }

        String trimmed =
                fileName.trim();

        if (trimmed.toLowerCase()
                .endsWith(".s")) {

            /*
             * Force the conventional uppercase .S used
             * for preprocessed assembly source files.
             */
            return trimmed.substring(
                    0,
                    trimmed.length() - 2)
                    + ".S";
        }

        return trimmed + ".S";
    }

    /**
     * Adds indentation to the instructions written
     * inside a generated .S file.
     */
    private static void appendIndentedAssembly(
            StringBuilder builder,
            String assemblyCode) {

        String[] lines =
                normalizeAssemblyCode(
                        assemblyCode)
                        .split("\\R");

        for (String line : lines) {

            if (line.isBlank()) {
                continue;
            }

            builder.append("    ");
            builder.append(line.trim());
            builder.append("\n");
        }
    }

    /**
     * Normalizes user-provided assembly text.
     */
    private static String normalizeAssemblyCode(
            String assemblyCode) {

        if (assemblyCode == null
                || assemblyCode.isBlank()) {

            return "nop";
        }

        return assemblyCode.trim();
    }

    /**
     * Escapes assembly text so it can be safely
     * inserted inside a C string literal.
     */
    private static String escapeCString(
            String text) {

        return text
                .replace("\\", "\\\\")
                .replace("\"", "\\\"");
    }
}