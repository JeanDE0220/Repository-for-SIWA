/* Created by: Jean Paul Dobrosky Espinoza */

package cr.ac.tec.siwa.eclipse.completion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.cdt.core.model.ICProject;
import org.eclipse.cdt.core.model.ITranslationUnit;

import org.eclipse.cdt.ui.text.ICPartitions;
import org.eclipse.cdt.ui.text.contentassist.ContentAssistInvocationContext;
import org.eclipse.cdt.ui.text.contentassist.ICEditorContentAssistInvocationContext;
import org.eclipse.cdt.ui.text.contentassist.ICompletionProposalComputer;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.TextUtilities;

import org.eclipse.jface.text.contentassist.CompletionProposal;
import org.eclipse.jface.text.contentassist.ICompletionProposal;
import org.eclipse.jface.text.contentassist.IContextInformation;

import cr.ac.tec.siwa.eclipse.compatibility.SiwaCompatibilityStore;
import cr.ac.tec.siwa.eclipse.compatibility.SiwaRegisteredElement;

import cr.ac.tec.siwa.eclipse.core.SiwaArchitecture;

import cr.ac.tec.siwa.eclipse.model.SiwaCSR;
import cr.ac.tec.siwa.eclipse.model.SiwaFunction;
import cr.ac.tec.siwa.eclipse.model.SiwaInstruction;
import cr.ac.tec.siwa.eclipse.model.SiwaLibrary;

import cr.ac.tec.siwa.eclipse.validation.SiwaUnsupportedElementType;

/**
 * Provides context-aware SIWA completion proposals
 * to the Eclipse CDT editor.
 *
 * Completion depends on the current source context:
 *
 * C code:
 *     SIWA functions
 *
 * #include "...":
 *     SIWA libraries
 *
 * Inline assembly / assembly source:
 *     SIWA instructions and CSR
 */
public final class SiwaCompletionProposalComputer
        implements ICompletionProposalComputer {

    /**
     * SIWA project nature.
     */
    private static final String SIWA_NATURE_ID =
            "cr.ac.tec.siwa.eclipse.siwaNature";

    /**
     * Maximum amount of source code inspected
     * backwards when detecting inline assembly.
     */
    private static final int ASM_LOOKBACK =
            4000;

    /**
     * Detects GCC-style inline assembly blocks.
     *
     * Supported forms:
     *
     * asm (
     * asm volatile (
     * __asm (
     * __asm__ volatile (
     */
    private static final Pattern ASM_PATTERN =
            Pattern.compile(
                    "\\b(?:__asm__|__asm|asm)\\b"
                    + "\\s*"
                    + "(?:(?:volatile|__volatile__)\\s*)?"
                    + "\\(");

    private String errorMessage;

    /**
     * Types of SIWA completion contexts.
     */
    private enum SiwaCompletionContext {

        /**
         * Normal C source code.
         */
        C_CODE,

        /**
         * #include "..."
         */
        LOCAL_INCLUDE,

        /**
         * String belonging to inline assembly.
         */
        INLINE_ASSEMBLY,

        /**
         * Standalone assembly file.
         */
        ASSEMBLY_FILE,

        /**
         * No SIWA proposals should be provided.
         */
        NONE
    }

    /**
     * Public zero-argument constructor required
     * by CDT.
     */
    public SiwaCompletionProposalComputer() {
        // Required by Eclipse.
    }

    // =========================================================
    // CONTENT ASSIST SESSION
    // =========================================================

    @Override
    public void sessionStarted() {

        errorMessage = null;
    }

    // =========================================================
    // COMPLETION
    // =========================================================

    /**
     * Computes context-aware SIWA proposals.
     */
    @Override
    public List<ICompletionProposal>
            computeCompletionProposals(
                    ContentAssistInvocationContext context,
                    IProgressMonitor monitor) {

        List<ICompletionProposal> proposals =
                new ArrayList<>();

        /*
         * SIWA completion requires the CDT editor.
         */
        if (!(context
                instanceof ICEditorContentAssistInvocationContext
                        cContext)) {

            return proposals;
        }

        /*
         * Resolve current project.
         */
        IProject project =
                resolveProject(
                        cContext);

        /*
         * Do not provide SIWA proposals to
         * unrelated CDT projects.
         */
        if (!isSiwaProject(
                project)) {

            return proposals;
        }

        /*
         * Determine where Content Assist was invoked.
         */
        SiwaCompletionContext siwaContext;

        try {

            siwaContext =
                    determineContext(
                            context,
                            cContext);

        } catch (BadLocationException exception) {

            errorMessage =
                    "Unable to determine SIWA "
                    + "completion context: "
                    + exception.getMessage();

            return proposals;
        }

        /*
         * No SIWA suggestions in comments,
         * normal strings, etc.
         */
        if (siwaContext
                == SiwaCompletionContext.NONE) {

            return proposals;
        }

        String prefix;

        try {

            if (siwaContext
                    == SiwaCompletionContext.LOCAL_INCLUDE) {

                prefix =
                        computeIncludePrefix(
                                context);

            } else {

                CharSequence prefixSequence =
                        context.computeIdentifierPrefix();

                prefix =
                        prefixSequence == null
                                ? ""
                                : prefixSequence.toString();
            }

        } catch (BadLocationException exception) {

            errorMessage =
                    "Unable to determine SIWA "
                    + "completion prefix: "
                    + exception.getMessage();

            return proposals;
        }

        int invocationOffset =
                context.getInvocationOffset();

        Set<String> addedNames =
                new HashSet<>();

        SiwaArchitecture architecture =
                SiwaArchitecture.getInstance();

        /*
         * Context-specific proposals.
         */
        switch (siwaContext) {

            case C_CODE:

                addBaseFunctions(
                        architecture,
                        proposals,
                        addedNames,
                        prefix,
                        invocationOffset);

                addProjectFunctions(
                        project,
                        proposals,
                        addedNames,
                        prefix,
                        invocationOffset);

                break;

            case LOCAL_INCLUDE:

                addBaseLibraries(
                        architecture,
                        proposals,
                        addedNames,
                        prefix,
                        invocationOffset);

                addProjectLibraries(
                        project,
                        proposals,
                        addedNames,
                        prefix,
                        invocationOffset);

                break;

            case INLINE_ASSEMBLY:
            case ASSEMBLY_FILE:

                addInstructions(
                        architecture,
                        proposals,
                        addedNames,
                        prefix,
                        invocationOffset);

                addCSRs(
                        architecture,
                        proposals,
                        addedNames,
                        prefix,
                        invocationOffset);

                break;

            case NONE:
            default:

                break;
        }

        return proposals;
    }

    // =========================================================
    // CONTEXT DETECTION
    // =========================================================

    /**
     * Determines what type of SIWA element makes
     * sense at the current cursor location.
     */
    private static SiwaCompletionContext determineContext(
            ContentAssistInvocationContext context,
            ICEditorContentAssistInvocationContext cContext)
            throws BadLocationException {

        /*
         * Standalone .S / .s assembly file.
         */
        IFile file =
                resolveFile(
                        cContext);

        if (isAssemblyFile(
                file)) {

            return SiwaCompletionContext.ASSEMBLY_FILE;
        }

        IDocument document =
                context.getDocument();

        if (document == null
                || document.getLength() == 0) {

            return SiwaCompletionContext.C_CODE;
        }

        int invocationOffset =
                context.getInvocationOffset();

        /*
         * Query the character immediately before
         * the cursor.
         */
        int partitionOffset =
                Math.max(
                        0,
                        Math.min(
                                invocationOffset - 1,
                                document.getLength() - 1));

        String contentType =
                TextUtilities.getContentType(
                        document,
                        ICPartitions.C_PARTITIONING,
                        partitionOffset,
                        true);

        /*
         * Preprocessor context.
         *
         * Only local #include "..." entries
         * are handled by SIWA compatibility.
         */
        if (ICPartitions.C_PREPROCESSOR.equals(
                contentType)) {

            if (isLocalIncludeContext(
                    document,
                    invocationOffset)) {

                return SiwaCompletionContext.LOCAL_INCLUDE;
            }

            return SiwaCompletionContext.NONE;
        }

        /*
         * C string.
         *
         * Only strings belonging to an inline
         * assembly statement receive SIWA
         * instruction/CSR proposals.
         */
        if (ICPartitions.C_STRING.equals(
                contentType)) {

            if (isInlineAssemblyContext(
                    document,
                    invocationOffset)) {

                return SiwaCompletionContext.INLINE_ASSEMBLY;
            }

            return SiwaCompletionContext.NONE;
        }

        /*
         * Normal source partition.
         */
        if (IDocument.DEFAULT_CONTENT_TYPE.equals(
                contentType)) {

            return SiwaCompletionContext.C_CODE;
        }

        /*
         * Comments, character literals and other
         * partitions do not receive SIWA proposals.
         */
        return SiwaCompletionContext.NONE;
    }

    /**
     * Checks whether the cursor is currently after
     * a local include such as:
     *
     * #include "cust|
     */
    private static boolean isLocalIncludeContext(
            IDocument document,
            int offset)
            throws BadLocationException {

        String line =
                getLineBeforeCursor(
                        document,
                        offset);

        return line.matches(
                "\\s*#\\s*include\\s*\"[^\"]*");
    }

    /**
     * Determines whether a C string belongs to an
     * inline assembly statement.
     */
    private static boolean isInlineAssemblyContext(
            IDocument document,
            int offset)
            throws BadLocationException {

        int start =
                Math.max(
                        0,
                        offset - ASM_LOOKBACK);

        String beforeCursor =
                document.get(
                        start,
                        offset - start);

        Matcher matcher =
                ASM_PATTERN.matcher(
                        beforeCursor);

        int lastAssemblyStart =
                -1;

        int assemblyOpeningParenthesis =
                -1;

        while (matcher.find()) {

            lastAssemblyStart =
                    matcher.start();

            assemblyOpeningParenthesis =
                    matcher.end() - 1;
        }

        if (lastAssemblyStart < 0
                || assemblyOpeningParenthesis < 0) {

            return false;
        }

        /*
         * If the most recent assembly expression
         * was already closed, this string does not
         * belong to that assembly statement.
         */
        String afterOpeningParenthesis =
                beforeCursor.substring(
                        assemblyOpeningParenthesis + 1);

        int lastClosedStatement =
                afterOpeningParenthesis
                        .lastIndexOf(");");

        return lastClosedStatement < 0;
    }

    // =========================================================
    // FUNCTIONS
    // =========================================================

    /**
     * Adds functions from the base SIWA
     * configuration.
     */
    private static void addBaseFunctions(
            SiwaArchitecture architecture,
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String prefix,
            int invocationOffset) {

        for (SiwaFunction function
                : architecture.getFunctions()) {

            String description =
                    function.getDescription();

            if (description == null
                    || description.isBlank()) {

                description =
                        "Function from the base "
                        + "SIWA configuration";
            }

            addProposal(
                    proposals,
                    addedNames,
                    function.getName(),
                    "Function",
                    description,
                    prefix,
                    invocationOffset);
        }
    }

    /**
     * Adds functions registered specifically
     * by the current project.
     */
    private void addProjectFunctions(
            IProject project,
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String prefix,
            int invocationOffset) {

        try {

            List<SiwaRegisteredElement> elements =
                    SiwaCompatibilityStore
                            .getRegisteredElements(
                                    project);

            for (SiwaRegisteredElement element
                    : elements) {

                if (element.type()
                        != SiwaUnsupportedElementType.FUNCTION) {

                    continue;
                }

                String description =
                        element.description();

                if (description == null
                        || description.isBlank()) {

                    description =
                            "Function registered as "
                            + "SIWA-compatible by "
                            + "this project";
                }

                addProposal(
                        proposals,
                        addedNames,
                        element.name(),
                        "Project Function",
                        description,
                        prefix,
                        invocationOffset);
            }

        } catch (CoreException exception) {

            errorMessage =
                    "Unable to read project SIWA "
                    + "functions: "
                    + exception.getMessage();
        }
    }

    // =========================================================
    // LIBRARIES
    // =========================================================

    /**
     * Adds libraries from the base
     * SIWA configuration.
     */
    private static void addBaseLibraries(
            SiwaArchitecture architecture,
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String prefix,
            int invocationOffset) {

        for (SiwaLibrary library
                : architecture.getLibraries()) {

            addProposal(
                    proposals,
                    addedNames,
                    library.getName(),
                    "Library",
                    "Library from the base "
                            + "SIWA configuration",
                    prefix,
                    invocationOffset);
        }
    }

    /**
     * Adds libraries registered specifically
     * by the current project.
     */
    private void addProjectLibraries(
            IProject project,
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String prefix,
            int invocationOffset) {

        try {

            List<SiwaRegisteredElement> elements =
                    SiwaCompatibilityStore
                            .getRegisteredElements(
                                    project);

            for (SiwaRegisteredElement element
                    : elements) {

                if (element.type()
                        != SiwaUnsupportedElementType.LIBRARY) {

                    continue;
                }

                addProposal(
                        proposals,
                        addedNames,
                        element.name(),
                        "Project Library",
                        "Library registered as "
                                + "SIWA-compatible by "
                                + "this project",
                        prefix,
                        invocationOffset);
            }

        } catch (CoreException exception) {

            errorMessage =
                    "Unable to read project SIWA "
                    + "libraries: "
                    + exception.getMessage();
        }
    }

    // =========================================================
    // ASSEMBLY INSTRUCTIONS
    // =========================================================

    private static void addInstructions(
            SiwaArchitecture architecture,
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String prefix,
            int invocationOffset) {

        for (SiwaInstruction instruction
                : architecture.getInstructions()) {

            addProposal(
                    proposals,
                    addedNames,
                    instruction.getName(),
                    "Instruction",
                    "Instruction supported by SIWA",
                    prefix,
                    invocationOffset);
        }
    }

    // =========================================================
    // CSR
    // =========================================================

    private static void addCSRs(
            SiwaArchitecture architecture,
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String prefix,
            int invocationOffset) {

        for (SiwaCSR csr
                : architecture.getCSRs()) {

            String information =
                    String.format(
                            "SIWA CSR - address 0x%02X",
                            csr.getAddress());

            addProposal(
                    proposals,
                    addedNames,
                    csr.getName(),
                    "CSR",
                    information,
                    prefix,
                    invocationOffset);
        }
    }

    // =========================================================
    // PROPOSAL CREATION
    // =========================================================

    /**
     * Adds one proposal when its name matches
     * the current prefix.
     */
    private static void addProposal(
            List<ICompletionProposal> proposals,
            Set<String> addedNames,
            String name,
            String type,
            String information,
            String prefix,
            int invocationOffset) {

        if (name == null
                || name.isBlank()) {

            return;
        }

        String safePrefix =
                prefix == null
                        ? ""
                        : prefix;

        String normalizedName =
                name.toLowerCase(
                        Locale.ROOT);

        String normalizedPrefix =
                safePrefix.toLowerCase(
                        Locale.ROOT);

        /*
         * Dynamic prefix filtering.
         *
         * Example:
         *
         * e  -> ECALL, EBREAK
         * eb -> EBREAK
         */
        if (!normalizedName.startsWith(
                normalizedPrefix)) {

            return;
        }

        if (!addedNames.add(
                normalizedName)) {

            return;
        }

        int replacementOffset =
                invocationOffset
                        - safePrefix.length();

        int replacementLength =
                safePrefix.length();

        String displayString =
                name
                        + " - SIWA "
                        + type;

        CompletionProposal proposal =
                new CompletionProposal(
                        name,
                        replacementOffset,
                        replacementLength,
                        name.length(),
                        null,
                        displayString,
                        null,
                        information);

        proposals.add(
                proposal);
    }

    // =========================================================
    // INCLUDE PREFIX
    // =========================================================

    /**
     * Computes the prefix following the opening
     * quotation mark of a local include.
     *
     * Example:
     *
     * #include "custom_dr|
     *
     * prefix = custom_dr
     */
    private static String computeIncludePrefix(
            ContentAssistInvocationContext context)
            throws BadLocationException {

        IDocument document =
                context.getDocument();

        if (document == null) {
            return "";
        }

        String line =
                getLineBeforeCursor(
                        document,
                        context.getInvocationOffset());

        int quote =
                line.lastIndexOf('"');

        if (quote < 0
                || quote + 1 > line.length()) {

            return "";
        }

        return line.substring(
                quote + 1);
    }

    // =========================================================
    // DOCUMENT UTILITIES
    // =========================================================

    /**
     * Returns the contents of the current line
     * from its beginning to the cursor.
     */
    private static String getLineBeforeCursor(
            IDocument document,
            int offset)
            throws BadLocationException {

        if (document.getLength() == 0) {
            return "";
        }

        int safeOffset =
                Math.max(
                        0,
                        Math.min(
                                offset,
                                document.getLength()));

        int lineOffsetProbe =
                safeOffset == document.getLength()
                        ? Math.max(
                                0,
                                safeOffset - 1)
                        : safeOffset;

        int lineNumber =
                document.getLineOfOffset(
                        lineOffsetProbe);

        IRegion lineInformation =
                document.getLineInformation(
                        lineNumber);

        int lineStart =
                lineInformation.getOffset();

        int length =
                Math.max(
                        0,
                        safeOffset - lineStart);

        return document.get(
                lineStart,
                length);
    }

    // =========================================================
    // PROJECT / FILE RESOLUTION
    // =========================================================

    private static IProject resolveProject(
            ICEditorContentAssistInvocationContext context) {

        ICProject cProject =
                context.getProject();

        if (cProject == null) {
            return null;
        }

        return cProject.getProject();
    }

    /**
     * Resolves the current CDT translation unit
     * to an Eclipse workspace file.
     */
    private static IFile resolveFile(
            ICEditorContentAssistInvocationContext context) {

        ITranslationUnit translationUnit =
                context.getTranslationUnit();

        if (translationUnit == null) {
            return null;
        }

        return translationUnit.getFile();
    }

    private static boolean isAssemblyFile(
            IFile file) {

        if (file == null) {
            return false;
        }

        String extension =
                file.getFileExtension();

        return extension != null
                && extension.equalsIgnoreCase(
                        "s");
    }

    // =========================================================
    // SIWA PROJECT CHECK
    // =========================================================

    private boolean isSiwaProject(
            IProject project) {

        if (project == null
                || !project.isAccessible()) {

            return false;
        }

        try {

            return project.hasNature(
                    SIWA_NATURE_ID);

        } catch (CoreException exception) {

            errorMessage =
                    "Unable to determine whether "
                    + "the current project uses SIWA: "
                    + exception.getMessage();

            return false;
        }
    }

    // =========================================================
    // CONTEXT INFORMATION
    // =========================================================

    @Override
    public List<IContextInformation>
            computeContextInformation(
                    ContentAssistInvocationContext context,
                    IProgressMonitor monitor) {

        return Collections.emptyList();
    }

    @Override
    public String getErrorMessage() {

        return errorMessage;
    }

    @Override
    public void sessionEnded() {

        errorMessage = null;
    }
}