package b.language.server.highlighting

import de.be4.classicalb.core.parser.BLexer
import de.be4.classicalb.core.parser.ParseOptions
import de.be4.classicalb.core.parser.grammars.RulesGrammar
import de.be4.classicalb.core.parser.lexer.LexerException
import de.be4.classicalb.core.parser.node.*
import de.be4.classicalb.core.parser.util.Utils
import org.eclipse.lsp4j.SemanticTokenModifiers
import org.eclipse.lsp4j.SemanticTokenTypes
import org.eclipse.lsp4j.SemanticTokensLegend
import java.io.IOException
import java.io.PushbackReader
import java.io.StringReader

/**
 * Computes LSP semantic tokens for B machines with the help of the [BLexer].
 *
 * Highlighting is purely lexical (no parser involved), so it also works for documents containing syntax errors.
 * Mapped onto the standard LSP token types.
 */
object BSemanticTokens {

    private data class Style(val type: String, val modifiers: Set<String> = emptySet())

    private val KEYWORD = Style(SemanticTokenTypes.Keyword)
    private val OPERATOR = Style(SemanticTokenTypes.Operator)
    private val BUILTIN_FUNCTION = Style(SemanticTokenTypes.Function, setOf(SemanticTokenModifiers.DefaultLibrary))
    private val BUILTIN_CONSTANT = Style(SemanticTokenTypes.EnumMember, setOf(SemanticTokenModifiers.DefaultLibrary))
    private val TYPE = Style(SemanticTokenTypes.Type, setOf(SemanticTokenModifiers.DefaultLibrary))
    private val NUMBER = Style(SemanticTokenTypes.Number)
    private val STRING = Style(SemanticTokenTypes.String)
    private val COMMENT = Style(SemanticTokenTypes.Comment)
    private val PRAGMA = Style(SemanticTokenTypes.Decorator)
    private val IDENTIFIER = Style(SemanticTokenTypes.Variable)
    private val SPECIAL_IDENTIFIER = Style(SemanticTokenTypes.Macro)

    private val TOKEN_TYPES = listOf(
        SemanticTokenTypes.Keyword, SemanticTokenTypes.Operator, SemanticTokenTypes.Function,
        SemanticTokenTypes.EnumMember, SemanticTokenTypes.Type, SemanticTokenTypes.Number,
        SemanticTokenTypes.String, SemanticTokenTypes.Comment, SemanticTokenTypes.Decorator,
        SemanticTokenTypes.Variable, SemanticTokenTypes.Macro
    )
    private val TOKEN_MODIFIERS = listOf(SemanticTokenModifiers.DefaultLibrary)

    /** The legend the server announces; indices of [TOKEN_TYPES]/[TOKEN_MODIFIERS] are used in the encoded data. */
    val LEGEND = SemanticTokensLegend(TOKEN_TYPES, TOKEN_MODIFIERS)

    private val STYLES: Map<Class<out Token>, Style> = buildMap {
        fun add(style: Style, vararg tokens: Class<out Token>) = tokens.forEach { put(it, style) }

        add(IDENTIFIER, TIdentifierLiteral::class.java)

        // machine clauses
        add(KEYWORD, TMachine::class.java, TOperations::class.java, TLocalOperations::class.java,
            TRefinement::class.java, TImplementation::class.java,
            TAssertions::class.java, TInitialisation::class.java, TSees::class.java, TPromotes::class.java,
            TUses::class.java, TIncludes::class.java, TImports::class.java, TRefines::class.java,
            TExtends::class.java, TSystem::class.java,
            TModel::class.java, TInvariant::class.java, TConcreteVariables::class.java,
            TAbstractVariables::class.java, TVariables::class.java, TProperties::class.java,
            TConstants::class.java, TAbstractConstants::class.java, TConcreteConstants::class.java,
            TConstraints::class.java, TSets::class.java, TDefinitions::class.java, TValue::class.java,
            TKwFreetypes::class.java, TKwReferences::class.java, TExpressions::class.java, TPredicates::class.java)

        // substitution keywords / control structures
        add(KEYWORD, TLet::class.java, TBe::class.java,
            TVar::class.java, TIn::class.java, TAny::class.java, TWhile::class.java, TWitnessKw::class.java,
            TDo::class.java, TVariant::class.java, TElsif::class.java, TIf::class.java, TThen::class.java,
            TElse::class.java, TEither::class.java,
            TCase::class.java, TSelect::class.java, TAssert::class.java, TWhen::class.java, TPre::class.java,
            TBegin::class.java, TChoice::class.java, TOr::class.java,
            TWhere::class.java, TOf::class.java, TEnd::class.java, TSkip::class.java)

        // assignments and builtin operators written as symbols
        add(OPERATOR, TAssign::class.java, TOutputParameters::class.java, TDoubleVerticalBar::class.java,
            TEmptySet::class.java, TDoubleColon::class.java, TLessGreater::class.java)

        // builtin functions written as words
        add(BUILTIN_FUNCTION, TClosure::class.java, TClosure1::class.java, TIterate::class.java,
            TId::class.java,
            TDom::class.java, TRan::class.java,
            TFnc::class.java, TRel::class.java,
            TQuantifiedInter::class.java, TQuantifiedUnion::class.java,
            TGeneralizedInter::class.java, TGeneralizedUnion::class.java,
            TFinite::class.java, TPartition::class.java,
            TRev::class.java,
            TFirst::class.java, TLast::class.java, TFront::class.java, TTail::class.java, TConc::class.java,
            TPrj1::class.java, TPrj2::class.java,
            TSucc::class.java, TPred::class.java,
            TCard::class.java, TSize::class.java,
            TMin::class.java, TMax::class.java,
            TSigma::class.java, TPi::class.java,
            TConvertIntCeiling::class.java, TConvertIntFloor::class.java, TConvertReal::class.java,
            TBoolCast::class.java)

        add(BUILTIN_CONSTANT, TTrue::class.java, TFalse::class.java, TMaxInt::class.java, TMinInt::class.java)

        // predicates
        add(OPERATOR, TNotEqual::class.java, TGreater::class.java, TLess::class.java,
            TElementOf::class.java, TNotBelonging::class.java,
            TInclusion::class.java, TNonInclusion::class.java, TStrictInclusion::class.java,
            TStrictNonInclusion::class.java)

        // set / relation / sequence operators
        add(OPERATOR, TMaplet::class.java,
            TRec::class.java,
            TDomainRestriction::class.java, TDomainSubtraction::class.java,
            TUnion::class.java, TIntersection::class.java, TSetSubtraction::class.java,
            TRangeRestriction::class.java, TRangeSubtraction::class.java,
            TDirectProduct::class.java,
            TTotalBijection::class.java, TTotalFunction::class.java, TTotalInjection::class.java,
            TTotalRelation::class.java, TTotalSurjection::class.java,
            TTotalSurjectionRelation::class.java, TPartialBijection::class.java, TPartialFunction::class.java,
            TPartialInjection::class.java, TPartialSurjection::class.java, TSetRelation::class.java,
            TSurjectionRelation::class.java,
            TOverwriteRelation::class.java,
            TTilde::class.java,
            TLambda::class.java, TSemicolon::class.java,
            TConcatSequence::class.java,
            TRestrictHeadSequence::class.java, TRestrictTailSequence::class.java,
            TInsertEndSequence::class.java, TInsertStartSequence::class.java)

        // logic
        add(OPERATOR, TConjunction::class.java, TForAny::class.java, TExists::class.java,
            TImplies::class.java, TLogicalOr::class.java, TEquivalence::class.java, TNot::class.java)
        add(KEYWORD, TBfalse::class.java, TTruthPredicate::class.java)

        // arithmetic
        add(OPERATOR, TDoubleEqual::class.java, TEqual::class.java,
            TGreaterEqual::class.java, TLessEqual::class.java,
            TMinus::class.java, TProduct::class.java,
            TMod::class.java, TDivision::class.java, TPowerOf::class.java, TPlus::class.java,
            TInterval::class.java)
        add(NUMBER, TIntegerLiteral::class.java, THexLiteral::class.java, TRealLiteral::class.java)

        add(TYPE, TBool::class.java, TNat::class.java, TNat1::class.java, TNatural::class.java,
            TNatural1::class.java, TStruct::class.java,
            TPow::class.java, TPow1::class.java, TFin::class.java, TFin1::class.java,
            TPerm::class.java, TSeq::class.java, TSeq1::class.java, TIseq::class.java, TIseq1::class.java,
            TInteger::class.java, TInt::class.java, TString::class.java, TReal::class.java, TFloat::class.java)

        add(STRING, TStringLiteral::class.java,
            TMultilineStringStart::class.java, TMultilineStringContent::class.java, TMultilineStringEnd::class.java,
            TMultilineTemplateStart::class.java, TMultilineTemplateContent::class.java,
            TMultilineTemplateEnd::class.java)

        add(COMMENT, TComment::class.java, TCommentBody::class.java, TCommentEnd::class.java,
            TLineComment::class.java, TShebang::class.java, TStar::class.java)

        // B rules DSL, only produced by the lexer when the RulesGrammar is used
        add(KEYWORD, TKwRule::class.java, TKwExpect::class.java, TKwOnSuccess::class.java, TKwUnchecked::class.java,
            TKwCounterexample::class.java, TKwRuleForAll::class.java, TKwFor::class.java,
            TKwComputation::class.java, TKwDefine::class.java, TKwType::class.java, TKwValue::class.java,
            TKwDummyValue::class.java, TKwFunction::class.java, TKwRuleFail::class.java,
            TKwRuleErrorType::class.java, TKwBody::class.java,
            TKwAttributeIdentifier::class.java, TKwPredicateAttribute::class.java)
        add(SPECIAL_IDENTIFIER, TKwPredicateOperator::class.java, TKwExpressionOperator::class.java)

        add(PRAGMA, TPragmaDescription::class.java, TPragmaEnd::class.java, TPragmaFile::class.java,
            TPragmaFreeText::class.java, TPragmaGenerated::class.java, TPragmaIdOrString::class.java,
            TPragmaImportPackage::class.java, TPragmaLabel::class.java, TPragmaPackage::class.java,
            TPragmaSymbolic::class.java)
    }

    private fun styleOf(token: Token): Style? =
        if (token is TIdentifierLiteral && Utils.isProBSpecialDefinitionName(token.text)) {
            // e.g. ANIMATION_FUNCTION, VISB_JSON_FILE, GOAL, ...
            SPECIAL_IDENTIFIER
        } else {
            STYLES[token.javaClass]
        }

    /**
     * Lexes the given text and returns the semantic tokens in the relative LSP encoding
     * (deltaLine, deltaStartChar, length, tokenType, tokenModifiers).
     *
     * Tokens spanning multiple lines (block comments, multiline strings) are split per line,
     * because clients are not required to support multiline tokens.
     * If the lexer fails, all tokens up to the error position are returned.
     * @param text the document to highlight
     * @param rulesMachine whether the document is a B rules machine (.rmch)
     */
    fun compute(text: String, rulesMachine: Boolean = false): List<Int> {
        if (text.isEmpty()) {
            return emptyList()
        }

        val lexer = BLexer(PushbackReader(StringReader(text), minOf(BLexer.PUSHBACK_BUFFER_SIZE, text.length)))
        val parseOptions = ParseOptions()
        parseOptions.isIgnoreCheckingValidCombinations = true
        if (rulesMachine) {
            parseOptions.grammar = RulesGrammar.getInstance()
        }
        lexer.parseOptions = parseOptions

        val lines = if (rulesMachine) text.lines() else emptyList()
        val encoder = Encoder()
        try {
            while (true) {
                val token = lexer.next()
                if (token is EOF || Thread.currentThread().isInterrupted) {
                    break
                }
                val tokenText = if (rulesMachine) rulesTokenText(token, lines) else token.text
                if (tokenText.isNullOrEmpty() || token.line < 1 || token.pos < 1) {
                    continue
                }
                val style = styleOf(token) ?: continue
                encoder.add(token.line - 1, token.pos - 1, tokenText, style)
            }
        } catch (e: LexerException) {
            // keep the highlighting computed so far
        } catch (e: IOException) {
            // cannot happen for a StringReader
        }
        return encoder.data
    }

    /**
     * The RulesGrammar replaces the identifier RULES_MACHINE by a [TMachine] token, which has the fixed text MACHINE.
     * Use the text from the source instead, so that the whole keyword is highlighted.
     */
    private fun rulesTokenText(token: Token, lines: List<String>): String? {
        if (token is TMachine) {
            val line = lines.getOrNull(token.line - 1)
            if (line != null && line.startsWith(RulesGrammar.RULES_MACHINE, token.pos - 1)) {
                return RulesGrammar.RULES_MACHINE
            }
        }
        return token.text
    }

    private class Encoder {
        val data = mutableListOf<Int>()
        private var lastLine = 0
        private var lastChar = 0

        fun add(line: Int, char: Int, text: String, style: Style) {
            val typeIndex = TOKEN_TYPES.indexOf(style.type)
            var modifierBits = 0
            style.modifiers.forEach { modifierBits = modifierBits or (1 shl TOKEN_MODIFIERS.indexOf(it)) }

            var currentLine = line
            var currentChar = char
            for (part in text.split("\r\n", "\n", "\r")) {
                if (part.isNotEmpty()) {
                    val deltaLine = currentLine - lastLine
                    val deltaChar = if (deltaLine == 0) currentChar - lastChar else currentChar
                    data.addAll(listOf(deltaLine, deltaChar, part.length, typeIndex, modifierBits))
                    lastLine = currentLine
                    lastChar = currentChar
                }
                currentLine++
                currentChar = 0
            }
        }
    }
}
