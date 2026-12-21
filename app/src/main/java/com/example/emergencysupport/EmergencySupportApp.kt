package com.example.emergencysupport

import android.app.Application
import com.example.emergencysupport.data.ai.GeminiEmergencyAssistant
import com.example.emergencysupport.data.ai.GeminiLlmClient
import com.example.emergencysupport.data.ai.MediaPipeLocalLlm
import com.example.emergencysupport.data.ai.NetworkStatus
import com.example.emergencysupport.data.local.AppDatabase
import com.example.emergencysupport.data.mesh.MeshRepository
import com.example.emergencysupport.data.mesh.NearbyMeshTransport
import com.example.emergencysupport.data.rag.EmergencyRagAssistant
import com.example.emergencysupport.data.repository.EmergencyRepository
import com.example.emergencysupport.data.repository.SettingsRepository
import com.example.emergencysupport.data.routing.DemoCityMap
import com.example.emergencysupport.data.routing.OfflineMap
import com.example.emergencysupport.data.routing.OsmGraphParser
import java.io.File

class EmergencySupportApp : Application() {
    lateinit var database: AppDatabase
    lateinit var repository: EmergencyRepository
    lateinit var settingsRepository: SettingsRepository
    lateinit var meshRepository: MeshRepository
    lateinit var ragAssistant: EmergencyRagAssistant
    lateinit var localLlm: MediaPipeLocalLlm

    /** Офлайн-карта: власний OSM-файл області (якщо покладено) або вбудований демо-район. */
    val offlineMap: OfflineMap by lazy { loadOfflineMap() }

    /**
     * Офлайн-карта всієї України з assets. Файл зберігається в APK без стиснення, тому
     * відкривається через memory-map: у пам'ять потрапляє лише район, який читаємо.
     */
    val ukraineMap: com.example.emergencysupport.data.routing.UkraineMapStore? by lazy {
        runCatching {
            assets.openFd(com.example.emergencysupport.data.routing.UkraineMapStore.ASSET_PATH).use { fd ->
                java.io.FileInputStream(fd.fileDescriptor).channel.use { ch ->
                    com.example.emergencysupport.data.routing.UkraineMapStore(
                        ch.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length)
                    )
                }
            }
        }.onFailure { android.util.Log.w("EmergencySupport", "Карту України не відкрито", it) }.getOrNull()
    }

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getDatabase(this)
        repository = EmergencyRepository(
            resourceDao = database.resourceDao(),
            planDao = database.emergencyPlanDao(),
            checklistItemDao = database.checklistItemDao(),
            customEmergencyDao = database.customEmergencyDao()
        )
        settingsRepository = SettingsRepository(this)

        meshRepository = MeshRepository(
            storageDir = File(filesDir, "mesh"),
            displayName = "Вузол",
            batteryProvider = { MeshRepository.batteryLevel(this) },
            transportFactory = { listener -> NearbyMeshTransport(this, "ES-mesh", listener) }
        )

        localLlm = MediaPipeLocalLlm(this)
        val gemini = GeminiLlmClient(
            assistant = GeminiEmergencyAssistant(BuildConfig.GEMINI_API_KEY, BuildConfig.GEMINI_MODEL),
            hasApiKey = BuildConfig.GEMINI_API_KEY.isNotBlank(),
            isOnline = { NetworkStatus.isOnline(this) }
        )
        // Порядок: серверна модель (якщо є інтернет) -> мала модель на телефоні -> офлайн-цитата з інструкції.
        ragAssistant = EmergencyRagAssistant(llms = listOf(gemini, localLlm))
    }

    private fun loadOfflineMap(): OfflineMap {
        val osm = File(getExternalFilesDir(null), "maps/region.osm")
        if (osm.exists()) {
            runCatching {
                val parsed = osm.inputStream().use { OsmGraphParser.parse(it, "Моя область (OSM)") }
                if (parsed.graph.nodeCount > 1 && parsed.shelters.isNotEmpty()) return parsed
            }
        }
        return DemoCityMap.build()
    }
}
