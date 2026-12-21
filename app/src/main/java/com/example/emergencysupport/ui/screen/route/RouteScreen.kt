package com.example.emergencysupport.ui.screen.route

import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.StrokeJoin
import com.example.emergencysupport.data.routing.UkrainianCities
import com.example.emergencysupport.ui.component.Pill
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Directions
import com.example.emergencysupport.ui.component.GlassBorder
import com.example.emergencysupport.ui.component.Layout
import com.example.emergencysupport.ui.component.Pill
import com.example.emergencysupport.ui.component.ScreenHeader
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.emergencysupport.data.routing.GeoPoint
import com.example.emergencysupport.data.routing.RoadGraph
import com.example.emergencysupport.data.routing.RoutingAlgorithm
import com.example.emergencysupport.data.routing.ShelterKind
import com.example.emergencysupport.ui.theme.CardDark
import com.example.emergencysupport.ui.theme.DeepOcean
import com.example.emergencysupport.ui.theme.EmergencyRed
import com.example.emergencysupport.ui.theme.MidnightNavy
import com.example.emergencysupport.ui.theme.RescueBlue
import com.example.emergencysupport.ui.theme.SafeMint
import com.example.emergencysupport.ui.theme.SafetyAmber
import com.example.emergencysupport.ui.viewmodel.RouteUiState
import com.example.emergencysupport.ui.viewmodel.RouteViewModel
import kotlin.math.cos

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RouteScreen(viewModel: RouteViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) readLocation(context, viewModel) else viewModel.locationUnavailable()
    }

    val requestGps: () -> Unit = {
        val perms = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (perms.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) {
            readLocation(context, viewModel)
        } else locationLauncher.launch(perms)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 640.dp
        val header: @Composable () -> Unit = {
            ScreenHeader(
                title = "Маршрут до укриття",
                subtitle = if (state.isDemo) "${state.map.name}: ${state.map.graph.nodeCount} перехресть, ${state.shelters.size} укриттів. " +
                    "Торкніться карти, щоб змінити початок маршруту."
                else "${state.map.name}: реальні вулиці OpenStreetMap, укриттів поруч — ${state.shelters.size}. " +
                    "Торкніться карти, щоб змінити початок.",
                icon = Icons.Default.Directions,
                accent = SafeMint,
                compact = wide && maxHeight < 560.dp,
                modifier = Modifier.padding(top = 16.dp)
            ) { Pill(if (state.isDemo) "демо-район" else "офлайн-карта України", SafeMint) }
        }
        if (wide) {
            // Планшет / альбомна орієнтація: карта ліворуч на всю висоту, керування — праворуч.
            Row(Modifier.fillMaxSize().padding(horizontal = Layout.ScreenPadding), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    header()
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        MapCard(state, viewModel, Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true))
                    }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxHeight().testTag("route_screen"),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item { Spacer(Modifier.height(4.dp)) }
                    routeControls(state, viewModel, requestGps)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = Layout.ScreenPadding)
                    .testTag("route_screen"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { header() }
                item { MapCard(state, viewModel, Modifier.fillMaxWidth().aspectRatio(1f)) }
                routeControls(state, viewModel, requestGps)
            }
        }
    }
}

@Composable
private fun MapCard(state: RouteUiState, viewModel: RouteViewModel, modifier: Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        border = GlassBorder,
        colors = CardDefaults.cardColors(containerColor = DeepOcean)
    ) {
        var zoom by remember(state.map) { mutableFloatStateOf(1f) }
        Box(Modifier.fillMaxSize()) {
            OfflineMapCanvas(state, onTap = viewModel::onMapTap, zoom = zoom, modifier = Modifier.fillMaxSize())
            if (!state.isDemo) {
                Column(
                    Modifier.align(Alignment.TopEnd).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalIconButton(onClick = { zoom = (zoom * 1.6f).coerceAtMost(8f) }, modifier = Modifier.size(40.dp).testTag("map_zoom_in")) {
                        Icon(Icons.Default.Add, contentDescription = "Наблизити")
                    }
                    FilledTonalIconButton(onClick = { zoom = (zoom / 1.6f).coerceAtLeast(0.25f) }, modifier = Modifier.size(40.dp).testTag("map_zoom_out")) {
                        Icon(Icons.Default.Remove, contentDescription = "Віддалити")
                    }
                }
            }
            Pill(state.map.name, if (state.isDemo) SafetyAmber else SafeMint, Modifier.align(Alignment.BottomStart).padding(10.dp).testTag("map_name"))
            if (!state.isDemo) {
                // Умова ліцензії ODbL для даних OpenStreetMap.
                Text(
                    "© OpenStreetMap contributors",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
                )
            }
            if (state.loading) {
                CircularProgressIndicator(Modifier.align(Alignment.Center).size(42.dp), color = SafeMint)
            }
        }
    }
}

@Composable
private fun CityPicker(state: RouteUiState, viewModel: RouteViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.testTag("choose_city")) {
            Icon(Icons.Default.LocationCity, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Обрати місто")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 420.dp)) {
            UkrainianCities.all.sortedBy { it.name }.forEach { city ->
                DropdownMenuItem(text = { Text(city.name) }, onClick = { open = false; viewModel.chooseCity(city) })
            }
            DropdownMenuItem(text = { Text("Демо-район (для дослідження)") }, onClick = { open = false; viewModel.showDemo() })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.routeControls(state: RouteUiState, viewModel: RouteViewModel, requestGps: () -> Unit) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = requestGps, modifier = Modifier.testTag("route_gps")) { Text("Моє місце (GPS)") }
                if (state.ukraineAvailable) CityPicker(state, viewModel)
                OutlinedButton(
                    onClick = { viewModel.setMarkHazardMode(!state.markHazardMode) },
                    modifier = Modifier.testTag("mark_hazard")
                ) { Text(if (state.markHazardMode) "Скасувати" else "Позначити небезпеку") }
                OutlinedButton(onClick = viewModel::clearUserHazards) { Text("Очистити мої зони") }
            }
        }

        state.message?.let { msg ->
            item { Text(msg, color = SafetyAmber, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("route_message")) }
        }

        item {
            Card(shape = RoundedCornerShape(22.dp), border = GlassBorder, colors = CardDefaults.cardColors(containerColor = CardDark)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToggleRow("Безпека важливіша за відстань", state.safetyPriority, viewModel::setSafetyPriority)
                    ToggleRow("Доступно для візка (без сходів)", state.requireAccessible, viewModel::setAccessible, Modifier.testTag("accessible_switch"))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ShelterKind.entries.forEach { kind ->
                            FilterChip(selected = kind in state.kinds, onClick = { viewModel.toggleKind(kind) }, label = { Text(kind.title) })
                        }
                    }
                }
            }
        }

        state.route?.let { route ->
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("route_summary"),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, SafeMint.copy(alpha = 0.5f)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF12302D))
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Рекомендовано: ${state.selected?.shelter?.name}", color = SafeMint, fontWeight = FontWeight.Bold)
                        Text(
                            "Маршрут: ${route.lengthMeters.toInt()} м · ≈${route.walkingMinutes.toInt().coerceAtLeast(1)} хв пішки · " +
                                "макс. ризик ${(route.maxRisk * 100).toInt()}%",
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = viewModel::reportShelterFull) { Text("Укриття переповнене → mesh") }
                            OutlinedButton(onClick = viewModel::shareHazardsToMesh) { Text("Небезпеки → mesh") }
                        }
                    }
                }
            }
        }

        // Технічна частина для магістерського дослідження — схована, щоб не заважати звичайним людям.
        item {
            TextButton(onClick = viewModel::toggleResearchDetails, modifier = Modifier.testTag("research_details_toggle")) {
                Text(if (state.showResearchDetails) "Сховати технічні деталі ▴" else "Для дослідження: алгоритми маршруту ▾",
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            }
        }
        if (state.showResearchDetails) {
            item {
                Card(shape = RoundedCornerShape(22.dp), border = GlassBorder, colors = CardDefaults.cardColors(containerColor = CardDark)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Алгоритм пошуку шляху", color = SafetyAmber, fontWeight = FontWeight.SemiBold)
                        Text("Dijkstra перевіряє всі напрямки; A* спрямовує пошук до укриття; двонаправлений A* шукає одночасно від вас і від укриття — найшвидший. Довжина маршруту в усіх однакова.",
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            RoutingAlgorithm.entries.forEach { a ->
                                FilterChip(selected = a == state.algorithm, onClick = { viewModel.setAlgorithm(a) }, label = { Text(a.title) })
                            }
                        }
                        state.route?.let { route ->
                            Text("Обчислено: ${route.algorithm}, ${route.computeTimeMicros} мкс, розкрито ${route.expandedNodes} вершин",
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        if (state.showResearchDetails && state.comparison.isNotEmpty()) {
            item {
                Card(shape = RoundedCornerShape(22.dp), border = GlassBorder, colors = CardDefaults.cardColors(containerColor = CardDark)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Порівняння алгоритмів для цього маршруту", color = SafetyAmber, fontWeight = FontWeight.SemiBold)
                        state.comparison.forEach {
                            Text("${it.algorithm.title}: ${it.micros} мкс, вершин ${it.expanded}, ${it.lengthMeters.toInt()} м",
                                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        item { Text("Варіанти (найкращі першими)", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold) }
        itemsIndexed(state.options.take(6)) { index, option ->
            Card(
                modifier = Modifier.fillMaxWidth().clickable { viewModel.selectOption(index) }.testTag("shelter_option"),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = if (index == state.selectedIndex) RescueBlue.copy(alpha = 0.25f) else CardDark)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("${index + 1}. ${option.shelter.name}", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                    Text("${option.shelter.kind.title} · ${option.explanation}" + (if (option.shelter.capacityKnown) " · вільно ${option.shelter.freePlaces}" else ""),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, modifier = modifier)
    }
}

/** Проєкція координат на полотно з урахуванням масштабу довготи (cos широти). */
private class Projection(bounds: Pair<GeoPoint, GeoPoint>, private val size: Size, private val pad: Float = 24f) {
    private val minLat: Double
    private val maxLat: Double
    private val minLon: Double
    private val maxLon: Double
    private val lonScale: Double
    private val scale: Double
    private val offsetX: Float
    private val offsetY: Float

    init {
        val (a, b) = bounds
        minLat = a.lat; maxLat = b.lat; minLon = a.lon; maxLon = b.lon
        lonScale = cos(Math.toRadians((minLat + maxLat) / 2))
        val w = ((maxLon - minLon) * lonScale).coerceAtLeast(1e-9)
        val h = (maxLat - minLat).coerceAtLeast(1e-9)
        scale = minOf((size.width - 2 * pad) / w, (size.height - 2 * pad) / h)
        offsetX = ((size.width - w * scale) / 2).toFloat()
        offsetY = ((size.height - h * scale) / 2).toFloat()
    }

    fun toOffset(p: GeoPoint) = Offset(
        offsetX + ((p.lon - minLon) * lonScale * scale).toFloat(),
        size.height - offsetY - ((p.lat - minLat) * scale).toFloat()
    )

    fun toGeo(o: Offset) = GeoPoint(
        minLat + (size.height - offsetY - o.y) / scale,
        minLon + (o.x - offsetX) / scale / lonScale
    )

    fun metersToPx(m: Double) = (m / 111_000.0 * scale).toFloat()
}

/**
 * Яку ділянку показувати. Демо-район — повністю; реальна карта — район навколо старту,
 * маршруту й обраного укриття (мінімум ~700 м), з урахуванням масштабу [zoom].
 */
private fun viewport(state: RouteUiState, zoom: Float): Pair<GeoPoint, GeoPoint> {
    val graph = state.map.graph
    if (state.isDemo) return graph.bounds()
    val pts = buildList {
        add(graph.points[state.startNode])
        state.route?.nodes?.forEach { add(graph.points[it]) }
        state.selected?.shelter?.point?.let { add(it) }
    }
    val cLat = (pts.minOf { it.lat } + pts.maxOf { it.lat }) / 2
    val cLon = (pts.minOf { it.lon } + pts.maxOf { it.lon }) / 2
    val k = cos(Math.toRadians(cLat))
    val spanM = maxOf(
        (pts.maxOf { it.lat } - pts.minOf { it.lat }) * 111_195.0,
        (pts.maxOf { it.lon } - pts.minOf { it.lon }) * 111_195.0 * k,
        700.0
    ) * 1.25 / zoom
    val halfLat = spanM / 2 / 111_195.0
    val halfLon = spanM / 2 / (111_195.0 * k)
    return GeoPoint(cLat - halfLat, cLon - halfLon) to GeoPoint(cLat + halfLat, cLon + halfLon)
}

private fun inside(p: GeoPoint, b: Pair<GeoPoint, GeoPoint>) =
    p.lat in b.first.lat..b.second.lat && p.lon in b.first.lon..b.second.lon

@Composable
private fun OfflineMapCanvas(
    state: RouteUiState,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth().aspectRatio(1f),
    zoom: Float = 1f
) {
    val graph = state.map.graph
    val view = viewport(state, zoom)
    // Розширена рамка — щоб лінії, які перетинають край, теж малювалися.
    val drawBox = remember(view) {
        val dLat = (view.second.lat - view.first.lat) * 0.6
        val dLon = (view.second.lon - view.first.lon) * 0.6
        GeoPoint(view.first.lat - dLat, view.first.lon - dLon) to GeoPoint(view.second.lat + dLat, view.second.lon + dLon)
    }
    val visibleEdges = remember(graph, drawBox) {
        graph.edges.filter { e -> e.from < e.to && (inside(graph.points[e.from], drawBox) || inside(graph.points[e.to], drawBox)) }
    }
    val roadWidth = if (state.isDemo) 4f else 3f
    Canvas(
        modifier = modifier
            .testTag("offline_map")
            .clipToBounds()
            .pointerInput(graph, view) {
                detectTapGestures { offset ->
                    val projection = Projection(view, Size(size.width.toFloat(), size.height.toFloat()))
                    onTap(graph.nearestNode(projection.toGeo(offset)))
                }
            }
    ) {
        val pr = Projection(view, size)
        // Дороги: звичайні, головні (вищий ризик) і сходи — трьома шляхами, щоб малювати швидко.
        val normal = Path(); val major = Path(); val stairs = Path()
        visibleEdges.forEach { e ->
            val target = when { !e.accessible -> stairs; e.baseRisk > 0.2 -> major; else -> normal }
            val a = pr.toOffset(graph.points[e.from]); val b = pr.toOffset(graph.points[e.to])
            target.moveTo(a.x, a.y); target.lineTo(b.x, b.y)
        }
        drawPath(normal, Color(0xFF34466B), style = Stroke(width = roadWidth))
        drawPath(major, Color(0xFF5C6B8A), style = Stroke(width = roadWidth * 1.8f))
        drawPath(stairs, Color(0xFF8D6E63), style = Stroke(width = roadWidth, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))))
        // Небезпечні зони
        state.hazards.forEach { h ->
            val c = pr.toOffset(h.center)
            val r = pr.metersToPx(h.radiusMeters)
            drawCircle(EmergencyRed.copy(alpha = if (h.impassable) 0.35f else 0.18f), r, c)
            drawCircle(EmergencyRed, r, c, style = Stroke(width = 3f))
        }
        // Маршрут
        state.route?.let { route ->
            if (route.nodes.size > 1) {
                val path = Path()
                route.nodes.forEachIndexed { i, n ->
                    val o = pr.toOffset(graph.points[n])
                    if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                }
                drawPath(path, SafeMint, style = Stroke(width = if (state.isDemo) 12f else 9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        // Укриття: колір за заповненістю
        state.shelters.forEach { s ->
            if (!state.isDemo && !inside(s.point, drawBox)) return@forEach
            val o = pr.toOffset(s.point)
            val color = when {
                s.isFull -> EmergencyRed
                s.loadRatio >= 0.8 -> SafetyAmber
                else -> SafeMint
            }
            val half = if (state.isDemo) 14f else 11f
            if (s.kind == ShelterKind.SIMPLE_SHELTER) {
                drawRect(color, topLeft = Offset(o.x - half, o.y - half), size = Size(half * 2, half * 2), style = Stroke(4f))
            } else {
                drawRect(color, topLeft = Offset(o.x - half, o.y - half), size = Size(half * 2, half * 2))
            }
            if (s.id == state.selected?.shelter?.id) {
                drawRect(Color.White, topLeft = Offset(o.x - half - 5, o.y - half - 5), size = Size(half * 2 + 10, half * 2 + 10), style = Stroke(4f))
            }
            if (s.kind != ShelterKind.SHELTER) drawCircle(DeepOcean, 5f, o)
        }
        // Старт
        val start = pr.toOffset(graph.points[state.startNode])
        drawCircle(Color.White, 16f, start)
        drawCircle(RescueBlue, 11f, start)
    }
}

@SuppressLint("MissingPermission")
private fun readLocation(context: Context, viewModel: RouteViewModel) {
    val lm = context.getSystemService(LocationManager::class.java)
    if (lm == null) {
        viewModel.locationUnavailable(); return
    }
    // GPS працює без інтернету. Остання відома позиція може бути застарілою (інше місто),
    // тому спершу просимо свіжу точку з GPS, а стару беремо лише як запасний варіант.
    val lastKnown: Location? = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
        .maxByOrNull { it.time }
    val provider = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        .firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
    if (provider == null) {
        if (lastKnown != null) viewModel.useLocation(lastKnown.latitude, lastKnown.longitude) else viewModel.locationUnavailable()
        return
    }
    viewModel.locatingStarted()
    val cancel = androidx.core.os.CancellationSignal()
    val handler = android.os.Handler(android.os.Looper.getMainLooper())
    var done = false
    val timeout = Runnable {
        if (!done) {
            done = true; cancel.cancel()
            if (lastKnown != null) viewModel.useLocation(lastKnown.latitude, lastKnown.longitude) else viewModel.locationUnavailable()
        }
    }
    handler.postDelayed(timeout, 15_000)
    androidx.core.location.LocationManagerCompat.getCurrentLocation(
        lm, provider, cancel, androidx.core.content.ContextCompat.getMainExecutor(context)
    ) { fresh ->
        if (done) return@getCurrentLocation
        done = true
        handler.removeCallbacks(timeout)
        val loc = fresh ?: lastKnown
        if (loc != null) viewModel.useLocation(loc.latitude, loc.longitude) else viewModel.locationUnavailable()
    }
}
