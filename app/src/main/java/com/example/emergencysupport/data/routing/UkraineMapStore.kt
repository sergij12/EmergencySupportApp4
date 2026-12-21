package com.example.emergencysupport.data.routing

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.floor

/**
 * Офлайн-карта всієї України, вбудована в застосунок (файл `assets/maps/ukraine.graph`,
 * готується скриптом `tools/build_ukraine_map.py` з даних OpenStreetMap).
 *
 * Файл розбитий на клітинки ≈5 км, тому телефон читає не всю Україну, а лише район навколо
 * користувача ([loadArea]) — це швидко і не потребує багато пам'яті. Формат описано в скрипті.
 */
class UkraineMapStore(buffer: ByteBuffer) {

    private val buf: ByteBuffer = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)

    val cellDeg: Double
    val minLat: Double
    val minLon: Double
    val rows: Int
    val cols: Int
    val nodeCount: Int
    val edgeCount: Int
    val shelterCount: Int

    private val cellsOffset: Int
    private val nodesOffset: Int
    private val edgesOffset: Int
    private val sheltersOffset: Int

    init {
        val magic = ByteArray(4).also { buf.position(0); buf.get(it) }
        require(String(magic, Charsets.US_ASCII) == "UAGR") { "Це не файл офлайн-карти" }
        val version = buf.getInt(4)
        require(version == 1) { "Непідтримувана версія карти: $version" }
        cellDeg = buf.getInt(8) / 1e6
        minLat = buf.getInt(12) / 1e6
        minLon = buf.getInt(16) / 1e6
        rows = buf.getInt(20)
        cols = buf.getInt(24)
        nodeCount = buf.getInt(28)
        edgeCount = buf.getInt(32)
        shelterCount = buf.getInt(36)
        cellsOffset = 40
        nodesOffset = cellsOffset + rows * cols * CELL_RECORD
        edgesOffset = nodesOffset + nodeCount * NODE_RECORD
        sheltersOffset = edgesOffset + edgeCount * EDGE_RECORD
    }

    val maxLat: Double get() = minLat + rows * cellDeg
    val maxLon: Double get() = minLon + cols * cellDeg

    /** Чи є в карті дороги поблизу точки (тобто чи це територія України з даними). */
    fun covers(point: GeoPoint, radiusMeters: Double = 1500.0): Boolean {
        if (point.lat !in minLat..maxLat || point.lon !in minLon..maxLon) return false
        return cellsAround(point, radiusMeters).any { cellInt(it, 1) > 0 }
    }

    /**
     * Завантажує дороги й укриття в радіусі [radiusMeters] навколо [center].
     * Повертає null, якщо поруч немає доріг (точка поза Україною або в безлюдній місцевості).
     */
    fun loadArea(center: GeoPoint, radiusMeters: Double = DEFAULT_RADIUS_M, name: String = "Офлайн-карта України"): OfflineMap? {
        val cells = cellsAround(center, radiusMeters)
        val latDeg = radiusMeters / 111_195.0
        val lonDeg = radiusMeters / (111_195.0 * cos(Math.toRadians(center.lat)).coerceAtLeast(0.2))
        val minLatE6 = ((center.lat - latDeg) * 1e6).toInt()
        val maxLatE6 = ((center.lat + latDeg) * 1e6).toInt()
        val minLonE6 = ((center.lon - lonDeg) * 1e6).toInt()
        val maxLonE6 = ((center.lon + lonDeg) * 1e6).toInt()

        val builder = RoadGraph.Builder()
        val local = HashMap<Int, Int>()
        for (cell in cells) {
            val start = cellInt(cell, 0)
            val count = cellInt(cell, 1)
            for (g in start until start + count) {
                val base = nodesOffset + g * NODE_RECORD
                val lat = buf.getInt(base)
                val lon = buf.getInt(base + 4)
                if (lat in minLatE6..maxLatE6 && lon in minLonE6..maxLonE6) {
                    local[g] = builder.addNode(GeoPoint(lat / 1e6, lon / 1e6))
                }
            }
        }
        if (local.size < 2) return null

        var edges = 0
        for (cell in cells) {
            val start = cellInt(cell, 2)
            val count = cellInt(cell, 3)
            for (i in start until start + count) {
                val base = edgesOffset + i * EDGE_RECORD
                val a = local[buf.getInt(base)] ?: continue
                val b = local[buf.getInt(base + 4)] ?: continue
                if (a == b) continue
                val meters = (buf.getShort(base + 8).toInt() and 0xFFFF).toDouble()
                val flags = buf.get(base + 10).toInt() and 0xFF
                builder.addRoad(
                    a, b,
                    baseRisk = when ((flags shr 1) and 3) { 2 -> 0.3; 1 -> 0.15; else -> 0.0 },
                    accessible = flags and 1 == 1,
                    lengthMeters = meters,
                    clampToStraightLine = true
                )
                edges++
            }
        }
        if (edges == 0) return null

        val shelters = mutableListOf<Shelter>()
        for (cell in cells) {
            var pos = shelterPosition(cell) ?: continue
            repeat(cellInt(cell, 5)) {
                val lat = buf.getInt(pos)
                val lon = buf.getInt(pos + 4)
                val capacity = buf.getInt(pos + 8)
                val kind = buf.get(pos + 12).toInt()
                val wheelchair = buf.get(pos + 13).toInt() == 1
                val nameLen = buf.getShort(pos + 14).toInt() and 0xFFFF
                val bytes = ByteArray(nameLen)
                for (k in 0 until nameLen) bytes[k] = buf.get(pos + 16 + k)
                if (lat in minLatE6..maxLatE6 && lon in minLonE6..maxLonE6) {
                    shelters += Shelter(
                        id = "osm-$lat-$lon",
                        name = String(bytes, Charsets.UTF_8),
                        point = GeoPoint(lat / 1e6, lon / 1e6),
                        capacity = if (capacity > 0) capacity else UNKNOWN_CAPACITY,
                        occupancy = 0,
                        wheelchairAccessible = wheelchair,
                        kind = when (kind) {
                            1 -> ShelterKind.INVINCIBILITY_POINT
                            2 -> ShelterKind.EVACUATION_POINT
                            3 -> ShelterKind.SIMPLE_SHELTER
                            else -> ShelterKind.SHELTER
                        },
                        capacityKnown = capacity > 0
                    )
                }
                pos += 16 + nameLen
            }
        }
        return OfflineMap(name, builder.build(), shelters)
    }

    private fun cellInt(cell: Int, field: Int): Int = buf.getInt(cellsOffset + cell * CELL_RECORD + field * 4)

    /** Записи укриттів мають змінну довжину, тому позицію клітинки шукаємо від індексу першого укриття. */
    private fun shelterPosition(cell: Int): Int? {
        if (cellInt(cell, 5) == 0) return null
        val first = cellInt(cell, 4)
        ensureShelterIndex()
        return shelterIndex!![first]
    }

    private var shelterIndex: IntArray? = null

    @Synchronized
    private fun ensureShelterIndex() {
        if (shelterIndex != null) return
        val idx = IntArray(shelterCount)
        var pos = sheltersOffset
        for (i in 0 until shelterCount) {
            idx[i] = pos
            pos += 16 + (buf.getShort(pos + 14).toInt() and 0xFFFF)
        }
        shelterIndex = idx
    }

    private fun cellsAround(center: GeoPoint, radiusMeters: Double): List<Int> {
        val latDeg = radiusMeters / 111_195.0
        val lonDeg = radiusMeters / (111_195.0 * cos(Math.toRadians(center.lat)).coerceAtLeast(0.2))
        val r0 = floor((center.lat - latDeg - minLat) / cellDeg).toInt().coerceIn(0, rows - 1)
        val r1 = floor((center.lat + latDeg - minLat) / cellDeg).toInt().coerceIn(0, rows - 1)
        val c0 = floor((center.lon - lonDeg - minLon) / cellDeg).toInt().coerceIn(0, cols - 1)
        val c1 = floor((center.lon + lonDeg - minLon) / cellDeg).toInt().coerceIn(0, cols - 1)
        val result = ArrayList<Int>()
        for (r in r0..r1) for (c in c0..c1) result += r * cols + c
        return result
    }

    companion object {
        const val ASSET_PATH = "maps/ukraine.graph"
        const val DEFAULT_RADIUS_M = 3500.0
        const val UNKNOWN_CAPACITY = 1000
        private const val CELL_RECORD = 24
        private const val NODE_RECORD = 8
        private const val EDGE_RECORD = 11
    }
}

/** Обласні центри — щоб прокласти маршрут без GPS, обравши місто вручну. */
object UkrainianCities {
    data class City(val name: String, val point: GeoPoint)

    val all = listOf(
        City("Київ", GeoPoint(50.4501, 30.5234)),
        City("Вінниця", GeoPoint(49.2331, 28.4682)),
        City("Луцьк", GeoPoint(50.7472, 25.3254)),
        City("Дніпро", GeoPoint(48.4647, 35.0462)),
        City("Донецьк", GeoPoint(48.0159, 37.8028)),
        City("Житомир", GeoPoint(50.2547, 28.6587)),
        City("Ужгород", GeoPoint(48.6208, 22.2879)),
        City("Запоріжжя", GeoPoint(47.8388, 35.1396)),
        City("Івано-Франківськ", GeoPoint(48.9226, 24.7111)),
        City("Кропивницький", GeoPoint(48.5079, 32.2623)),
        City("Луганськ", GeoPoint(48.5740, 39.3078)),
        City("Львів", GeoPoint(49.8397, 24.0297)),
        City("Миколаїв", GeoPoint(46.9750, 31.9946)),
        City("Одеса", GeoPoint(46.4825, 30.7233)),
        City("Полтава", GeoPoint(49.5883, 34.5514)),
        City("Рівне", GeoPoint(50.6199, 26.2516)),
        City("Суми", GeoPoint(50.9077, 34.7981)),
        City("Тернопіль", GeoPoint(49.5535, 25.5948)),
        City("Харків", GeoPoint(49.9935, 36.2304)),
        City("Херсон", GeoPoint(46.6354, 32.6169)),
        City("Хмельницький", GeoPoint(49.4229, 26.9871)),
        City("Черкаси", GeoPoint(49.4444, 32.0598)),
        City("Чернівці", GeoPoint(48.2921, 25.9358)),
        City("Чернігів", GeoPoint(51.4982, 31.2893)),
        City("Сімферополь", GeoPoint(44.9521, 34.1024))
    )

    fun nearest(point: GeoPoint): City = all.minBy { haversineMeters(it.point, point) }
}
