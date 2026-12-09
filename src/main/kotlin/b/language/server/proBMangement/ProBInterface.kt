package b.language.server.proBMangement

import b.language.server.dataStorage.Settings
import de.prob.animator.command.CompleteIdentifierCommand
import org.eclipse.lsp4j.Diagnostic
import java.io.File

interface ProBInterface {

    /**
     * Checks the given document with the help of ProB
     * @param file the source to check
     * @param settings the settings for this document
     * @return a list of all problems found
     */
    fun checkDocument(file : File, settings: Settings) : List<Diagnostic>

    /**
     * Asks ProB for possible completions of the given prefix (keywords, LaTeX/ASCII to unicode conversions and
     * the identifiers of the most recently checked machine)
     * @param prefix the identifier prefix to complete
     * @return the possible completions
     */
    fun completeIdentifier(prefix : String) : List<CompleteIdentifierCommand.Completion>

}
