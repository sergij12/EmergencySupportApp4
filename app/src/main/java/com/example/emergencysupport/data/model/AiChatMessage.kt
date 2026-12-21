package com.example.emergencysupport.data.model

data class AiChatMessage(
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis(),
    /** Режим відповіді: серверна LLM / локальна LLM / офлайн-пошук / відмова. */
    val modeLabel: String? = null,
    /** Результат перевірки відповіді за джерелом. */
    val verificationNote: String? = null,
    val isRefusal: Boolean = false
)
