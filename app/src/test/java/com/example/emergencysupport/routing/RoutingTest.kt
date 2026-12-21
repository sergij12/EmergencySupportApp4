package com.example.emergencysupport.routing

import com.example.emergencysupport.data.routing.AllocationStrategy
import com.example.emergencysupport.data.routing.CostModel
import com.example.emergencysupport.data.routing.DemoCityMap
import com.example.emergencysupport.data.routing.EvacuationAllocator
import com.example.emergencysupport.data.routing.GeoPoint
import com.example.emergencysupport.data.routing.HazardZone
import com.example.emergencysupport.data.routing.OsmGraphParser
import com.example.emergencysupport.data.routing.PathFinders
import com.example.emergencysupport.data.routing.RoadGraph
import com.example.emergencysupport.data.routing.RoutingAlgorithm
import com.example.emergencysupport.data.routing.Shelter
import com.example.emergencysupport.data.routing.ShelterKind
import com.example.emergencysupport.data.routing.ShelterSelector
import com.example.emergencysupport.data.routing.haversineMeters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GeoTest {
    @Test
    fun haversineKnownDistance() {
        // ~111.2 км на градус широти
        assertEquals(111_195.0, haversineMeters(GeoPoint(50.0, 30.0), GeoPoint(51.0, 30.0)), 200.0)
        assertEquals(0.0, haversineMeters(GeoPoint(50.0, 30.0), GeoPoint(50.0, 30.0)), 1e-9)
    }

    @Test
    fun haversineIsSymmetric() {
        val a = GeoPoint(50.44, 30.5)
        val b = GeoPoint(50.45, 30.52)
        assertEquals(haversineMeters(a, b), haversineMeters(b, a), 1e-9)
    }

    @Test(expected = IllegalArgumentException::class)
    fun edgeShorterThanStraightLineIsRejected() {
        val b = RoadGraph.Builder()
        val x = b.addNode(GeoPoint(50.0, 30.0))
        val y = b.addNode(GeoPoint(50.01, 30.0))
        b.addRoad(x, y, lengthMeters = 10.0)
    }
}

class PathFindersTest {
    private val map = DemoCityMap.build()
    private val graph = map.graph
    private val n = DemoCityMap::node

    /** Маленький граф, де найкоротший шлях очевидний. */
    private fun diamond(): RoadGraph {
        val b = RoadGraph.Builder()
        val s = b.addNode(GeoPoint(50.0000, 30.0000))
        val up = b.addNode(GeoPoint(50.0010, 30.0010))
        val down = b.addNode(GeoPoint(49.9990, 30.0010))
        val t = b.addNode(GeoPoint(50.0000, 30.0020))
        b.addRoad(s, up); b.addRoad(up, t)
        b.addRoad(s, down, lengthMeters = 400.0); b.addRoad(down, t, lengthMeters = 400.0)
        return b.build()
    }

    @Test
    fun allAlgorithmsFindShortestOnSmallGraph() {
        val g = diamond()
        RoutingAlgorithm.entries.forEach { a ->
            val r = PathFinders.find(a, g, 0, 3, CostModel())!!
            assertEquals("${a.title}", listOf(0, 1, 3), r.nodes)
        }
    }

    @Test
    fun startEqualsGoal() {
        RoutingAlgorithm.entries.forEach { a ->
            val r = PathFinders.find(a, graph, 5, 5, CostModel())!!
            assertEquals(listOf(5), r.nodes)
            assertEquals(0.0, r.lengthMeters, 1e-9)
        }
    }

    @Test
    fun aStarAndBidirectionalMatchDijkstraOnRandomQueries() {
        val rnd = Random(11)
        val cost = CostModel(hazards = map.defaultHazards)
        repeat(300) {
            val s = rnd.nextInt(graph.nodeCount)
            val t = rnd.nextInt(graph.nodeCount)
            val d = PathFinders.find(RoutingAlgorithm.DIJKSTRA, graph, s, t, cost)
            val a = PathFinders.find(RoutingAlgorithm.A_STAR, graph, s, t, cost)
            val b = PathFinders.find(RoutingAlgorithm.BIDIRECTIONAL_A_STAR, graph, s, t, cost)
            if (d == null) {
                assertNull(a); assertNull(b)
            } else {
                assertEquals("A* $s->$t", d.cost, a!!.cost, 1e-6)
                assertEquals("BiA* $s->$t", d.cost, b!!.cost, 1e-6)
                assertEquals(s, b.nodes.first()); assertEquals(t, b.nodes.last())
            }
        }
    }

    @Test
    fun pathsAreConnectedSequencesOfEdges() {
        val r = PathFinders.find(RoutingAlgorithm.BIDIRECTIONAL_A_STAR, graph, n(0, 0), n(13, 13), CostModel())!!
        r.nodes.zipWithNext().forEach { (a, b) -> assertTrue(graph.neighbors(a).any { it.to == b }) }
    }

    @Test
    fun aStarExpandsFewerNodesThanDijkstra() {
        val cost = CostModel()
        val d = PathFinders.find(RoutingAlgorithm.DIJKSTRA, graph, n(0, 0), n(13, 13), cost)!!
        val a = PathFinders.find(RoutingAlgorithm.A_STAR, graph, n(0, 0), n(13, 13), cost)!!
        assertTrue("A* ${a.expandedNodes} < Dijkstra ${d.expandedNodes}", a.expandedNodes < d.expandedNodes)
    }

    @Test
    fun routeAvoidsImpassableHazard() {
        val hazard = map.defaultHazards.first { it.impassable }
        val r = PathFinders.find(RoutingAlgorithm.A_STAR, graph, n(6, 0), n(6, 13), CostModel(hazards = listOf(hazard)))!!
        r.nodes.forEach { assertTrue(haversineMeters(graph.points[it], hazard.center) > hazard.radiusMeters) }
    }

    @Test
    fun saferRouteIsLongerButLessRisky() {
        val hazard = HazardZone("h", DemoCityMap.pointAt(7, 6), 150.0, severity = 0.9)
        val fast = PathFinders.find(RoutingAlgorithm.A_STAR, graph, n(7, 0), n(7, 13), CostModel(riskWeight = 0.0, hazards = listOf(hazard)))!!
        val safe = PathFinders.find(RoutingAlgorithm.A_STAR, graph, n(7, 0), n(7, 13), CostModel(riskWeight = 8.0, hazards = listOf(hazard)))!!
        assertTrue(safe.lengthMeters >= fast.lengthMeters)
        assertTrue(safe.maxRisk < fast.maxRisk)
    }

    @Test
    fun blockedEdgesAreNotUsed() {
        val g = diamond()
        val r = PathFinders.find(RoutingAlgorithm.DIJKSTRA, g, 0, 3, CostModel(blockedEdges = setOf(0 to 1)))!!
        assertEquals(listOf(0, 2, 3), r.nodes)
    }

    @Test
    fun accessibleRouteAvoidsStairs() {
        val cost = CostModel(requireAccessible = true)
        val r = PathFinders.find(RoutingAlgorithm.A_STAR, graph, n(3, 9), n(6, 9), cost)!!
        r.nodes.zipWithNext().forEach { (a, b) -> assertTrue(graph.neighbors(a).first { it.to == b }.accessible) }
        val direct = PathFinders.find(RoutingAlgorithm.A_STAR, graph, n(3, 9), n(6, 9), CostModel())!!
        assertTrue(r.lengthMeters > direct.lengthMeters)
    }

    @Test
    fun unreachableGoalReturnsNull() {
        val b = RoadGraph.Builder()
        val x = b.addNode(GeoPoint(50.0, 30.0))
        val y = b.addNode(GeoPoint(50.001, 30.0))
        b.addNode(GeoPoint(50.01, 30.0))
        b.addRoad(x, y)
        val g = b.build()
        RoutingAlgorithm.entries.forEach { assertNull(PathFinders.find(it, g, 0, 2, CostModel())) }
    }

    @Test
    fun demoGraphIsConnected() {
        val (dist, _) = PathFinders.dijkstraAll(graph, 0, CostModel())
        assertTrue(dist.all { it < Double.POSITIVE_INFINITY })
        assertEquals(DemoCityMap.ROWS * DemoCityMap.COLS, graph.nodeCount)
    }

    @Test
    fun nearestNodeFindsGridPoint() {
        assertEquals(n(4, 5), graph.nearestNode(DemoCityMap.pointAt(4, 5)))
        assertTrue(graph.contains(DemoCityMap.pointAt(4, 5)))
        assertFalse(graph.contains(GeoPoint(49.0, 24.0)))
    }

    @Test
    fun walkingMinutesConsistentWithLength() {
        val r = PathFinders.find(RoutingAlgorithm.A_STAR, graph, n(0, 0), n(0, 5), CostModel())!!
        assertEquals(r.lengthMeters / 75.0, r.walkingMinutes, 1e-9)
    }
}

class ShelterTest {
    private val map = DemoCityMap.build()
    private val graph = map.graph
    private val cost = CostModel(hazards = map.defaultHazards)

    @Test
    fun fullSheltersAreExcluded() {
        val options = ShelterSelector.rank(graph, DemoCityMap.node(12, 1), map.shelters, cost)
        assertTrue(options.none { it.shelter.isFull })
        assertTrue(options.none { it.shelter.id == "S5" })
    }

    @Test
    fun prefersLessLoadedShelterWhenDistanceSimilar() {
        val b = RoadGraph.Builder()
        val start = b.addNode(GeoPoint(50.0, 30.0))
        val left = b.addNode(GeoPoint(50.0, 29.998))
        val right = b.addNode(GeoPoint(50.0, 30.0021))
        b.addRoad(start, left); b.addRoad(start, right)
        val g = b.build()
        val crowded = Shelter("A", "Близьке, але майже повне", g.points[left], capacity = 100, occupancy = 97)
        val free = Shelter("B", "Трохи далі, вільне", g.points[right], capacity = 100, occupancy = 5)
        val ranked = ShelterSelector.rank(g, start, listOf(crowded, free), CostModel())
        assertEquals("B", ranked.first().shelter.id)
    }

    @Test
    fun accessibilityFilterRemovesInaccessibleShelters() {
        val options = ShelterSelector.rank(graph, DemoCityMap.node(8, 3), map.shelters, cost.copy(requireAccessible = true))
        assertTrue(options.none { !it.shelter.wheelchairAccessible })
        assertTrue(options.isNotEmpty())
    }

    @Test
    fun personInsideDangerZoneStillGetsRouteOut() {
        val center = DemoCityMap.node(6, 6)
        val strict = PathFinders.dijkstraAll(graph, center, cost).first
        assertTrue("без послаблення з епіцентру виходу немає", strict.count { it < Double.POSITIVE_INFINITY } == 1)
        val options = ShelterSelector.rank(graph, center, map.shelters, cost)
        assertTrue(options.isNotEmpty())
        assertEquals(1.0, options.first().route.maxRisk, 1e-9)
    }

    @Test
    fun kindFilterWorks() {
        val options = ShelterSelector.rank(graph, 0, map.shelters, cost, kinds = setOf(ShelterKind.EVACUATION_POINT))
        assertEquals(listOf("E1"), options.map { it.shelter.id })
    }

    @Test
    fun optionsAreSortedByScore() {
        val options = ShelterSelector.rank(graph, 0, map.shelters, cost)
        assertTrue(options.zipWithNext().all { (a, b) -> a.score <= b.score })
    }

    @Test
    fun capacityAwareAllocationPreventsOverflow() {
        val rnd = Random(1)
        val people = List(800) { rnd.nextInt(graph.nodeCount) }
        val shelters = map.shelters.map { it.copy(occupancy = 0) }
        val nearest = EvacuationAllocator.allocate(graph, people, shelters, cost, AllocationStrategy.NEAREST)
        val balanced = EvacuationAllocator.allocate(graph, people, shelters, cost, AllocationStrategy.CAPACITY_AWARE)
        println(nearest.summary()); println(balanced.summary())
        assertTrue(nearest.overflowPeople > 0)
        assertEquals(0, balanced.overflowPeople)
        assertTrue(balanced.maxLoadRatio <= 1.0)
        assertTrue(balanced.jainFairness > nearest.jainFairness)
        assertEquals(800, balanced.assignment.size)
    }

    @Test
    fun allocationReportsUnassignedWhenCapacityInsufficient() {
        val shelters = listOf(Shelter("x", "x", DemoCityMap.pointAt(0, 0), capacity = 5))
        val r = EvacuationAllocator.allocate(graph, List(8) { it }, shelters, CostModel(), AllocationStrategy.CAPACITY_AWARE)
        assertEquals(3, r.unassigned)
        assertEquals(5, r.loads[0])
    }

    @Test
    fun shelterDerivedFields() {
        val s = Shelter("a", "a", GeoPoint(0.0, 0.0), capacity = 10, occupancy = 12)
        assertTrue(s.isFull)
        assertEquals(0, s.freePlaces)
        assertEquals(1.2, s.loadRatio, 1e-9)
    }
}

class OsmParserTest {
    private val osm = """
        <?xml version="1.0" encoding="UTF-8"?>
        <osm version="0.6">
          <node id="1" lat="50.4500" lon="30.5200"/>
          <node id="2" lat="50.4510" lon="30.5200"/>
          <node id="3" lat="50.4520" lon="30.5200"/>
          <node id="4" lat="50.4520" lon="30.5215"/>
          <node id="5" lat="50.4530" lon="30.5215">
            <tag k="amenity" v="shelter"/><tag k="name" v="Укриття тест"/><tag k="capacity" v="200"/>
          </node>
          <node id="6" lat="50.4600" lon="30.5300"/>
          <way id="10"><nd ref="1"/><nd ref="2"/><nd ref="3"/><tag k="highway" v="residential"/><tag k="name" v="Тестова"/></way>
          <way id="11"><nd ref="3"/><nd ref="4"/><tag k="highway" v="steps"/></way>
          <way id="12"><nd ref="4"/><nd ref="6"/><tag k="highway" v="motorway"/></way>
          <way id="13"><nd ref="4"/><nd ref="5"/><tag k="highway" v="footway"/></way>
        </osm>
    """.trimIndent()

    @Test
    fun parsesWalkableRoadsAndShelters() {
        val map = OsmGraphParser.parse(osm.byteInputStream(), "test")
        assertEquals(5, map.graph.nodeCount) // вузол 6 лише на автомагістралі — пропущено
        val shelter = map.shelters.single()
        assertEquals("Укриття тест", shelter.name)
        assertEquals(200, shelter.capacity)
        val steps = map.graph.edges.filter { !it.accessible }
        assertEquals(2, steps.size)
        val route = PathFinders.find(RoutingAlgorithm.A_STAR, map.graph, map.graph.nearestNode(GeoPoint(50.45, 30.52)),
            map.graph.nearestNode(shelter.point), CostModel())
        assertNotNull(route)
        assertTrue(route!!.lengthMeters > 300)
    }
}
