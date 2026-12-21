package com.example.emergencysupport.data.rag

/**
 * Перевірка відповіді (захист від «вигадування»):
 *  1) чи достатньо впевнено знайдено інструкцію, щоб взагалі відповідати;
 *  2) чи кожне твердження відповіді LLM підтверджене текстом знайдених фрагментів;
 *  3) чи всі числа у відповіді є в джерелі (крім номерів екстрених служб).
 */
object AnswerGuard {

    val emergencyNumbers = setOf("101", "102", "103", "104", "112")

    /** Слова-зв'язки, які LLM вживає вільно і які не несуть фактів. */
    private val fillerStems: Set<String> = listOf(
        "важливо", "необхідно", "негайно", "обов'язково", "спокійно", "намагайтеся", "рекомендується",
        "варто", "потрібно", "слід", "також", "крім", "того", "першу", "чергу", "ситуації", "випадку",
        "разі", "вам", "вас", "ваш", "ваша", "ваші", "своє", "людину", "людина", "людей", "можете", "дійте",
        "згідно", "інструкції", "джерела", "джерело", "дснс", "моз", "україни", "фрагмент"
    ).map(UkrainianText::stem).toSet()

    data class Confidence(
        val score: Double,
        val coverage: Double,
        val conceptMatch: Boolean,
        val canAnswer: Boolean
    )

    fun assessRetrieval(query: String, retrieved: List<ScoredChunk>, allChunks: List<KnowledgeChunk>): Confidence {
        val queryTerms = UkrainianText.indexTerms(query).distinct()
        val top = retrieved.firstOrNull() ?: return Confidence(0.0, 0.0, false, false)
        if (queryTerms.isEmpty()) return Confidence(0.0, 0.0, false, false)

        val documentText = allChunks.filter { it.documentId == top.chunk.documentId }
            .joinToString(" ") { it.indexText }
        val docTerms = UkrainianText.indexTerms(documentText).toSet()
        val covered = queryTerms.count { term -> docTerms.any { it == term || (term.length >= 4 && it.startsWith(term.take(4))) } }
        val coverage = covered.toDouble() / queryTerms.size
        val queryConcepts = queryTerms.filter { it.startsWith("#") }
        val conceptMatch = queryConcepts.any { it in docTerms }

        val canAnswer = coverage >= 0.4 || (conceptMatch && coverage >= 0.2)
        val score = (0.7 * coverage + if (conceptMatch) 0.3 else 0.0).coerceIn(0.0, 1.0)
        return Confidence(score, coverage, conceptMatch, canAnswer)
    }

    data class Groundedness(
        val groundedRatio: Double,
        val unsupportedSentences: List<String>,
        val unsupportedNumbers: List<String>,
        val isGrounded: Boolean
    )

    fun checkGroundedness(answer: String, context: List<KnowledgeChunk>, minRatio: Double = 0.75): Groundedness {
        val contextText = context.joinToString(" ") { it.indexText }
        val contextStems = UkrainianText.contentStems(contextText).toSet()
        val contextNumbers = Regex("\\d+").findAll(contextText).map { it.value }.toSet()

        val cleaned = answer.replace(Regex("\\[\\d+]"), " ")
        val unsupportedNumbers = Regex("\\d+").findAll(cleaned).map { it.value }
            .filter { it !in contextNumbers && it !in emergencyNumbers }
            .distinct().toList()

        val sentences = Chunker.splitSentences(cleaned.replace("\n", " "))
        var checked = 0
        var grounded = 0
        val unsupported = mutableListOf<String>()
        for (sentence in sentences) {
            val stems = UkrainianText.contentStems(sentence).filter { it !in fillerStems && !it.all(Char::isDigit) }
            if (stems.size < 3) continue
            checked++
            val supported = stems.count { stem ->
                stem in contextStems || (stem.length >= 4 && contextStems.any { it.startsWith(stem.take(4)) })
            }
            if (supported.toDouble() / stems.size >= 0.6) grounded++ else unsupported += sentence
        }
        val ratio = if (checked == 0) 0.0 else grounded.toDouble() / checked
        return Groundedness(
            groundedRatio = ratio,
            unsupportedSentences = unsupported,
            unsupportedNumbers = unsupportedNumbers,
            isGrounded = checked > 0 && ratio >= minRatio && unsupportedNumbers.isEmpty()
        )
    }
}
