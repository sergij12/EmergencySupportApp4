package com.example.emergencysupport.routing

import com.example.emergencysupport.data.routing.CostModel
import com.example.emergencysupport.data.routing.GeoPoint
import com.example.emergencysupport.data.routing.PathFinders
import com.example.emergencysupport.data.routing.RoutingAlgorithm
import com.example.emergencysupport.data.routing.ShelterKind
import com.example.emergencysupport.data.routing.ShelterSelector
import com.example.emergencysupport.data.routing.UkraineMapStore
import com.example.emergencysupport.data.routing.UkrainianCities
import com.example.emergencysupport.data.routing.haversineMeters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Читання офлайн-карти України. Тест сам будує маленький файл у тому ж форматі,
 * що й tools/build_ukraine_map.py: сітка 2×2 клітинки по 0.05°, ланцюжок вулиць і два укриття.
 */
class UkraineMapStoreTest {

    private data class N(val lat: Double, val lon: Double)
    private data class E(val a: Int, val b: Int, val flags: Int)
    private data class S(val lat: Double, val lon: Double, val cap: Int, val kind: Int, val wheel: Int, val name: String)

    private val cell = 0.05
    private val minLat = 49.20
    private val minLon = 28.40
    private val rows = 2
    private val cols = 2

    // Вулиця вздовж широти 49.23: вузли кожні ~0.003° (≈220 м) через межу клітинок 28.45.
    private val nodes = (0 until 12).map { N(49.23, 28.43 + it * 0.003) }
    private val edges = (0 until 11).map { E(it, it + 1, if (it == 5) 0 else 1) } // ребро 5 — сходи
    private val shelters = listOf(
        S(49.2302, 28.4600, 0, 0, 1, "Укриття, вул. Соборна 1"),
        S(49.2301, 28.4390, 150, 1, 0, "Пункт незламності")
    )

    private fun cellOf(lat: Double, lon: Double) =
        ((lat - minLat) / cell).toInt() * cols + ((lon - minLon) / cell).toInt()

    private fun buildFile(): ByteBuffer {
        val nodeOrder = nodes.indices.sortedWith(compareBy({ cellOf(nodes[it].lat, nodes[it].lon) }, { nodes[it].lon }))
        val newId = IntArray(nodes.size).also { arr -> nodeOrder.forEachIndexed { i, old -> arr[old] = i } }
        val sortedNodes = nodeOrder.map { nodes[it] }
        val es = edges.map { E(newId[it.a], newId[it.b], it.flags) }
            .sortedBy { cellOf(sortedNodes[it.a].lat, sortedNodes[it.a].lon) }
        val ss = shelters.sortedBy { cellOf(it.lat, it.lon) }

        val shelterBytes = ss.sumOf { 16 + it.name.toByteArray().size }
        val buf = ByteBuffer.allocate(40 + rows * cols * 24 + sortedNodes.size * 8 + es.size * 11 + shelterBytes)
            .order(ByteOrder.LITTLE_ENDIAN)
        buf.put("UAGR".toByteArray())
        buf.putInt(1); buf.putInt((cell * 1e6).toInt()); buf.putInt((minLat * 1e6).toInt()); buf.putInt((minLon * 1e6).toInt())
        buf.putInt(rows); buf.putInt(cols); buf.putInt(sortedNodes.size); buf.putInt(es.size); buf.putInt(ss.size)
        for (c in 0 until rows * cols) {
            val nIdx = sortedNodes.indices.filter { cellOf(sortedNodes[it].lat, sortedNodes[it].lon) == c }
            val eIdx = es.indices.filter { cellOf(sortedNodes[es[it].a].lat, sortedNodes[es[it].a].lon) == c }
            val sIdx = ss.indices.filter { cellOf(ss[it].lat, ss[it].lon) == c }
            buf.putInt(nIdx.firstOrNull() ?: 0); buf.putInt(nIdx.size)
            buf.putInt(eIdx.firstOrNull() ?: 0); buf.putInt(eIdx.size)
            buf.putInt(sIdx.firstOrNull() ?: 0); buf.putInt(sIdx.size)
        }
        sortedNodes.forEach { buf.putInt(Math.round(it.lat * 1e6).toInt()); buf.putInt(Math.round(it.lon * 1e6).toInt()) }
        es.forEach {
            val m = haversineMeters(GeoPoint(sortedNodes[it.a].lat, sortedNodes[it.a].lon), GeoPoint(sortedNodes[it.b].lat, sortedNodes[it.b].lon))
            buf.putInt(it.a); buf.putInt(it.b); buf.putShort(Math.ceil(m).toInt().toShort()); buf.put(it.flags.toByte())
        }
        ss.forEach {
            val nb = it.name.toByteArray()
            buf.putInt(Math.round(it.lat * 1e6).toInt()); buf.putInt(Math.round(it.lon * 1e6).toInt()); buf.putInt(it.cap)
            buf.put(it.kind.toByte()); buf.put(it.wheel.toByte()); buf.putShort(nb.size.toShort()); buf.put(nb)
        }
        buf.flip()
        return buf
    }

    private val store = UkraineMapStore(buildFile())

    @Test
    fun headerIsRead() {
        assertEquals(12, store.nodeCount)
        assertEquals(11, store.edgeCount)
        assertEquals(2, store.shelterCount)
        assertEquals(2, store.rows)
    }

    @Test
    fun coversOnlyPlacesWithRoads() {
        assertTrue(store.covers(GeoPoint(49.231, 28.45)))
        assertFalse(store.covers(GeoPoint(50.45, 30.52)))   // поза сіткою
        assertFalse(store.covers(GeoPoint(49.29, 28.49)))   // у сітці, але доріг немає
    }

    @Test
    fun loadsAreaAcrossCellBorderAndRoutes() {
        val map = store.loadArea(GeoPoint(49.23, 28.45), radiusMeters = 2500.0, name = "Тест")
        assertNotNull(map)
        map!!
        assertEquals(12, map.graph.nodeCount)
        assertEquals(22, map.graph.edges.size) // 11 доріг × 2 напрямки
        val start = map.graph.nearestNode(GeoPoint(49.23, 28.43))
        val end = map.graph.nearestNode(GeoPoint(49.23, 28.463))
        val route = PathFinders.find(RoutingAlgorithm.BIDIRECTIONAL_A_STAR, map.graph, start, end, CostModel())
        assertNotNull(route)
        // Довжина маршруту відповідає реальній відстані (≈ 11 × 218 м), а не «по прямій» через межу клітинок.
        assertTrue("довжина ${route!!.lengthMeters}", route.lengthMeters in 2300.0..2450.0)
    }

    @Test
    fun sheltersKindsNamesAndUnknownCapacity() {
        val map = store.loadArea(GeoPoint(49.23, 28.45), radiusMeters = 2500.0)!!
        assertEquals(2, map.shelters.size)
        val shelter = map.shelters.first { it.kind == ShelterKind.SHELTER }
        assertEquals("Укриття, вул. Соборна 1", shelter.name)
        assertFalse(shelter.capacityKnown)
        assertFalse(shelter.isFull)
        val point = map.shelters.first { it.kind == ShelterKind.INVINCIBILITY_POINT }
        assertEquals(150, point.capacity)
        assertFalse(point.wheelchairAccessible)
    }

    @Test
    fun wheelchairRouteAvoidsStairs() {
        val map = store.loadArea(GeoPoint(49.23, 28.45), radiusMeters = 2500.0)!!
        val start = map.graph.nearestNode(GeoPoint(49.23, 28.43))
        // Єдиний шлях проходить сходами → для візка маршруту немає, а пішки — є.
        val options = ShelterSelector.rank(map.graph, start, map.shelters, CostModel(requireAccessible = true), kinds = setOf(ShelterKind.SHELTER))
        assertTrue(options.isEmpty())
        val walk = ShelterSelector.rank(map.graph, start, map.shelters, CostModel(), kinds = setOf(ShelterKind.SHELTER))
        assertEquals(1, walk.size)
        assertTrue(walk.first().explanation.contains("місткість невідома"))
    }

    @Test
    fun smallRadiusLoadsOnlyNearbyRoads() {
        val map = store.loadArea(GeoPoint(49.23, 28.43), radiusMeters = 500.0)!!
        assertTrue(map.graph.nodeCount in 2..4)
        assertNull(store.loadArea(GeoPoint(49.29, 28.49), radiusMeters = 300.0))
    }

    @Test
    fun citiesListCoversAllRegions() {
        assertEquals(25, UkrainianCities.all.size)
        assertEquals("Вінниця", UkrainianCities.nearest(GeoPoint(49.24, 28.50)).name)
        assertEquals("Львів", UkrainianCities.nearest(GeoPoint(49.80, 24.00)).name)
    }
}
