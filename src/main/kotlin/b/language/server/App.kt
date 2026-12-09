package b.language.server

import org.eclipse.lsp4j.jsonrpc.Launcher
import org.eclipse.lsp4j.launch.LSPLauncher
import org.eclipse.lsp4j.services.LanguageClient
import java.io.*
import java.net.ServerSocket
import java.util.concurrent.Future


/**
 * Starts the server.
 *
 * With the argument `--stdio` (as recommended by the LSP specification), the messages are exchanged via stdin and
 * stdout. Otherwise, the server listens on a free port, which is printed as `<port>` to stdout.
 */
fun main(args: Array<String>) {
    if ("--stdio" in args) {
        // stdout is reserved for the JSON-RPC messages. Log output goes to stderr anyway (see
        // simplelogger.properties), but some dependencies print to System.out directly (e.g. the BParser in
        // verbose mode), which would corrupt the stream, so System.out is redirected to stderr as well.
        val out = System.out
        System.setOut(System.err)
        startServer(System.`in`, out)
        return
    }

    val socket = ServerSocket(0)

    println("<${socket.localPort}> is the port; opening connection and listening")
    val channel = socket.accept()
    //println("accepted connection from ${channel.inetAddress}")
    startServer(channel.getInputStream(), channel.getOutputStream())
}

fun startServer(inputStream: InputStream, outputStream: OutputStream){
    val server = Server()
    val launcher : Launcher<LanguageClient> = LSPLauncher.createServerLauncher(server, inputStream, outputStream)
    server.setRemoteProxy(launcher.remoteProxy)
    val startListing : Future<*> = launcher.startListening()
    startListing.get()
}
