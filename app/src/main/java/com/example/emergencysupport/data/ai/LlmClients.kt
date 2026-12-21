package com.example.emergencysupport.data.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.emergencysupport.data.rag.LlmClient
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** Серверна велика модель (Gemini API). Доступна лише за наявності інтернету і ключа. */
class GeminiLlmClient(
    private val assistant: GeminiEmergencyAssistant,
    private val hasApiKey: Boolean,
    private val isOnline: () -> Boolean
) : LlmClient {
    override val name = "Gemini (сервер)"
    override val isOnDevice = false
    override fun isAvailable() = hasApiKey && isOnline()
    override suspend fun generate(prompt: String): String = assistant.generateText(prompt).getOrThrow()
}

/**
 * Мала модель на телефоні через MediaPipe LLM Inference API (наприклад Gemma 2B / Gemma 3 1B у форматі .task).
 * Модель не входить в APK (сотні МБ): покладіть файл у
 *   Android/data/com.example.emergencysupport/files/llm/model.task
 * (через USB або `adb push`). Якщо файлу немає — асистент працює в режимі пошуку по інструкціях.
 */
class MediaPipeLocalLlm(private val context: Context) : LlmClient {
    override val name = "Gemma (на телефоні)"
    override val isOnDevice = true

    private var engine: LlmInference? = null

    val modelFile: File get() = File(context.getExternalFilesDir(null), "llm/model.task")

    override fun isAvailable(): Boolean = modelFile.exists() && modelFile.length() > 1_000_000

    private val lock = Mutex()

    override suspend fun generate(prompt: String): String = lock.withLock {
        val llm = engine ?: LlmInference.createFromOptions(
            context,
            LlmInference.LlmInferenceOptions.builder()
                .setModelPath(modelFile.absolutePath)
                .setMaxTokens(768)
                .build()
        ).also { engine = it }
        llm.generateResponse(prompt)
    }
}

object NetworkStatus {
    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
