package b.language.server.proBManagement.prob

import b.language.server.communication.CommunicatorInterface
import b.language.server.dataStorage.ProBSettings
import b.language.server.dataStorage.Settings
import b.language.server.proBManagement.ProBInterface
import com.google.inject.Guice
import de.prob.animator.command.CompleteIdentifierCommand
import com.google.inject.Stage
import org.eclipse.lsp4j.Diagnostic
import org.eclipse.lsp4j.MessageType
import java.io.File

/**
 * Creates the ProB kernel access and maintenance
 */
class ProBKernelManager(private val communicator : CommunicatorInterface) : ProBInterface {

    @Volatile private var kernel : ProBKernel
    private var probHome = "DEFAULT"

    init{
        kernel = setup()
    }


    /**
     * @return an instance of ProB kernel
     */
    private fun setup() : ProBKernel {
        val injector = Guice.createInjector(Stage.PRODUCTION, ProBKernelModule(communicator))
        val kernel : ProBKernel
        try{
            kernel = injector.getInstance(ProBKernel::class.java)
        }catch (e : de.prob.exception.CliError){
            throw Exception("wrong path to prob $probHome")
        }
        return kernel
    }

    private fun replaceKernel() {
        val oldKernel = kernel
        kernel = setup()
        oldKernel.kill()
    }

    /**
     * Checks if the given ProB home matches - if not a knew prob kernel will be initialized
     * @param probNewHome the potential new ProB home
     * @return changes was successful/no change at all
     */
    private fun checkProBVersionSetting(probNewHome : String) : Boolean{
        return if(probNewHome != probHome)
        {
            if(probNewHome == "DEFAULT"){ //Use default ProB
                System.clearProperty("prob.home")
                replaceKernel()
                probHome = probNewHome
                true
            }
            else {

                val dict = File(probNewHome)
                if (dict.exists() && dict.isDirectory) { // Use custom ProB
                    System.setProperty("prob.home", probNewHome)
                    replaceKernel()
                    probHome = probNewHome
                    true
                } else {
                    false
                }
            }
        }else{
            true
        }
    }


    /**
     * Checks the given document with the help of ProB
     * @param file the source to check
     * @param settings the settings for this document
     * @return all problems found, grouped by document URI
     *
     * @throws CouldNotFindProBHomeException the given path ist not "DEFAULT" and wrong
     */
    override fun checkDocument(file : File, settings: Settings): Map<String, List<Diagnostic>> {

        communicator.sendDebugMessage("try to use ${settings.probHome} as prob version instead of " + System.getProperty("prob.home"), MessageType.Info)
        val result = checkProBVersionSetting(settings.probHome)
        if(!result){
          throw CouldNotFindProBHomeException("searched at ${settings.probHome} for prob but found nothing - make sure " +
                  "you point to the prob directory not to probcli.sh/probcli")
        }

        communicator.sendDebugMessage("success!", MessageType.Info)
        communicator.sendDebugMessage("checking document", MessageType.Info)
        return kernel.check(file, ProBSettings(wdChecks = settings.wdChecks, strictChecks = settings.strictChecks,
                performanceHints = settings.performanceHints))
    }

    override fun completeIdentifier(prefix: String): List<CompleteIdentifierCommand.Completion> {
        return kernel.completeIdentifier(prefix)
    }
}
