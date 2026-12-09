package b.language.server.proBMangement.prob


import b.language.server.communication.CommunicatorInterface
import b.language.server.dataStorage.ProBSettings
import com.google.inject.Inject
import com.google.inject.Injector
import de.prob.animator.ReusableAnimator
import de.prob.animator.command.CheckWellDefinednessCommand
import de.prob.animator.command.CompleteIdentifierCommand
import de.prob.animator.domainobjects.ErrorItem
import de.prob.exception.ProBError
import de.prob.scripting.FactoryProvider
import de.prob.scripting.ModelFactory
import de.prob.statespace.AnimationSelector
import org.eclipse.lsp4j.Diagnostic
import org.eclipse.lsp4j.MessageType
import java.io.File
import java.io.IOException
import java.lang.Exception

/**
 * Represents the interface to communicate with prob kernel
 * Is called via injector
 * @see ProBKernelManager
 */
class ProBKernel @Inject constructor(private val injector : Injector,
                                     private val animationSelector: AnimationSelector,
                                     private val animator : ReusableAnimator,
                                     private val communicator : CommunicatorInterface) {


    /**
     * Checks the given machine file; prepares all necessary object
     * @param file the file to check
     * @param settings the settings under which the check takes place
     * @return the problems found, grouped by document URI
     */
    fun check(file : File, settings : ProBSettings) : Map<String, List<Diagnostic>>{
        communicator.sendDebugMessage("unloading old machine", MessageType.Info)
        unloadMachine()

        val factory = injector.getInstance(FactoryProvider.factoryClassFromExtension(file.absolutePath.substringAfterLast(".")))

        val informationListener = InformationListener(file, communicator)
        animator.addWarningListener(informationListener)

        communicator.sendDebugMessage("loading new machine", MessageType.Info)

        val problems = try {
            loadMachine(settings, file, factory)
        } finally {
            animator.removeWarningListener(informationListener)
        }

        communicator.sendDebugMessage("returning from kernel problems are $problems", MessageType.Info)

        return mergeDiagnostics(informationListener.getInformation(), problems)
    }

    /**
     * Does the main work
     * @param settings the settings of the document
     * @param file the path to the document
     * @param factory a factory
     */
    private fun loadMachine(settings: ProBSettings, file : File, factory : ModelFactory<*>): Map<String, List<Diagnostic>> {
        communicator.sendDebugMessage("creating new state space", MessageType.Info)

        val newStateSpace = animator.createStateSpace()
        communicator.sendDebugMessage("setting preferences", MessageType.Info)
        newStateSpace.changePreferences(prepareAdditionalSettings(settings))

        val errors = mutableListOf<ErrorItem>()

        try {
            factory.extract(file.absolutePath).loadIntoStateSpace(newStateSpace)
        } catch (e: IOException) {
            communicator.sendDebugMessage("IOException ${e.message}", MessageType.Info)
        } catch (e : ProBError){
            errors.addAll(e.errors)
        }

        if(errors.none { errorItem -> errorItem.type == ErrorItem.Type.ERROR }) {
            communicator.sendDebugMessage("No fatal errors found, continuing with option steps...", MessageType.Info)

            if (settings.strictChecks) {
                errors.addAll(newStateSpace.performExtendedStaticChecks())
            }

            try {
                communicator.sendDebugMessage("executing optional steps", MessageType.Info)
                executeAdditionalOptions(settings)
            } catch (e: RuntimeException) {
                communicator.sendDebugMessage("something bad happened, statespace was killed", MessageType.Warning)
                newStateSpace.kill()
            }

        }

        communicator.sendDebugMessage("processing errors", MessageType.Info)
        newStateSpace.kill()
        return convertErrorItems(errors, file, communicator)
    }


    /**
     * executes additional commands, which are defined as separate command, all others are executed at
     * @see prepareAdditionalSettings
     * @param settings the settings to be executed as command
     */
    private fun executeAdditionalOptions(settings : ProBSettings){
        if(settings.wdChecks){
            communicator.sendDebugMessage("doing WD checks", MessageType.Info)
           animator.execute(CheckWellDefinednessCommand())
        }
    }

    /**
     * Computes possible completions for the given prefix.
     * The command is executed directly on the reusable animator: killing a state space does not unload the
     * machine on the Prolog side, so the identifiers of the most recently checked machine are suggested as well.
     * @param prefix the identifier prefix to complete
     * @return the possible completions
     */
    fun completeIdentifier(prefix : String) : List<CompleteIdentifierCommand.Completion> {
        val cmd = CompleteIdentifierCommand(prefix)
        cmd.isIgnoreCase = true
        cmd.isLatexToUnicode = true
        cmd.isAsciiToUnicode = true
        cmd.addKeywordContext(CompleteIdentifierCommand.KeywordContext.ALL)
        cmd.addKeywordContext(CompleteIdentifierCommand.KeywordContext.LATEX)
        cmd.addKeywordContext(CompleteIdentifierCommand.KeywordContext.STRING)
        animator.execute(cmd)
        return cmd.completions
    }

    fun kill() {
        animator.kill()
    }

    /**
     * to clean up a machine
     */
    private fun unloadMachine() {

        val oldTrace = animationSelector.currentTrace
        if (oldTrace != null) {
            assert(oldTrace.stateSpace === animator.currentStateSpace)
            animationSelector.changeCurrentAnimation(null)
            oldTrace.stateSpace.kill()
        }

    }


    companion object {
        /**
         * prepares a map with additional settings
         * note that the -lint option is an extra call to the state space and must be performed elsewhere
         * @param proBSettings the settings to put in the map
         * @return the settings map
         */
        internal fun prepareAdditionalSettings(proBSettings: ProBSettings): MutableMap<String, String> {
            val settings = mutableMapOf<String, String>()
            val strict = proBSettings.strictChecks.toString().uppercase()
            settings["STRICT_CLASH_CHECKING"] = strict
            settings["TYPE_CHECK_DEFINITIONS"] = strict
            settings["PERFORMANCE_INFO"] = proBSettings.performanceHints.toString().uppercase()
            return settings
        }
    }


}