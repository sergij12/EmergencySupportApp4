package com.example.emergencysupport.data.routing

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val lat: Double, val lon: Double) {
    fun distanceTo(other: GeoPoint): Double = haversineMeters(this, other)
}

private const val EARTH_RADIUS_M = 6_371_000.0

fun haversineMeters(a: GeoPoint, b: GeoPoint): Double {
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
    return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
}

/**
 * Ребро графа доріг. [baseRisk] — статичний ризик ділянки (0..1, напр. відкрита місцевість, міст),
 * [accessible] — придатність для людей на візках / з колясками (немає сходів, підземних переходів).
 */
data class RoadEdge(
    val from: Int,
    val to: Int,
    val lengthMeters: Double,
    val baseRisk: Double = 0.0,
    val accessible: Boolean = true,
    val name: String = ""
)

class RoadGraph private constructor(
    val points: List<GeoPoint>,
    private val adjacency: List<List<RoadEdge>>
) {
    val nodeCount: Int get() = points.size
    val edges: List<RoadEdge> by lazy { adjacency.flatten() }

    fun neighbors(node: Int): List<RoadEdge> = adjacency[node]

    /** Найближча вершина. Для великих (реальних) карт — через просторову сітку, а не перебір усіх вершин. */
    fun nearestNode(point: GeoPoint): Int {
        if (points.size < GRID_THRESHOLD) return points.indices.minBy { haversineMeters(points[it], point) }
        val grid = spatialGrid
        val r0 = grid.row(point.lat)
        val c0 = grid.col(point.lon)
        var best = -1
        var bestD = Double.POSITIVE_INFINITY
        var ring = 0
        var foundAtRing = -1
        // Розширюємо кільця, доки не знайдемо кандидата, і перевіряємо ще одне кільце для точності.
        while (ring <= grid.maxRing && (foundAtRing < 0 || ring <= foundAtRing + 1)) {
            for (r in r0 - ring..r0 + ring) for (c in c0 - ring..c0 + ring) {
                if (maxOf(kotlin.math.abs(r - r0), kotlin.math.abs(c - c0)) != ring) continue
                grid.cell(r, c)?.forEach { i ->
                    val d = haversineMeters(points[i], point)
                    if (d < bestD) { bestD = d; best = i }
                }
            }
            if (best >= 0 && foundAtRing < 0) foundAtRing = ring
            ring++
        }
        return if (best >= 0) best else points.indices.minBy { haversineMeters(points[it], point) }
    }

    private val spatialGrid: SpatialGrid by lazy { SpatialGrid(points) }

    private class SpatialGrid(points: List<GeoPoint>) {
        private val minLat = points.minOf { it.lat }
        private val minLon = points.minOf { it.lon }
        private val cells = HashMap<Long, MutableList<Int>>()
        val maxRing: Int

        init {
            points.forEachIndexed { i, p -> cells.getOrPut(key(row(p.lat), col(p.lon))) { mutableListOf() } += i }
            maxRing = maxOf(row(points.maxOf { it.lat }), col(points.maxOf { it.lon })) + 1
        }

        fun row(lat: Double) = ((lat - minLat) / CELL_DEG).toInt()
        fun col(lon: Double) = ((lon - minLon) / CELL_DEG).toInt()
        fun cell(r: Int, c: Int): List<Int>? = cells[key(r, c)]
        private fun key(r: Int, c: Int) = (r.toLong() shl 32) or (c.toLong() and 0xFFFFFFFFL)
    }

    private companion object {
        const val GRID_THRESHOLD = 2_000
        const val CELL_DEG = 0.002 // ≈ 220 × 145 м
    }

    fun bounds(): Pair<GeoPoint, GeoPoint> = GeoPoint(points.minOf { it.lat }, points.minOf { it.lon }) to
        GeoPoint(points.maxOf { it.lat }, points.maxOf { it.lon })

    fun contains(point: GeoPoint, marginMeters: Double = 300.0): Boolean {
        val (min, max) = bounds()
        val marginDeg = marginMeters / 111_000.0
        return point.lat in (min.lat - marginDeg)..(max.lat + marginDeg) &&
            point.lon in (min.lon - marginDeg * 1.6)..(max.lon + marginDeg * 1.6)
    }

    class Builder {
        private val points = mutableListOf<GeoPoint>()
        private val adjacency = mutableListOf<MutableList<RoadEdge>>()

        fun addNode(point: GeoPoint): Int {
            points += point
            adjacency.add(mutableListOf())
            return points.lastIndex
        }

        /** Пішохідна дорога двостороння. */
        fun addRoad(
            a: Int, b: Int, baseRisk: Double = 0.0, accessible: Boolean = true, name: String = "",
            lengthMeters: Double? = null, clampToStraightLine: Boolean = false
        ) {
            require(a in points.indices && b in points.indices && a != b) { "Некоректне ребро $a-$b" }
            val straight = haversineMeters(points[a], points[b])
            // Для реальних карт довжина округлена до метра — не даємо їй стати меншою за пряму (інакше A* хибить).
            val length = if (clampToStraightLine) maxOf(lengthMeters ?: straight, straight) else lengthMeters ?: straight
            require(length >= haversineMeters(points[a], points[b]) - 1e-6) { "Довжина ребра не може бути меншою за пряму відстань" }
            adjacency[a] += RoadEdge(a, b, length, baseRisk, accessible, name)
            adjacency[b] += RoadEdge(b, a, length, baseRisk, accessible, name)
        }

        fun build() = RoadGraph(points.toList(), adjacency.map { it.toList() })
    }
}

/** Небезпечна зона (місце влучання, пожежа, перекрита вулиця). */
data class HazardZone(
    val id: String,
    val center: GeoPoint,
    val radiusMeters: Double,
    /** 0..1 — наскільки небезпечно; 1 і [impassable] = прохід заборонено. */
    val severity: Double,
    val impassable: Boolean = false,
    val description: String = ""
)

/**
 * Динамічна вага ребра: довжина × (1 + α · ризик). Ребро недоступне, якщо його перекрито,
 * воно проходить через непрохідну зону або не підходить людині на візку.
 */
data class CostModel(
    val riskWeight: Double = 4.0,
    val hazards: List<HazardZone> = emptyList(),
    val blockedEdges: Set<Pair<Int, Int>> = emptySet(),
    val requireAccessible: Boolean = false
) {
    fun risk(graph: RoadGraph, edge: RoadEdge): Double {
        if (hazards.isEmpty()) return edge.baseRisk
        val a = graph.points[edge.from]
        val b = graph.points[edge.to]
        val samples = listOf(a, midpoint(a, b), b)
        var risk = edge.baseRisk
        for (h in hazards) {
            val d = samples.minOf { haversineMeters(it, h.center) }
            // Ризик спадає лінійно до нуля на відстані 2R від центру.
            val influence = when {
                d <= h.radiusMeters -> 1.0
                d <= 2 * h.radiusMeters -> 1.0 - (d - h.radiusMeters) / h.radiusMeters
                else -> 0.0
            }
            risk = maxOf(risk, h.severity * influence)
        }
        return risk.coerceIn(0.0, 1.0)
    }

    fun isPassable(graph: RoadGraph, edge: RoadEdge): Boolean {
        if (requireAccessible && !edge.accessible) return false
        if ((edge.from to edge.to) in blockedEdges || (edge.to to edge.from) in blockedEdges) return false
        val a = graph.points[edge.from]
        val b = graph.points[edge.to]
        val samples = listOf(a, midpoint(a, b), b)
        return hazards.none { h -> h.impassable && samples.any { haversineMeters(it, h.center) <= h.radiusMeters } }
    }

    /** Вартість ребра (∞, якщо непрохідне). Завжди ≥ довжини, тож евристика A* лишається допустимою. */
    fun cost(graph: RoadGraph, edge: RoadEdge): Double =
        if (!isPassable(graph, edge)) Double.POSITIVE_INFINITY
        else edge.lengthMeters * (1.0 + riskWeight * risk(graph, edge))

    /**
     * Якщо людина вже всередині непрохідної зони, їй треба дозволити вийти:
     * така зона стає прохідною, але з максимальним ризиком (маршрут шукатиме найкоротший вихід).
     */
    fun relaxedFor(point: GeoPoint): CostModel {
        val inside = hazards.filter { it.impassable && haversineMeters(point, it.center) <= it.radiusMeters }
        if (inside.isEmpty()) return this
        return copy(hazards = hazards.map { if (it in inside) it.copy(impassable = false, severity = 1.0) else it })
    }

    private fun midpoint(a: GeoPoint, b: GeoPoint) = GeoPoint((a.lat + b.lat) / 2, (a.lon + b.lon) / 2)
}
