package b.language.server.prob2.proBMangement

import DummyCommunicator
import b.language.server.proBManagement.prob.DIAGNOSTIC_SOURCE
import b.language.server.proBManagement.prob.convertErrorItems
import b.language.server.proBManagement.prob.documentUri
import b.language.server.proBManagement.prob.getErrorItemType
import de.prob.animator.domainobjects.ErrorItem
import org.eclipse.lsp4j.Diagnostic
import org.eclipse.lsp4j.DiagnosticSeverity
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UtilTest {


    @Test
    fun generateErrorItem()
    {
        val startLine = 100
        val statCol = 100
        val endLine = 101
        val endCol = 101
        val message = "hello"
        val file = File("/test")

         val errorItem = ErrorItem(message, ErrorItem.Type.INTERNAL_ERROR,
                 listOf(ErrorItem.Location(file.absolutePath, startLine,statCol,endLine,endCol)))

         val diagnostic = Diagnostic(
                 Range(
                         Position(startLine-1, statCol),
                         Position(endLine-1, endCol)),
                 message, DiagnosticSeverity.Error, DIAGNOSTIC_SOURCE)

        val errorItemAfter = convertErrorItems(listOf(errorItem), File("dummy"), DummyCommunicator() )

        assertEquals(mapOf(documentUri(file) to listOf(diagnostic)), errorItemAfter)
    }

    @Test
    fun documentUriIsAFileUri()
    {
        val uri = documentUri(File("/some dir/M.mch"))
        assertTrue(uri.startsWith("file:///"), uri)
        assertTrue(uri.endsWith("/some%20dir/M.mch"), uri)
    }

    @Test
    fun errorsWithoutLocationOrWithUnknownPositionAreReportedForTheLoadedFile()
    {
        val loaded = File("/loaded.mch")
        val errorItems = listOf(
            ErrorItem("no location", ErrorItem.Type.ERROR, listOf()),
            ErrorItem("unknown position", ErrorItem.Type.ERROR, listOf(ErrorItem.Location("", 0, -1, 0, -1))))

        val diagnostics = convertErrorItems(errorItems, loaded, DummyCommunicator())

        assertEquals(setOf(documentUri(loaded)), diagnostics.keys)
        assertEquals(listOf(Range(Position(0, 0), Position(0, 0))), diagnostics.values.single().map { it.range }.distinct())
    }

    @Test
    fun errorCodeTranslation_Error1()
    {
        val result = getErrorItemType(ErrorItem.Type.INTERNAL_ERROR)

        assertEquals(DiagnosticSeverity.Error, result)
    }

    @Test
    fun errorCodeTranslation_Error2()
    {
        val result = getErrorItemType(ErrorItem.Type.ERROR)

        assertEquals(DiagnosticSeverity.Error, result)
    }

    @Test
    fun errorCodeTranslation_Warning()
    {
        val result = getErrorItemType(ErrorItem.Type.WARNING)

        assertEquals(DiagnosticSeverity.Warning, result)
    }


}