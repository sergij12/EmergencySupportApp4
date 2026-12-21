package com.example.emergencysupport.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.emergencysupport.EmergencySupportApp

class MainViewModelFactory(
    private val app: EmergencySupportApp
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return when {
            modelClass.isAssignableFrom(MainViewModel::class.java) -> MainViewModel(
                repository = app.repository,
                settingsRepository = app.settingsRepository,
                ragAssistant = app.ragAssistant
            )
            modelClass.isAssignableFrom(MeshViewModel::class.java) -> MeshViewModel(app.meshRepository)
            modelClass.isAssignableFrom(RouteViewModel::class.java) ->
                RouteViewModel(app.offlineMap, app.meshRepository, app.settingsRepository, app.ukraineMap)
            modelClass.isAssignableFrom(ResearchViewModel::class.java) -> ResearchViewModel(app.offlineMap)
            else -> throw IllegalArgumentException("Unknown ViewModel class ${modelClass.name}")
        } as T
    }
}
