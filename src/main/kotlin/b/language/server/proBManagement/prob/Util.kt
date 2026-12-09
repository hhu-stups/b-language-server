package b.language.server.proBManagement.prob

import b.language.server.communication.CommunicatorInterface
import de.prob.animator.domainobjects.ErrorItem
import org.eclipse.lsp4j.*
import java.io.File

const val DIAGNOSTIC_SOURCE = "ProB"

/**
 * @return the document URI (as used in the LSP) of the given file
 */
fun documentUri(file: File): String = file.absoluteFile.toPath().normalize().toUri().toString()

/**
 * Converts the errors of ProB into diagnostics
 * @param errorItems the errors to convert
 * @param currentLoadedFile the file errors without location are reported for
 * @return the diagnostics grouped by the URI of the document they belong to
 */
fun convertErrorItems(errorItems: List<ErrorItem>, currentLoadedFile: File, communicator: CommunicatorInterface) : Map<String, List<Diagnostic>>{
    return  errorItems.flatMap { errorItem ->
        errorItem.locations.map { location ->
            val file = if (location.filename.isNullOrBlank()) currentLoadedFile else File(location.filename)
            communicator.sendDebugMessage(documentUri(file), MessageType.Warning)
            documentUri(file) to Diagnostic(Range(
                    // LSP positions must not be negative
                    Position((location.startLine - 1).coerceAtLeast(0), location.startColumn.coerceAtLeast(0)),
                    Position((location.endLine - 1).coerceAtLeast(0), location.endColumn.coerceAtLeast(0))),
                    errorItem.message,
                    getErrorItemType(errorItem.type),
                    DIAGNOSTIC_SOURCE)

        }.ifEmpty { //Fallback when errors from prob do not have position infos
            listOf(documentUri(currentLoadedFile) to Diagnostic(Range(
                    Position(0,0),
                    Position(0,0)),
                    errorItem.message,
                    getErrorItemType(errorItem.type),
                    DIAGNOSTIC_SOURCE))
        }
    }.groupBy({ it.first }, { it.second })
}

fun mergeDiagnostics(vararg diagnostics: Map<String, List<Diagnostic>>) : Map<String, List<Diagnostic>> =
    diagnostics.flatMap { it.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.flatten() }

fun getErrorItemType(errorItem: ErrorItem.Type) : DiagnosticSeverity{
    return when(errorItem){
        ErrorItem.Type.ERROR -> {
            DiagnosticSeverity.Error
        }
        ErrorItem.Type.WARNING -> {
            DiagnosticSeverity.Warning
        }
        ErrorItem.Type.INTERNAL_ERROR -> {
            DiagnosticSeverity.Error
        }
        ErrorItem.Type.MESSAGE -> {
            DiagnosticSeverity.Information
        }
    }

}