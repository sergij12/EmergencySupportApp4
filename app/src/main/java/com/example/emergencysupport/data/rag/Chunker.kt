package com.example.emergencysupport.data.rag

/** Способи поділу інструкцій на фрагменти — один з об'єктів дослідження. */
enum class ChunkingStrategy(val title: String) {
    /** Фіксована кількість слів з перекриттям. */
    FIXED_SIZE("За розміром"),
    /** Один логічний розділ документа = один фрагмент. */
    BY_SECTION("За розділами"),
    /** Ковзне вікно з N речень у межах розділу (наближення до поділу «за змістом»). */
    SENTENCE_WINDOW("За реченнями")
}

object Chunker {

    private val sentenceSplit = Regex("(?<=[.!?])\\s+")

    fun splitSentences(text: String): List<String> =
        text.split(sentenceSplit).map { it.trim() }.filter { it.isNotEmpty() }

    fun chunk(
        documents: List<InstructionDocument>,
        strategy: ChunkingStrategy,
        fixedSizeWords: Int = 40,
        overlapWords: Int = 10,
        sentencesPerWindow: Int = 2
    ): List<KnowledgeChunk> = documents.flatMap { doc ->
        when (strategy) {
            ChunkingStrategy.BY_SECTION -> doc.sections.mapIndexed { i, s ->
                chunkOf(doc, "${doc.id}#s$i", s.heading, s.text)
            }

            ChunkingStrategy.FIXED_SIZE -> {
                require(fixedSizeWords > overlapWords && overlapWords >= 0) { "Некоректні параметри фіксованого розміру" }
                val words = doc.sections.joinToString(" ") { it.text }.split(Regex("\\s+")).filter { it.isNotBlank() }
                val step = fixedSizeWords - overlapWords
                val result = mutableListOf<KnowledgeChunk>()
                var start = 0
                var index = 0
                while (start < words.size) {
                    val end = minOf(words.size, start + fixedSizeWords)
                    result += chunkOf(doc, "${doc.id}#f$index", doc.title, words.subList(start, end).joinToString(" "))
                    index++
                    if (end == words.size) break
                    start += step
                }
                result
            }

            ChunkingStrategy.SENTENCE_WINDOW -> {
                require(sentencesPerWindow >= 1)
                doc.sections.flatMapIndexed { si, section ->
                    val sentences = splitSentences(section.text)
                    if (sentences.size <= sentencesPerWindow) {
                        listOf(chunkOf(doc, "${doc.id}#s${si}w0", section.heading, section.text))
                    } else {
                        (0..sentences.size - sentencesPerWindow).map { w ->
                            chunkOf(
                                doc,
                                "${doc.id}#s${si}w$w",
                                section.heading,
                                sentences.subList(w, w + sentencesPerWindow).joinToString(" ")
                            )
                        }
                    }
                }
            }
        }
    }

    private fun chunkOf(doc: InstructionDocument, id: String, heading: String, text: String) = KnowledgeChunk(
        id = id,
        documentId = doc.id,
        documentTitle = doc.title,
        heading = heading,
        text = text,
        source = doc.source,
        lifeThreatening = doc.lifeThreatening
    )
}
