package com.example.emergencysupport.data.rag

/** Офіційне джерело інструкції (ДСНС, МОЗ тощо). */
data class InstructionSource(
    val organization: String,
    val title: String,
    val url: String
) {
    fun citation(): String = "$organization — $title ($url)"
}

data class InstructionSection(
    val heading: String,
    val text: String
)

data class InstructionDocument(
    val id: String,
    val title: String,
    val source: InstructionSource,
    val sections: List<InstructionSection>,
    /** Чи є ситуація потенційно загрозливою для життя (тоді завжди показуємо номери служб). */
    val lifeThreatening: Boolean = false
) {
    val fullText: String get() = sections.joinToString("\n") { "${it.heading}. ${it.text}" }
}

/** Фрагмент документа, з яким працює пошук. */
data class KnowledgeChunk(
    val id: String,
    val documentId: String,
    val documentTitle: String,
    val heading: String,
    val text: String,
    val source: InstructionSource,
    val lifeThreatening: Boolean
) {
    /** Текст для індексації: заголовок документа + розділ + зміст. */
    val indexText: String get() = "$documentTitle. $heading. $text"
}
