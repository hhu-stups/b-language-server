package b.language.server

import b.language.server.communication.Communicator
import b.language.server.dataStorage.Settings
import b.language.server.highlighting.BSemanticTokens
import b.language.server.proBManagement.prob.ProBKernelManager
import com.google.gson.JsonObject
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.jsonrpc.messages.Either
import org.eclipse.lsp4j.services.*
import java.util.concurrent.CompletableFuture
import kotlin.collections.HashMap
import kotlin.system.exitProcess

class Server : LanguageServer, ServerInterface {

    private val textDocumentService : TextDocumentService = BDocumentService(this, Communicator, ProBKernelManager(Communicator))
    private val bWorkspaceService : WorkspaceService = BWorkspaceService(this, Communicator)
    private lateinit var languageClient : LanguageClient
    var globalSettings : Settings = Settings()
    val documentSettings : HashMap<String, CompletableFuture<Settings>> = HashMap()
    var configurationAbility : Boolean = true
    @Volatile private var shutdownRequested = false




    override fun initialize(params: InitializeParams?): CompletableFuture<InitializeResult> {
        // workspace/configuration must only be requested if the client supports it
        configurationAbility = params?.capabilities?.workspace?.configuration == true
        val res = InitializeResult(ServerCapabilities())
        val textDocumentSync = TextDocumentSyncOptions()
        textDocumentSync.openClose = true
        textDocumentSync.change = TextDocumentSyncKind.Full
        textDocumentSync.save = Either.forRight(SaveOptions(false)) // documents are checked on save
        res.capabilities.textDocumentSync = Either.forRight(textDocumentSync)
        res.capabilities.workspace = WorkspaceServerCapabilities(WorkspaceFoldersOptions())
        res.capabilities.workspace.workspaceFolders.supported = true
        res.capabilities.completionProvider = CompletionOptions(false, listOf("\\"))
        res.capabilities.semanticTokensProvider = SemanticTokensWithRegistrationOptions(BSemanticTokens.LEGEND, true)
        return CompletableFuture.supplyAsync { res }
    }

    /**
     * The shutdown request is sent from the client to the server. It asks the
     * server to shutdown, but to not exit (otherwise the response might not be
     * delivered correctly to the client). There is a separate exit notification
     * that asks the server to exit.
     */
    override fun shutdown(): CompletableFuture<Any> {
        shutdownRequested = true
        return CompletableFuture.completedFuture(null)
    }

    /**
     * Provides access to the textDocument services.
     */
    override fun getTextDocumentService(): TextDocumentService {
        return textDocumentService
    }

    /**
     * A notification to ask the server to exit its process.
     */
    override fun exit() {
        exitProcess(if (shutdownRequested) 0 else 1)
    }



    /**
     * Provides access to the workspace services.
     */
    override fun getWorkspaceService(): WorkspaceService {
        return bWorkspaceService
    }

    fun setRemoteProxy(remoteProxy: LanguageClient) {
        this.languageClient = remoteProxy
        Communicator.client = remoteProxy
    }


    /**
     * Get the settings for the current document - will fallback to global settings eventually; If setting not cached
     * method will try to get setting from the client
     * @param uri the uri of the document requested
     * @return settings of the document requested
     */
    override fun getDocumentSettings(uri : String) : CompletableFuture<Settings> {
        Communicator.sendDebugMessage("requesting configuration for document: $uri", MessageType.Info)
        return if(!configurationAbility){
            val returnValue = CompletableFuture<Settings>()
            returnValue.complete(globalSettings)

            returnValue
        } else {
            val configurationItem = ConfigurationItem()
            configurationItem.scopeUri = uri
            configurationItem.section = "prob"

            val requestedConfig = languageClient.configuration(ConfigurationParams(listOf(configurationItem)))
            documentSettings[uri] = CompletableFuture.allOf(requestedConfig).thenApply{ castJsonToSetting(requestedConfig.get().first() as JsonObject) }
            documentSettings[uri]!!
        }
    }

    override fun removeDocumentSettings(uri: String) {
        documentSettings.remove(uri)
    }





}
