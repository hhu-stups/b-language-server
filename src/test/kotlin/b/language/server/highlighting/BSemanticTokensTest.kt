package b.language.server.highlighting

import org.eclipse.lsp4j.SemanticTokenTypes
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BSemanticTokensTest {

    private data class Decoded(val line: Int, val char: Int, val text: String, val type: String)

    /** decodes the relative LSP encoding back into absolute positions */
    private fun decode(source: String, rulesMachine: Boolean = false): List<Decoded> {
        val lines = source.split("\n")
        val data = BSemanticTokens.compute(source, rulesMachine)
        val result = mutableListOf<Decoded>()
        var line = 0
        var char = 0
        for (i in data.indices step 5) {
            if (data[i] != 0) {
                char = 0
            }
            line += data[i]
            char += data[i + 1]
            val text = lines[line].substring(char, char + data[i + 2])
            result.add(Decoded(line, char, text, BSemanticTokens.LEGEND.tokenTypes[data[i + 3]]))
        }
        return result
    }

    @Test
    fun emptyDocument() {
        assertEquals(emptyList(), BSemanticTokens.compute(""))
    }

    @Test
    fun simpleMachine() {
        val source = """
            |MACHINE Test
            |VARIABLES x
            |INVARIANT x : NAT & x <= 10
            |INITIALISATION x := 0
            |END
        """.trimMargin()
        val tokens = decode(source)
        assertEquals(
            listOf(
                Decoded(0, 0, "MACHINE", SemanticTokenTypes.Keyword),
                Decoded(0, 8, "Test", SemanticTokenTypes.Variable),
                Decoded(1, 0, "VARIABLES", SemanticTokenTypes.Keyword),
                Decoded(1, 10, "x", SemanticTokenTypes.Variable),
                Decoded(2, 0, "INVARIANT", SemanticTokenTypes.Keyword),
                Decoded(2, 10, "x", SemanticTokenTypes.Variable),
                Decoded(2, 12, ":", SemanticTokenTypes.Operator),
                Decoded(2, 14, "NAT", SemanticTokenTypes.Type),
                Decoded(2, 18, "&", SemanticTokenTypes.Operator),
                Decoded(2, 20, "x", SemanticTokenTypes.Variable),
                Decoded(2, 22, "<=", SemanticTokenTypes.Operator),
                Decoded(2, 25, "10", SemanticTokenTypes.Number),
                Decoded(3, 0, "INITIALISATION", SemanticTokenTypes.Keyword),
                Decoded(3, 15, "x", SemanticTokenTypes.Variable),
                Decoded(3, 17, ":=", SemanticTokenTypes.Operator),
                Decoded(3, 20, "0", SemanticTokenTypes.Number),
                Decoded(4, 0, "END", SemanticTokenTypes.Keyword),
            ),
            tokens
        )
    }

    @Test
    fun tabsAndUnicode() {
        val source = "MACHINE M\nPROPERTIES\n\tc ∈ ℕ ∧ \"äö\" = \"x\"\nEND"
        val tokens = decode(source)
        assertTrue(tokens.contains(Decoded(2, 1, "c", SemanticTokenTypes.Variable)), tokens.toString())
        assertTrue(tokens.contains(Decoded(2, 3, "∈", SemanticTokenTypes.Operator)), tokens.toString())
        assertTrue(tokens.contains(Decoded(2, 5, "ℕ", SemanticTokenTypes.Type)), tokens.toString())
        assertTrue(tokens.contains(Decoded(2, 9, "\"äö\"", SemanticTokenTypes.String)), tokens.toString())
        assertTrue(tokens.contains(Decoded(3, 0, "END", SemanticTokenTypes.Keyword)), tokens.toString())
    }

    @Test
    fun multilineCommentIsSplitPerLine() {
        val source = "MACHINE M /* first\nsecond */\nEND"
        val tokens = decode(source)
        assertTrue(tokens.all { it.type == SemanticTokenTypes.Comment || it.text in setOf("MACHINE", "M", "END") }, tokens.toString())
        assertTrue(tokens.any { it.line == 1 && it.type == SemanticTokenTypes.Comment }, tokens.toString())
        assertEquals(Decoded(2, 0, "END", SemanticTokenTypes.Keyword), tokens.last())
    }

    @Test
    fun specialDefinitionName() {
        val source = "MACHINE M\nDEFINITIONS ANIMATION_FUNCTION == {}\nEND"
        assertTrue(decode(source).contains(Decoded(1, 12, "ANIMATION_FUNCTION", SemanticTokenTypes.Macro)))
    }

    @Test
    fun lexerErrorKeepsTokensBeforeError() {
        val source = "MACHINE M\nVARIABLES x\nINVARIANT x : NAT & \"unterminated\nEND"
        val tokens = decode(source)
        assertEquals(Decoded(0, 0, "MACHINE", SemanticTokenTypes.Keyword), tokens.first())
        assertTrue(tokens.contains(Decoded(2, 14, "NAT", SemanticTokenTypes.Type)), tokens.toString())
    }

    private val rulesMachine = """
        |RULES_MACHINE Rules
        |OPERATIONS
        |  RULE r1
        |  RULEID id1
        |  DEPENDS_ON_RULE r0
        |  ACTIVATION 1 = 1
        |  BODY
        |    RULE_FORALL x WHERE x : 1..3 EXPECT x > 0 COUNTEREXAMPLE STRING_FORMAT("~w", x) END
        |  END;
        |  COMPUTATION c1
        |  BODY
        |    DEFINE v TYPE POW(INTEGER) VALUE {1} END
        |  END
        |END
    """.trimMargin()

    @Test
    fun rulesDslKeywords() {
        val tokens = decode(rulesMachine, rulesMachine = true)
        val keywords = setOf("RULES_MACHINE", "OPERATIONS", "RULE", "RULEID", "DEPENDS_ON_RULE", "ACTIVATION", "BODY",
            "RULE_FORALL", "WHERE", "EXPECT", "COUNTEREXAMPLE", "END", "COMPUTATION", "DEFINE", "TYPE", "VALUE")
        for (keyword in keywords) {
            assertTrue(tokens.any { it.text == keyword && it.type == SemanticTokenTypes.Keyword }, "$keyword: $tokens")
        }
        assertTrue(tokens.any { it.text == "STRING_FORMAT" && it.type == SemanticTokenTypes.Macro }, tokens.toString())
        assertTrue(tokens.contains(Decoded(2, 7, "r1", SemanticTokenTypes.Variable)), tokens.toString())
        assertEquals(Decoded(13, 0, "END", SemanticTokenTypes.Keyword), tokens.last())
    }

    @Test
    fun rulesDslKeywordsAreIdentifiersInClassicalB() {
        val tokens = decode("MACHINE M\nCONSTANTS BODY, RULE\nPROPERTIES BODY = RULE\nEND")
        assertTrue(tokens.contains(Decoded(1, 10, "BODY", SemanticTokenTypes.Variable)), tokens.toString())
        assertTrue(tokens.contains(Decoded(1, 16, "RULE", SemanticTokenTypes.Variable)), tokens.toString())
    }
}
