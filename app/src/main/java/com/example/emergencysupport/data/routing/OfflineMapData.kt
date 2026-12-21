package com.example.emergencysupport.data.routing

import org.w3c.dom.Element
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.random.Random

/** Граф доріг разом з укриттями — те, що зберігається на телефоні для офлайн-роботи. */
data class OfflineMap(
    val name: String,
    val graph: RoadGraph,
    val shelters: List<Shelter>,
    val defaultHazards: List<HazardZone> = emptyList()
)

/**
 * Вбудований демо-район (сітка кварталів ~110 м), щоб маршрути працювали одразу після встановлення.
 * Для реального міста — імпорт OSM-файлу через [OsmGraphParser].
 */
object DemoCityMap {
    const val ROWS = 14
    const val COLS = 14
    private const val BASE_LAT = 50.4400
    private const val BASE_LON = 30.5000
    private const val STEP_LAT = 0.00099   // ≈110 м
    private const val STEP_LON = 0.00155   // ≈110 м на цій широті

    fun node(row: Int, col: Int) = row * COLS + col

    fun pointAt(row: Int, col: Int) = GeoPoint(BASE_LAT + row * STEP_LAT, BASE_LON + col * STEP_LON)

    fun build(): OfflineMap {
        val b = RoadGraph.Builder()
        for (r in 0 until ROWS) for (c in 0 until COLS) b.addNode(pointAt(r, c))
        val rnd = Random(7)
        for (r in 0 until ROWS) for (c in 0 until COLS) {
            // Горизонтальні вулиці; рядок 7 — широкий відкритий проспект (вищий базовий ризик).
            if (c + 1 < COLS) {
                val avenue = r == 7
                b.addRoad(node(r, c), node(r, c + 1), baseRisk = if (avenue) 0.3 else 0.0,
                    name = if (avenue) "Проспект Центральний" else "Вулиця ${r + 1}")
            }
            // Вертикальні вулиці з «парками» (пропущені квартали) і сходами (недоступно для візків).
            if (r + 1 < ROWS) {
                val park = c in 4..5 && r in 2..4
                if (!park) {
                    val stairs = (c == 9 && r in 3..5) || (c == 2 && r == 10)
                    b.addRoad(node(r, c), node(r + 1, c), accessible = !stairs,
                        name = if (stairs) "Сходи / підземний перехід" else "Провулок ${c + 1}",
                        lengthMeters = null)
                }
            }
            // Кілька діагональних стежок для різноманітності.
            if (r + 1 < ROWS && c + 1 < COLS && rnd.nextDouble() < 0.06) {
                b.addRoad(node(r, c), node(r + 1, c + 1), name = "Стежка")
            }
        }
        val graph = b.build()

        val shelters = listOf(
            Shelter("S1", "Укриття №1 (школа)", pointAt(2, 2), capacity = 120, occupancy = 30),
            Shelter("S2", "Укриття №2 (паркінг ТЦ)", pointAt(3, 11), capacity = 300, occupancy = 280),
            Shelter("S3", "Укриття №3 (підвал адмінбудівлі)", pointAt(8, 4), capacity = 80, occupancy = 10, wheelchairAccessible = false),
            Shelter("S4", "Станція метро «Демо»", pointAt(7, 8), capacity = 800, occupancy = 350),
            Shelter("S5", "Укриття №5 (бібліотека)", pointAt(12, 2), capacity = 60, occupancy = 60),
            Shelter("S6", "Укриття №6 (поліклініка)", pointAt(11, 11), capacity = 150, occupancy = 40),
            Shelter("P1", "Пункт незламності (ЦНАП)", pointAt(5, 6), capacity = 100, occupancy = 20, kind = ShelterKind.INVINCIBILITY_POINT),
            Shelter("E1", "Пункт евакуації (вокзал)", pointAt(13, 7), capacity = 500, occupancy = 120, kind = ShelterKind.EVACUATION_POINT)
        )
        val hazards = listOf(
            HazardZone("H1", pointAt(6, 6), 130.0, severity = 1.0, impassable = true, description = "Місце влучання — прохід заборонено"),
            HazardZone("H2", pointAt(10, 9), 120.0, severity = 0.6, description = "Пожежа поруч — задимлення")
        )
        return OfflineMap("Демо-район (офлайн)", graph, shelters, hazards)
    }
}

/**
 * Імпорт OpenStreetMap (.osm XML), завантаженого заздалегідь для своєї області
 * (наприклад, експорт з openstreetmap.org / Overpass). Будує пішохідний граф доріг
 * і знаходить укриття (amenity=shelter, building=bunker, emergency=*shelter*).
 */
object OsmGraphParser {

    private val walkableHighways = setOf(
        "footway", "pedestrian", "path", "steps", "living_street", "residential", "service",
        "unclassified", "tertiary", "secondary", "primary", "track", "cycleway", "crossing", "corridor"
    )

    fun parse(input: InputStream, name: String = "OSM"): OfflineMap {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(input)
        val nodes = HashMap<Long, GeoPoint>()
        val nodeTags = HashMap<Long, Map<String, String>>()
        val nodeList = doc.getElementsByTagName("node")
        for (i in 0 until nodeList.length) {
            val e = nodeList.item(i) as Element
            val id = e.getAttribute("id").toLong()
            nodes[id] = GeoPoint(e.getAttribute("lat").toDouble(), e.getAttribute("lon").toDouble())
            val tags = tagsOf(e)
            if (tags.isNotEmpty()) nodeTags[id] = tags
        }

        val builder = RoadGraph.Builder()
        val index = HashMap<Long, Int>()
        fun idx(osmId: Long): Int? {
            val p = nodes[osmId] ?: return null
            return index.getOrPut(osmId) { builder.addNode(p) }
        }

        val shelters = mutableListOf<Shelter>()
        val wayList = doc.getElementsByTagName("way")
        for (i in 0 until wayList.length) {
            val e = wayList.item(i) as Element
            val tags = tagsOf(e)
            val refs = (0 until e.getElementsByTagName("nd").length).map {
                (e.getElementsByTagName("nd").item(it) as Element).getAttribute("ref").toLong()
            }
            if (isShelter(tags) && refs.isNotEmpty()) {
                val pts = refs.mapNotNull { nodes[it] }
                if (pts.isNotEmpty()) {
                    shelters += shelterFrom("w" + e.getAttribute("id"), tags,
                        GeoPoint(pts.map { it.lat }.average(), pts.map { it.lon }.average()))
                }
            }
            val highway = tags["highway"] ?: continue
            if (highway !in walkableHighways || tags["foot"] == "no" || tags["access"] == "private") continue
            val accessible = highway != "steps" && tags["wheelchair"] != "no"
            val risk = when (highway) {
                "primary", "secondary" -> 0.2
                else -> 0.0
            }
            for ((a, b) in refs.zipWithNext()) {
                val ia = idx(a) ?: continue
                val ib = idx(b) ?: continue
                if (ia != ib) builder.addRoad(ia, ib, baseRisk = risk, accessible = accessible, name = tags["name"].orEmpty())
            }
        }
        nodeTags.forEach { (id, tags) ->
            if (isShelter(tags)) shelters += shelterFrom("n$id", tags, nodes.getValue(id))
        }
        return OfflineMap(name, builder.build(), shelters)
    }

    private fun isShelter(tags: Map<String, String>) =
        tags["amenity"] == "shelter" || tags["building"] == "bunker" ||
            tags["emergency"]?.contains("shelter") == true || tags["shelter_type"] == "bomb_shelter" ||
            tags["military"] == "bunker"

    private fun shelterFrom(id: String, tags: Map<String, String>, point: GeoPoint) = Shelter(
        id = id,
        name = tags["name"] ?: "Укриття $id",
        point = point,
        capacity = tags["capacity"]?.toIntOrNull() ?: 50,
        occupancy = 0,
        wheelchairAccessible = tags["wheelchair"] != "no"
    )

    private fun tagsOf(e: Element): Map<String, String> {
        val list = e.getElementsByTagName("tag")
        return (0 until list.length).associate {
            val t = list.item(it) as Element
            t.getAttribute("k") to t.getAttribute("v")
        }
    }
}
