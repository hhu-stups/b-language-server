package b.language.server

import b.language.server.communication.CommunicatorInterface
import b.language.server.completion.BCompletion
import b.language.server.highlighting.BSemanticTokens
import b.language.server.proBManagement.ProBInterface
import b.language.server.proBManagement.prob.CouldNotFindProBHomeException
import b.language.server.proBManagement.prob.documentUri
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.jsonrpc.messages.Either
import org.eclipse.lsp4j.services.TextDocumentService
import org.slf4j.LoggerFactory
import java.io.File
import java.net.URI
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class BDocumentService(private val server: ServerInterface,
                       private val communicator: CommunicatorInterface,
                       private val proBInterface: ProBInterface,
                       private val checkExecutor: Executor = Executors.newSingleThreadExecutor { runnable ->
                           Thread(runnable, "ProB document checks").apply { isDaemon = true }
                       }) : TextDocumentService {

    private val logger = LoggerFactory.getLogger(BDocumentService::class.java)
    private val documents = ConcurrentHashMap<String, String>()
    private val issueTracker : ConcurrentHashMap<String, Set<String>> = ConcurrentHashMap()
    private val checkRunning = AtomicBoolean(false)

    /**
     * The document open notification is sent from the client to the server to
     * signal newly opened text documents. The document's truth is now managed
     * by the client and the server must not try to read the document's truth
     * using the document's uri.
     *
     * Registration Options: TextDocumentRegistrationOptions
     */
    override fun didOpen(params: DidOpenTextDocumentParams?) {
        documents[params?.textDocument!!.uri] = params.textDocument!!.text
        communicator.sendDebugMessage("document ${params.textDocument.uri} was opened", MessageType.Info)
        checkDocument(toFile(params.textDocument.uri))
    }

    /**
     * The document save notification is sent from the client to the server when
     * the document for saved in the client.
     *
     * Registration Options: TextDocumentSaveRegistrationOptions
     */
    override fun didSave(params: DidSaveTextDocumentParams?) {

        communicator.sendDebugMessage("document ${params!!.textDocument.uri} was saved", MessageType.Info)
        checkDocument(toFile(params.textDocument.uri))

    }

    /**
     * Converts a document URI to a file. URI.path must not be used for this, as it keeps the leading slash
     * of Windows paths (file:///c%3A/M.mch has the path /c:/M.mch).
     */
    private fun toFile(uri: String): File = File(URI(uri))

    /**
     * checks a document via prob and the set options
     *
     * The check is executed on a separate thread: the settings future is completed by the thread reading
     * the messages from the client, so checking synchronously would block all other requests during the check.
     * @param file the uri to perform actions on
     * @return a future which completes when the check is done
     */
    fun checkDocument(file : File) : CompletableFuture<Void> {



        val clientSettings = server.getDocumentSettings(documentUri(file))
        communicator.sendDebugMessage("waiting for document settings", MessageType.Info)

        return clientSettings.thenAcceptAsync({ settings ->
            checkRunning.set(true)
            communicator.setDebugMode(settings.debugMode)
            communicator.sendDebugMessage("settings are $settings", MessageType.Info)

            try{
                val sortedDiagnostic = proBInterface.checkDocument(file, settings)
                sortedDiagnostic.forEach { entry -> communicator.publishDiagnostics(entry.key, entry.value)}
                communicator.showMessage("Evaluation done: ${sortedDiagnostic.values.sumOf { it.size }} problem(s)", MessageType.Log)

                val filesWithProblems = sortedDiagnostic.keys.toList()
                val invalidFiles = calculateToInvalidate(file, filesWithProblems)
                invalidFiles.forEach{uri -> communicator.publishDiagnostics(uri, listOf())}
                communicator.sendDebugMessage("invalidating old files $invalidFiles", MessageType.Info)
                issueTracker[file.absolutePath] = filesWithProblems.toSet()

            }catch (e : CouldNotFindProBHomeException){
                communicator.sendDebugMessage(e.localizedMessage, MessageType.Info)
                communicator.showMessage(e.localizedMessage, MessageType.Error)
            }catch (e : Exception){
                logger.error("check of {} failed", file, e)
                communicator.showMessage("ProB could not check ${file.name}: ${e.message}", MessageType.Error)
            }finally {
                checkRunning.set(false)
            }
        }, checkExecutor)

    }


    /**
     * Gets all uris that are no longer contain problems
     * @param file the uri of the current main file
     * @param filesWithProblems uris of files containing problems
     */
    private fun calculateToInvalidate(file : File, filesWithProblems : List<String>) : List<String>{
        val currentlyDisplayed = issueTracker[file.absolutePath].orEmpty()
        return currentlyDisplayed.subtract(filesWithProblems).toList()
    }

    /**
     * The document close notification is sent from the client to the server
     * when the document got closed in the client. The document's truth now
     * exists where the document's uri points to (e.g. if the document's uri is
     * a file uri the truth now exists on disk).
     *
     * Registration Options: TextDocumentRegistrationOptions
     */
    override fun didClose(params: DidCloseTextDocumentParams?) {
        communicator.sendDebugMessage("document ${params!!.textDocument.uri} was closed - removing meta data", MessageType.Info)
        documents.remove(params.textDocument.uri)
        server.removeDocumentSettings(documentUri(toFile(params.textDocument.uri)))
    }

    /**
     * The document change notification is sent from the client to the server to
     * signal changes to a text document.
     *
     * The document is not checked here: ProB checks the file on disk, which only changes on save.
     * Checking on every keystroke would only repeat the last check and block the ProB instance
     * for other requests like code completion.
     *
     * Registration Options: TextDocumentChangeRegistrationOptions
     */
    override fun didChange(params: DidChangeTextDocumentParams?) {

        communicator.sendDebugMessage("document ${params!!.textDocument.uri} was changed", MessageType.Info)
        // the server uses full document sync, so the last change contains the whole text
        params.contentChanges.lastOrNull()?.let { change -> documents[params.textDocument.uri] = change.text }
    }

    /**
     * The document semantic tokens request is sent from the client to the server to compute the
     * syntax highlighting of the whole document. The highlighting is computed with the BLexer.
     */
    override fun semanticTokensFull(params: SemanticTokensParams?): CompletableFuture<SemanticTokens> {
        return CompletableFuture.supplyAsync {
            val uri = params!!.textDocument.uri
            val text = documents[uri].orEmpty()
            SemanticTokens(BSemanticTokens.compute(text, rulesMachine = uri.endsWith(".rmch", ignoreCase = true)))
        }
    }

    /**
     * The completion request is sent from the client to the server to compute completion items at a given
     * cursor position. The completions are computed by ProB via CompleteIdentifierCommand.
     */
    override fun completion(params: CompletionParams?): CompletableFuture<Either<MutableList<CompletionItem>, CompletionList>> {
        return CompletableFuture.supplyAsync {
            val text = documents[params!!.textDocument.uri].orEmpty()
            val position = params.position
            val line = text.lineSequence().elementAtOrNull(position.line).orEmpty()
            val prefix = BCompletion.extractPrefix(line.take(position.character))

            val items = try {
                BCompletion.toCompletionItems(prefix, position, proBInterface.completeIdentifier(prefix))
            } catch (e: Exception) {
                logger.warn("completion of '{}' failed", prefix, e)
                listOf()
            }
            // the result depends on the prefix (e.g. LaTeX commands), so the client has to ask again when typing
            Either.forRight(CompletionList(true, items))
        }
    }

}
