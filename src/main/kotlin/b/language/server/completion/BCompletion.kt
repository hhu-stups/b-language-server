package b.language.server.completion

import de.prob.animator.command.CompleteIdentifierCommand
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.jsonrpc.messages.Either

/**
 * Helpers to turn the results of ProB's [CompleteIdentifierCommand] into LSP completion items.
 */
object BCompletion {

    private fun isIdentifierStart(c: Char): Boolean =
        c == '@' || c == '\\' || (Character.isJavaIdentifierStart(c) && !Character.isIdentifierIgnorable(c))

    private fun isIdentifierPart(c: Char): Boolean =
        Character.isJavaIdentifierPart(c) && !Character.isIdentifierIgnorable(c)

    private fun isIdentifierChar(text: String, index: Int): Boolean {
        val c = text[index]
        if (index == 0) {
            return isIdentifierStart(c)
        }
        val p = text[index - 1]
        return if (isIdentifierStart(p) || isIdentifierPart(p)) isIdentifierPart(c) else isIdentifierStart(c)
    }

    /**
     * Extracts the identifier (or LaTeX command like `\in`) that ends at the end of the given text.
     * @param textBeforeCursor the text of the current line up to the cursor position
     * @return the prefix to complete, possibly empty
     */
    fun extractPrefix(textBeforeCursor: String): String {
        var first = textBeforeCursor.length
        while (first > 0 && isIdentifierChar(textBeforeCursor, first - 1)) {
            first--
        }
        return textBeforeCursor.substring(first)
    }

    /**
     * Maps the completion type reported by ProB onto an LSP completion item kind.
     */
    fun kindOf(type: String): CompletionItemKind {
        val t = type.lowercase()
        return when {
            "keyword" in t -> CompletionItemKind.Keyword
            "operation" in t -> CompletionItemKind.Method
            "constant" in t -> CompletionItemKind.Constant
            "variable" in t -> CompletionItemKind.Variable
            "enum" in t || "element" in t -> CompletionItemKind.EnumMember
            "set" in t || "type" in t -> CompletionItemKind.Class
            "definition" in t -> CompletionItemKind.Function
            "latex" in t || "unicode" in t || "ascii" in t -> CompletionItemKind.Operator
            "color" in t || "colour" in t -> CompletionItemKind.Color
            "string" in t -> CompletionItemKind.Text
            else -> CompletionItemKind.Text
        }
    }

    /**
     * Creates the completion items replacing the given prefix, which ends at the given position.
     */
    fun toCompletionItems(prefix: String, position: Position,
                          completions: List<CompleteIdentifierCommand.Completion>): List<CompletionItem> {
        val range = Range(Position(position.line, position.character - prefix.length), position)
        return completions.distinctBy { it.completion }.map { completion ->
            val item = CompletionItem(completion.completion)
            item.kind = kindOf(completion.type)
            item.detail = completion.type
            item.textEdit = Either.forLeft(TextEdit(range, completion.completion))
            // e.g. \in is completed to ∈: the client must not filter the item away
            item.filterText = if (completion.completion.startsWith(prefix, ignoreCase = true)) completion.completion else prefix
            item
        }
    }
}
