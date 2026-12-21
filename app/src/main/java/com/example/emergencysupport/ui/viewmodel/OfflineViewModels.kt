package com.example.emergencysupport.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.emergencysupport.data.mesh.MeshMessageType
import com.example.emergencysupport.data.mesh.MeshMessageView
import com.example.emergencysupport.data.mesh.MeshRepository
import com.example.emergencysupport.data.mesh.MeshUiState
import com.example.emergencysupport.data.repository.SettingsRepository
import com.example.emergencysupport.data.research.ResearchRunner
import com.example.emergencysupport.data.research.ResearchSection
import com.example.emergencysupport.data.routing.CostModel
import com.example.emergencysupport.data.routing.GeoPoint
import com.example.emergencysupport.data.routing.HazardZone
import com.example.emergencysupport.data.routing.OfflineMap
import com.example.emergencysupport.data.routing.PathFinders
import com.example.emergencysupport.data.routing.Route
import com.example.emergencysupport.data.routing.RoutingAlgorithm
import com.example.emergencysupport.data.routing.Shelter
import com.example.emergencysupport.data.routing.ShelterKind
import com.example.emergencysupport.data.routing.ShelterOption
import com.example.emergencysupport.data.routing.ShelterSelector
import com.example.emergencysupport.data.routing.UkraineMapStore
import com.example.emergencysupport.data.routing.UkrainianCities
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------- Mesh

class MeshViewModel(private val mesh: MeshRepository) : ViewModel() {
    val state: StateFlow<MeshUiState> = mesh.state
    val messages: StateFlow<List<MeshMessageView>> = mesh.messages

    private val _info = MutableStateFlow<String?>(null)
    val info: StateFlow<String?> = _info.asStateFlow()

    fun start() = mesh.start()
    fun stop() = mesh.stop()

    fun send(type: MeshMessageType, text: String, asDemoAuthority: Boolean = false) {
        val clean = text.trim().ifBlank { defaultText(type) }
        mesh.send(type, clean, asDemoAuthority = asDemoAuthority)
        _info.value = "Повідомлення «${type.title}» збережено і буде передано телефонам поруч."
    }

    fun dismissInfo() { _info.value = null }

    private fun defaultText(type: MeshMessageType) = when (type) {
        MeshMessageType.SOS -> "SOS! Потрібна негайна допомога."
        MeshMessageType.HELP_NEEDED -> "Потрібна допомога."
        MeshMessageType.OFFICIAL_ALERT -> "Офіційне сповіщення: перейдіть до найближчого укриття."
        MeshMessageType.SHELTER_STATUS -> "Стан укриття оновлено."
        MeshMessageType.ROAD_STATUS -> "Дорога перекрита."
        MeshMessageType.INFO -> "Інформаційне повідомлення."
    }
}

// ---------------------------------------------------------------- Маршрути

data class AlgorithmComparison(val algorithm: RoutingAlgorithm, val micros: Long, val expanded: Int, val lengthMeters: Double)

data class RouteUiState(
    val map: OfflineMap,
    val startNode: Int,
    val shelters: List<Shelter>,
    val hazards: List<HazardZone>,
    val requireAccessible: Boolean = false,
    val safetyPriority: Boolean = true,
    val algorithm: RoutingAlgorithm = RoutingAlgorithm.BIDIRECTIONAL_A_STAR,
    val kinds: Set<ShelterKind> = ShelterKind.entries.toSet(),
    val options: List<ShelterOption> = emptyList(),
    val selectedIndex: Int = 0,
    val route: Route? = null,
    val comparison: List<AlgorithmComparison> = emptyList(),
    val markHazardMode: Boolean = false,
    val message: String? = null,
    val loading: Boolean = false,
    val ukraineAvailable: Boolean = false,
    val showResearchDetails: Boolean = false
) {
    val isDemo: Boolean get() = map.name.startsWith("Демо")
    val selected: ShelterOption? get() = options.getOrNull(selectedIndex)
}

class RouteViewModel(
    private val demoMap: OfflineMap,
    private val mesh: MeshRepository,
    private val settings: SettingsRepository,
    /** Офлайн-карта всієї України; null — якщо файл карти відсутній (тоді працює демо-район). */
    private val ukraine: UkraineMapStore? = null
) : ViewModel() {

    private val userHazards = mutableListOf<HazardZone>()
    private var meshHazards: List<HazardZone> = emptyList()
    private var meshOccupancy: Map<String, Int> = emptyMap()
    private val map: OfflineMap get() = _state.value.map

    private val _state = MutableStateFlow(
        RouteUiState(
            map = demoMap,
            startNode = defaultStart(demoMap),
            shelters = demoMap.shelters,
            hazards = demoMap.defaultHazards,
            ukraineAvailable = ukraine != null,
            message = if (ukraine != null) "Зараз показано демо-район. Натисніть «Моє місце (GPS)» або оберіть місто — карта України працює без інтернету." else null
        )
    )
    val state: StateFlow<RouteUiState> = _state.asStateFlow()

    init {
        recompute()
        // Дані з mesh-мережі: заповненість укриттів і перекриті дороги впливають на маршрут.
        viewModelScope.launch {
            mesh.messages.collect { views ->
                val latest = views.map { it.message }
                meshOccupancy = latest.filter { it.type == MeshMessageType.SHELTER_STATUS && it.shelterId != null && it.shelterOccupancyPercent != null }
                    .sortedBy { it.createdAt }
                    .associate { it.shelterId!! to it.shelterOccupancyPercent!! }
                meshHazards = latest.filter { it.type == MeshMessageType.ROAD_STATUS && it.latitude != null && it.longitude != null }
                    .map { HazardZone("mesh-${it.id.take(8)}", GeoPoint(it.latitude!!, it.longitude!!), 70.0, 1.0, true, "З mesh: ${it.text}") }
                recompute()
            }
        }
        // Остання відома позиція: одразу відкриваємо карту свого району (без інтернету).
        viewModelScope.launch {
            val loc = settings.lastKnownLocation.first()
            if (loc != null) {
                val p = GeoPoint(loc.first, loc.second)
                when {
                    ukraine != null && withContext(Dispatchers.IO) { ukraine.covers(p) } ->
                        loadArea(p, areaLabel(p))
                    ukraine == null && demoMap.graph.contains(p) -> { _state.update { it.copy(startNode = demoMap.graph.nearestNode(p)) }; recompute() }
                }
            }
        }
    }

    private fun defaultStart(m: OfflineMap): Int = m.graph.nearestNode(
        m.graph.bounds().let { (a, b) -> GeoPoint(a.lat + (b.lat - a.lat) * 0.68, a.lon + (b.lon - a.lon) * 0.38) }
    )

    /** Завантажити з офлайн-карти України район навколо точки і почати маршрут з неї. */
    fun loadArea(point: GeoPoint, label: String) {
        val store = ukraine ?: return
        _state.update { it.copy(loading = true, message = "Відкриваю офлайн-карту: $label…") }
        viewModelScope.launch {
            val area = withContext(Dispatchers.IO) { runCatching { store.loadArea(point, name = label) }.getOrNull() }
            if (area == null) {
                _state.update { it.copy(loading = false, message = "Поруч із цією точкою в карті немає доріг. Оберіть інше місто.") }
                return@launch
            }
            userHazards.clear()
            val start = area.graph.nearestNode(point)
            val shelterCount = area.shelters.size
            _state.update {
                it.copy(
                    map = area, startNode = start, shelters = area.shelters, hazards = emptyList(),
                    options = emptyList(), route = null, comparison = emptyList(), selectedIndex = 0,
                    loading = false, markHazardMode = false,
                    message = if (shelterCount == 0) "$label: у радіусі ${(UkraineMapStore.DEFAULT_RADIUS_M / 1000).toInt()} км укриттів у даних OpenStreetMap не знайдено."
                    else "$label: знайдено укриттів і пунктів — $shelterCount. Маршрут рахується без інтернету."
                )
            }
            recompute()
        }
    }

    fun chooseCity(city: UkrainianCities.City) = loadArea(city.point, city.name)

    /** «Біля: Київ» — якщо поруч обласний центр, інакше просто «Ваш район». */
    private fun areaLabel(p: GeoPoint): String {
        val city = UkrainianCities.nearest(p)
        return if (com.example.emergencysupport.data.routing.haversineMeters(city.point, p) < 40_000) "Біля: ${city.name}" else "Ваш район"
    }

    fun showDemo() {
        userHazards.clear()
        _state.update {
            it.copy(map = demoMap, startNode = defaultStart(demoMap), shelters = demoMap.shelters, hazards = demoMap.defaultHazards,
                options = emptyList(), route = null, message = "Демо-район для дослідження алгоритмів.")
        }
        recompute()
    }

    fun onMapTap(node: Int) {
        if (_state.value.markHazardMode) {
            val p = map.graph.points[node]
            userHazards += HazardZone("user-${userHazards.size}", p, 80.0, 1.0, impassable = true, description = "Позначено вами")
            _state.update { it.copy(markHazardMode = false, message = "Небезпечну зону додано. Можна поділитися нею через mesh.") }
        } else {
            _state.update { it.copy(startNode = node, message = null) }
        }
        recompute()
    }

    fun setMarkHazardMode(enabled: Boolean) = _state.update {
        it.copy(markHazardMode = enabled, message = if (enabled) "Торкніться карти там, де небезпека / завал." else null)
    }

    fun clearUserHazards() { userHazards.clear(); recompute() }
    fun setAccessible(v: Boolean) { _state.update { it.copy(requireAccessible = v) }; recompute() }
    fun setSafetyPriority(v: Boolean) { _state.update { it.copy(safetyPriority = v) }; recompute() }
    fun toggleResearchDetails() = _state.update { it.copy(showResearchDetails = !it.showResearchDetails) }
    fun setAlgorithm(a: RoutingAlgorithm) { _state.update { it.copy(algorithm = a) }; recompute() }
    fun toggleKind(kind: ShelterKind) {
        _state.update {
            val kinds = if (kind in it.kinds && it.kinds.size > 1) it.kinds - kind else it.kinds + kind
            it.copy(kinds = kinds)
        }
        recompute()
    }

    fun selectOption(index: Int) { _state.update { it.copy(selectedIndex = index) }; recompute(keepSelection = true) }

    fun useLocation(lat: Double, lon: Double) {
        viewModelScope.launch { settings.saveLastKnownLocation(lat, lon) }
        val p = GeoPoint(lat, lon)
        val current = map
        // Якщо ми вже на карті цього району і точка не біля краю — просто переносимо старт.
        if (current !== demoMap && current.graph.contains(p, marginMeters = -800.0)) {
            _state.update { it.copy(startNode = current.graph.nearestNode(p), message = "Початок маршруту — ваша геолокація.") }
            recompute()
            return
        }
        // Демо-район лишається лише тоді, коли реальної карти немає.
        if (current === demoMap && ukraine == null && demoMap.graph.contains(p)) {
            _state.update { it.copy(startNode = demoMap.graph.nearestNode(p), message = "Початок маршруту — ваша геолокація.") }
            recompute()
            return
        }
        val store = ukraine
        if (store != null) {
            viewModelScope.launch {
                if (withContext(Dispatchers.IO) { store.covers(p) }) loadArea(p, areaLabel(p))
                else _state.update { it.copy(message = "Ваше місце поза межами офлайн-карти України. Оберіть місто вручну.") }
            }
        } else {
            _state.update {
                it.copy(message = "Ваше місце поза межами завантаженої карти «${current.name}». Оберіть точку на карті вручну.")
            }
        }
    }

    fun locatingStarted() = _state.update { it.copy(message = "Визначаю місце за GPS (інтернет не потрібен)…") }

    fun locationUnavailable() = _state.update { it.copy(message = "Геолокація недоступна. Оберіть місто зі списку або торкніться карти.") }

    /** Поділитися станом обраного укриття через mesh-мережу. */
    fun reportShelterFull() {
        val shelter = _state.value.selected?.shelter ?: return
        mesh.send(MeshMessageType.SHELTER_STATUS, "${shelter.name} переповнене", shelter.point.lat, shelter.point.lon, shelter.id, 100)
        _state.update { it.copy(message = "Повідомлення «${shelter.name} переповнене» передається в mesh.") }
    }

    fun shareHazardsToMesh() {
        if (userHazards.isEmpty()) {
            _state.update { it.copy(message = "Спочатку позначте небезпечну зону на карті.") }
            return
        }
        userHazards.forEach { mesh.send(MeshMessageType.ROAD_STATUS, "Небезпека / дорогу перекрито", it.center.lat, it.center.lon) }
        _state.update { it.copy(message = "Небезпечні зони (${userHazards.size}) передано в mesh.") }
    }

    private fun recompute(keepSelection: Boolean = false) {
        val s = _state.value
        val map = s.map
        val shelters = map.shelters.map { shelter ->
            meshOccupancy[shelter.id]?.let { pct -> shelter.copy(occupancy = shelter.capacity * pct / 100) } ?: shelter
        }
        val hazards = map.defaultHazards + meshHazards + userHazards
        val cost = CostModel(
            riskWeight = if (s.safetyPriority) 4.0 else 0.5,
            hazards = hazards,
            requireAccessible = s.requireAccessible
        )
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                val options = ShelterSelector.rank(map.graph, s.startNode, shelters, cost, kinds = s.kinds)
                val index = if (keepSelection) s.selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0)) else 0
                val target = options.getOrNull(index)?.let { map.graph.nearestNode(it.shelter.point) }
                val effectiveCost = cost.relaxedFor(map.graph.points[s.startNode])
                val comparison = if (target == null) emptyList() else RoutingAlgorithm.entries.mapNotNull { a ->
                    PathFinders.find(a, map.graph, s.startNode, target, effectiveCost)?.let {
                        AlgorithmComparison(a, it.computeTimeMicros, it.expandedNodes, it.lengthMeters)
                    }
                }
                val route = target?.let { PathFinders.find(s.algorithm, map.graph, s.startNode, it, effectiveCost) }
                Triple(options, index, route) to comparison
            }
            // Карту могли змінити, поки рахували — тоді результат уже не актуальний.
            if (_state.value.map !== map) return@launch
            val (triple, comparison) = result
            val (options, index, route) = triple
            _state.update {
                it.copy(
                    shelters = shelters,
                    hazards = hazards,
                    options = options,
                    selectedIndex = index,
                    route = route,
                    comparison = comparison,
                    message = if (options.isEmpty() && !it.loading) {
                        if (shelters.isEmpty()) it.message ?: "На цій ділянці карти немає укриттів." else "Немає доступного укриття за обраними умовами."
                    } else it.message
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Дослідження

class ResearchViewModel(private val map: OfflineMap) : ViewModel() {
    private val _sections = MutableStateFlow<List<ResearchSection>>(emptyList())
    val sections: StateFlow<List<ResearchSection>> = _sections.asStateFlow()
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    fun run() {
        if (_running.value) return
        _running.value = true
        viewModelScope.launch {
            val started = System.currentTimeMillis()
            val result = withContext(Dispatchers.Default) { ResearchRunner.runAll(map) }
            _sections.value = result + ResearchSection(
                "Службове",
                listOf("Усі експерименти виконано на телефоні без інтернету за ${System.currentTimeMillis() - started} мс.")
            )
            _running.value = false
        }
    }
}
