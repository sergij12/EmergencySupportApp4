package com.example.emergencysupport.data.rag

/** Будь-яка мовна модель: серверна (Gemini API) або мала локальна (MediaPipe / Gemma). */
interface LlmClient {
    val name: String
    val isOnDevice: Boolean
    /** Чи можна використати модель саме зараз (є мережа / завантажено файл моделі). */
    fun isAvailable(): Boolean
    suspend fun generate(prompt: String): String
}

enum class AnswerMode(val title: String) {
    ONLINE_LLM("Серверна LLM + перевірка за джерелом"),
    ON_DEVICE_LLM("Локальна LLM на телефоні + перевірка"),
    OFFLINE_EXTRACTIVE("Офлайн: цитата з інструкції"),
    REFUSED("Немає підтвердженої відповіді")
}

data class RagAnswer(
    val text: String,
    val mode: AnswerMode,
    val sources: List<String>,
    val confidence: Double,
    val retrieved: List<ScoredChunk>,
    val verificationNote: String?,
    val latencyMs: Long
)

class EmergencyRagAssistant(
    documents: List<InstructionDocument> = EmergencyKnowledgeBase.documents,
    strategy: ChunkingStrategy = ChunkingStrategy.BY_SECTION,
    mode: RetrievalMode = RetrievalMode.HYBRID,
    private val llms: List<LlmClient> = emptyList(),
    private val topK: Int = 4,
    private val clock: () -> Long = System::currentTimeMillis
) {
    val chunks: List<KnowledgeChunk> = Chunker.chunk(documents, strategy)
    private val retriever: Retriever = buildRetriever(chunks, mode)

    fun retrieve(query: String, k: Int = topK): List<ScoredChunk> = retriever.search(query, k)

    suspend fun answer(question: String): RagAnswer {
        val started = clock()
        val retrieved = retriever.search(question, topK)
        val confidence = AnswerGuard.assessRetrieval(question, retrieved, chunks)

        if (!confidence.canAnswer) {
            return RagAnswer(
                text = refusalText(),
                mode = AnswerMode.REFUSED,
                sources = emptyList(),
                confidence = confidence.score,
                retrieved = retrieved,
                verificationNote = "Пошук не знайшов інструкції, що відповідає запитанню (покриття ${(confidence.coverage * 100).toInt()}%).",
                latencyMs = clock() - started
            )
        }

        val context = contextFor(retrieved, question)
        val notes = mutableListOf<String>()

        for (llm in llms) {
            if (!llm.isAvailable()) continue
            val generated = runCatching { llm.generate(buildPrompt(question, context)) }
            val text = generated.getOrNull()?.trim()
            if (text == null) {
                notes += "${llm.name}: помилка (${generated.exceptionOrNull()?.message ?: "невідомо"})"
                continue
            }
            if (text.contains(NO_ANSWER_MARKER)) {
                notes += "${llm.name}: модель повідомила, що в джерелах немає відповіді"
                continue
            }
            val check = AnswerGuard.checkGroundedness(text, context)
            if (check.isGrounded) {
                return RagAnswer(
                    text = withSafetyHeader(text, context) + "\n\n" + sourcesBlock(context),
                    mode = if (llm.isOnDevice) AnswerMode.ON_DEVICE_LLM else AnswerMode.ONLINE_LLM,
                    sources = context.map { it.source.citation() + ", розділ «${it.heading}»" }.distinct(),
                    confidence = confidence.score,
                    retrieved = retrieved,
                    verificationNote = "Перевірено: ${(check.groundedRatio * 100).toInt()}% тверджень підтверджено джерелом.",
                    latencyMs = clock() - started
                )
            }
            notes += "${llm.name}: відповідь відхилено перевіркою " +
                "(підтверджено ${(check.groundedRatio * 100).toInt()}%" +
                (if (check.unsupportedNumbers.isNotEmpty()) ", вигадані числа: ${check.unsupportedNumbers.joinToString()}" else "") + ")"
        }

        val extractive = extractiveAnswer(question, retrieved)
        return RagAnswer(
            text = extractive,
            mode = AnswerMode.OFFLINE_EXTRACTIVE,
            sources = context.map { it.source.citation() + ", розділ «${it.heading}»" }.distinct(),
            confidence = confidence.score,
            retrieved = retrieved,
            verificationNote = notes.joinToString("; ").ifBlank { null },
            latencyMs = clock() - started
        )
    }

    /** Фрагменти основного документа (і близького другого), що передаються моделі як контекст. */
    fun contextFor(retrieved: List<ScoredChunk>, question: String? = null): List<KnowledgeChunk> {
        val top = retrieved.firstOrNull() ?: return emptyList()
        val primaryDoc = top.chunk.documentId
        val primary = chunks.filter { it.documentId == primaryDoc }
        val queryConcepts = question?.let { Synonyms.concepts(it).toSet() - GENERIC_CONCEPTS }.orEmpty()
        val primaryConcepts = Synonyms.concepts(primary.joinToString(" ") { it.indexText }).toSet()
        // Другий документ додаємо, лише якщо він покриває ІНШИЙ аспект запиту (концепт, якого немає в основному).
        val secondary = retrieved.drop(1)
            .firstOrNull { candidate ->
                candidate.chunk.documentId != primaryDoc && candidate.score >= top.score * 0.85 &&
                    (queryConcepts - primaryConcepts).any { it in Synonyms.concepts(candidate.chunk.indexText) }
            }
            ?.chunk
        return (primary + listOfNotNull(secondary)).distinctBy { it.id }
    }

    fun extractiveAnswer(question: String, retrieved: List<ScoredChunk>): String {
        val context = contextFor(retrieved, question)
        val top = retrieved.first().chunk
        val primary = context.filter { it.documentId == top.documentId }
        val queryTerms = UkrainianText.indexTerms(question).toSet()

        // Беремо речення основного документа у порядку документа, віддаючи перевагу релевантним.
        val sentences = primary.flatMap { chunk -> Chunker.splitSentences(chunk.text).map { chunk to it } }
        val scored = sentences.mapIndexed { index, (chunk, sentence) ->
            val terms = UkrainianText.indexTerms(chunk.heading + " " + sentence).toSet()
            val overlap = terms.intersect(queryTerms).size
            Triple(index, sentence, overlap + if (chunk.id == top.id) 1 else 0)
        }
        val selected = scored.sortedWith(compareByDescending<Triple<Int, String, Int>> { it.third }.thenBy { it.first })
            .take(MAX_SENTENCES)
            .sortedBy { it.first }
            .map { it.second }

        val body = buildString {
            append("📘 ").append(top.documentTitle).append("\n")
            selected.forEach { append("• ").append(it).append("\n") }
            val secondary = context.firstOrNull { it.documentId != top.documentId }
            if (secondary != null) append("Див. також: ").append(secondary.documentTitle).append("\n")
        }.trimEnd()
        return withSafetyHeader(body, context) + "\n\n" + sourcesBlock(context)
    }

    fun buildPrompt(question: String, context: List<KnowledgeChunk>): String = buildString {
        appendLine("Ти — помічник з дій у надзвичайних ситуаціях. Відповідай українською, коротко (до 6 речень).")
        appendLine("Використовуй ЛИШЕ факти з фрагментів офіційних інструкцій нижче. Не додавай нічого від себе.")
        appendLine("Після кожного твердження вказуй номер фрагмента у квадратних дужках, наприклад [1].")
        appendLine("Якщо у фрагментах немає відповіді, напиши лише: $NO_ANSWER_MARKER")
        appendLine()
        context.forEachIndexed { i, chunk ->
            appendLine("[${i + 1}] ${chunk.source.organization}: ${chunk.documentTitle} — ${chunk.heading}. ${chunk.text}")
        }
        appendLine()
        append("Запитання: ").append(question.trim())
    }

    private fun withSafetyHeader(text: String, context: List<KnowledgeChunk>): String =
        if (context.any { it.lifeThreatening }) "⚠️ Якщо є загроза життю — дзвоніть 112 (або 101 / 103 / 104).\n\n$text" else text

    private fun sourcesBlock(context: List<KnowledgeChunk>): String {
        val lines = context.map { "${it.source.organization}: «${it.documentTitle}», розділ «${it.heading}» — ${it.source.url}" }.distinct()
        return "Джерело:\n" + lines.joinToString("\n") { "— $it" }
    }

    private fun refusalText(): String =
        "Я не знайшов в офіційних інструкціях відповіді на це запитання, тому не відповідатиму навмання.\n\n" +
            "Якщо ситуація загрожує життю чи здоров'ю — зверніться до екстрених служб:\n" +
            EmergencyKnowledgeBase.EMERGENCY_CONTACTS +
            "\n\nСпробуйте описати ситуацію інакше, наприклад: «пахне газом», «дитина обпеклась», «тривога, я в метро»."

    companion object {
        const val NO_ANSWER_MARKER = "НЕМАЄ_ВІДПОВІДІ"
        const val MAX_SENTENCES = 5
        private val GENERIC_CONCEPTS = setOf("#дитина", "#номери", "#вода")
    }
}
