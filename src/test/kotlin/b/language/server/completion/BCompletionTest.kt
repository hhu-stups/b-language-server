package b.language.server.completion

import DummyCommunicator
import b.language.server.BDocumentService
import b.language.server.prob2.proBMangement.BDocumentServiceTest
import b.language.server.dataStorage.Settings
import b.language.server.proBManagement.ProBInterface
import de.prob.animator.command.CompleteIdentifierCommand
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BCompletionTest {

    @Test
    fun extractPrefix() {
        assertEquals("", BCompletion.extractPrefix(""))
        assertEquals("", BCompletion.extractPrefix("x := "))
        assertEquals("cou", BCompletion.extractPrefix("x := cou"))
        assertEquals("abc_1", BCompletion.extractPrefix("x:abc_1"))
        assertEquals("\\in", BCompletion.extractPrefix("x \\in"))
        assertEquals("\\", BCompletion.extractPrefix("x \\"))
        assertEquals("y", BCompletion.extractPrefix("x\\y"))
    }

    @Test
    fun kindOf() {
        assertEquals(CompletionItemKind.Keyword, BCompletion.kindOf("keyword"))
        assertEquals(CompletionItemKind.Variable, BCompletion.kindOf("variable"))
        assertEquals(CompletionItemKind.Constant, BCompletion.kindOf("constant"))
        assertEquals(CompletionItemKind.Method, BCompletion.kindOf("operation"))
        assertEquals(CompletionItemKind.Text, BCompletion.kindOf("something_unknown"))
    }

    @Test
    fun toCompletionItems() {
        val position = Position(3, 7)
        val items = BCompletion.toCompletionItems("\\in", position, listOf(
            CompleteIdentifierCommand.Completion("∈", "latex"),
            CompleteIdentifierCommand.Completion("∈", "latex"),
            CompleteIdentifierCommand.Completion("\\int", "latex"),
        ))
        assertEquals(listOf("∈", "\\int"), items.map { it.label })
        val edit = items.first().textEdit.left
        assertEquals(Range(Position(3, 4), position), edit.range)
        assertEquals("∈", edit.newText)
        // the unicode symbol does not start with the prefix, so the typed text must be used for client side filtering
        assertEquals("\\in", items[0].filterText)
        assertEquals("\\int", items[1].filterText)
    }

    private class FakeProB : ProBInterface {
        val requestedPrefixes = mutableListOf<String>()

        override fun checkDocument(file: File, settings: Settings): Map<String, List<Diagnostic>> = mapOf()

        override fun completeIdentifier(prefix: String): List<CompleteIdentifierCommand.Completion> {
            requestedPrefixes.add(prefix)
            return listOf(CompleteIdentifierCommand.Completion("counter", "variable"))
        }
    }

    @Test
    fun completionUsesCurrentDocumentText() {
        val proB = FakeProB()
        val service = BDocumentService(BDocumentServiceTest.DummyServer(), DummyCommunicator(), proB)
        val uri = File("src/test/resources/Lift.mch").toURI().toString()
        service.didOpen(DidOpenTextDocumentParams(TextDocumentItem(uri, "classicalb", 1, "MACHINE M\nEND")))
        val change = DidChangeTextDocumentParams(VersionedTextDocumentIdentifier(uri, 2),
            listOf(TextDocumentContentChangeEvent("MACHINE M\nINVARIANT co\nEND")))
        service.didChange(change)

        val result = service.completion(CompletionParams(TextDocumentIdentifier(uri), Position(1, 12))).get().right

        assertEquals(listOf("co"), proB.requestedPrefixes)
        assertTrue(result.isIncomplete)
        assertEquals("counter", result.items.single().label)
        assertEquals(Range(Position(1, 10), Position(1, 12)), result.items.single().textEdit.left.range)
    }
}
