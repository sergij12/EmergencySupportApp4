package com.example.emergencysupport.data.routing

import java.util.PriorityQueue

data class Route(
    val nodes: List<Int>,
    val cost: Double,
    val lengthMeters: Double,
    val maxRisk: Double,
    val avgRisk: Double,
    val expandedNodes: Int,
    val computeTimeMicros: Long,
    val algorithm: String
) {
    /** Час пішки при швидкості ~4.5 км/год. */
    val walkingMinutes: Double get() = lengthMeters / 75.0
}

enum class RoutingAlgorithm(val title: String) {
    DIJKSTRA("Dijkstra"),
    A_STAR("A*"),
    BIDIRECTIONAL_A_STAR("Двонаправлений A*")
}

object PathFinders {

    fun find(algorithm: RoutingAlgorithm, graph: RoadGraph, start: Int, goal: Int, cost: CostModel): Route? = when (algorithm) {
        RoutingAlgorithm.DIJKSTRA -> aStar(graph, start, goal, cost, useHeuristic = false)
        RoutingAlgorithm.A_STAR -> aStar(graph, start, goal, cost, useHeuristic = true)
        RoutingAlgorithm.BIDIRECTIONAL_A_STAR -> bidirectionalAStar(graph, start, goal, cost)
    }

    private data class QItem(val node: Int, val priority: Double)

    /** A* з евристикою «відстань по прямій» (допустима, бо вартість ребра ≥ довжини). Без евристики — Dijkstra. */
    fun aStar(graph: RoadGraph, start: Int, goal: Int, cost: CostModel, useHeuristic: Boolean): Route? {
        val t0 = System.nanoTime()
        val n = graph.nodeCount
        val g = DoubleArray(n) { Double.POSITIVE_INFINITY }
        val parent = IntArray(n) { -1 }
        val closed = BooleanArray(n)
        val goalPoint = graph.points[goal]
        fun h(v: Int) = if (useHeuristic) haversineMeters(graph.points[v], goalPoint) else 0.0

        val queue = PriorityQueue<QItem>(compareBy { it.priority })
        g[start] = 0.0
        queue += QItem(start, h(start))
        var expanded = 0
        while (queue.isNotEmpty()) {
            val (u, _) = queue.poll()!!
            if (closed[u]) continue
            closed[u] = true
            expanded++
            if (u == goal) break
            for (e in graph.neighbors(u)) {
                if (closed[e.to]) continue
                val w = cost.cost(graph, e)
                if (w == Double.POSITIVE_INFINITY) continue
                val candidate = g[u] + w
                if (candidate < g[e.to]) {
                    g[e.to] = candidate
                    parent[e.to] = u
                    queue += QItem(e.to, candidate + h(e.to))
                }
            }
        }
        if (g[goal] == Double.POSITIVE_INFINITY) return null
        val path = generateSequence(goal) { v -> parent[v].takeIf { it >= 0 } }.toList().reversed()
        return buildRoute(graph, path, cost, expanded, (System.nanoTime() - t0) / 1000,
            if (useHeuristic) RoutingAlgorithm.A_STAR.title else RoutingAlgorithm.DIJKSTRA.title)
    }

    /**
     * Двонаправлений A* з «усередненими» потенціалами (Ikeda et al.):
     * p(v) = (h_t(v) − h_s(v)) / 2. Зведені ваги невід'ємні, тож працює критерій зупинки двонаправленого Dijkstra.
     */
    fun bidirectionalAStar(graph: RoadGraph, start: Int, goal: Int, cost: CostModel): Route? {
        val t0 = System.nanoTime()
        if (start == goal) return buildRoute(graph, listOf(start), cost, 1, 0, RoutingAlgorithm.BIDIRECTIONAL_A_STAR.title)
        val n = graph.nodeCount
        val sP = graph.points[start]
        val tP = graph.points[goal]
        val potential = DoubleArray(n) { v ->
            (haversineMeters(graph.points[v], tP) - haversineMeters(graph.points[v], sP)) / 2.0
        }
        val distF = DoubleArray(n) { Double.POSITIVE_INFINITY }
        val distB = DoubleArray(n) { Double.POSITIVE_INFINITY }
        val parF = IntArray(n) { -1 }
        val parB = IntArray(n) { -1 }
        val closedF = BooleanArray(n)
        val closedB = BooleanArray(n)
        val qF = PriorityQueue<QItem>(compareBy { it.priority })
        val qB = PriorityQueue<QItem>(compareBy { it.priority })
        distF[start] = 0.0
        distB[goal] = 0.0
        qF += QItem(start, 0.0)
        qB += QItem(goal, 0.0)
        var best = Double.POSITIVE_INFINITY
        var meet = -1
        var expanded = 0

        // Зведена вага ребра u->v у прямому напрямку: c - p(u) + p(v) ≥ 0.
        fun reduced(u: Int, v: Int, w: Double) = w - potential[u] + potential[v]

        while (qF.isNotEmpty() && qB.isNotEmpty()) {
            val topF = qF.peek()!!.priority
            val topB = qB.peek()!!.priority
            if (topF + topB >= best) break

            val forward = qF.size <= qB.size
            if (forward) {
                val (u, _) = qF.poll()!!
                if (closedF[u]) continue
                closedF[u] = true
                expanded++
                for (e in graph.neighbors(u)) {
                    val w = cost.cost(graph, e)
                    if (w == Double.POSITIVE_INFINITY) continue
                    val nd = distF[u] + reduced(u, e.to, w)
                    if (nd < distF[e.to]) {
                        distF[e.to] = nd
                        parF[e.to] = u
                        qF += QItem(e.to, nd)
                    }
                    if (distB[e.to] < Double.POSITIVE_INFINITY && nd + distB[e.to] < best) {
                        best = nd + distB[e.to]
                        meet = e.to
                    }
                }
            } else {
                val (u, _) = qB.poll()!!
                if (closedB[u]) continue
                closedB[u] = true
                expanded++
                // Граф неорієнтований: сусіди v з ребром v->u мають таку саму вагу.
                for (e in graph.neighbors(u)) {
                    val v = e.to
                    val w = cost.cost(graph, e)
                    if (w == Double.POSITIVE_INFINITY) continue
                    val nd = distB[u] + reduced(v, u, w)
                    if (nd < distB[v]) {
                        distB[v] = nd
                        parB[v] = u
                        qB += QItem(v, nd)
                    }
                    if (distF[v] < Double.POSITIVE_INFINITY && nd + distF[v] < best) {
                        best = nd + distF[v]
                        meet = v
                    }
                }
            }
        }
        if (meet < 0) return null
        val forwardPart = generateSequence(meet) { v -> parF[v].takeIf { it >= 0 } }.toList().reversed()
        val backwardPart = generateSequence(parB[meet].takeIf { it >= 0 }) { v -> parB[v].takeIf { it >= 0 } }.toList()
        val path = forwardPart + backwardPart
        return buildRoute(graph, path, cost, expanded, (System.nanoTime() - t0) / 1000, RoutingAlgorithm.BIDIRECTIONAL_A_STAR.title)
    }

    /** Відстані від [source] до всіх вершин (для вибору укриття і розподілу людей). */
    fun dijkstraAll(graph: RoadGraph, source: Int, cost: CostModel): Pair<DoubleArray, IntArray> {
        val n = graph.nodeCount
        val dist = DoubleArray(n) { Double.POSITIVE_INFINITY }
        val parent = IntArray(n) { -1 }
        val closed = BooleanArray(n)
        val q = PriorityQueue<QItem>(compareBy { it.priority })
        dist[source] = 0.0
        q += QItem(source, 0.0)
        while (q.isNotEmpty()) {
            val (u, _) = q.poll()!!
            if (closed[u]) continue
            closed[u] = true
            for (e in graph.neighbors(u)) {
                val w = cost.cost(graph, e)
                if (w == Double.POSITIVE_INFINITY) continue
                val nd = dist[u] + w
                if (nd < dist[e.to]) {
                    dist[e.to] = nd
                    parent[e.to] = u
                    q += QItem(e.to, nd)
                }
            }
        }
        return dist to parent
    }

    fun pathFromParents(parent: IntArray, source: Int, target: Int): List<Int>? {
        if (source == target) return listOf(source)
        if (parent[target] < 0) return null
        val path = generateSequence(target) { v -> parent[v].takeIf { it >= 0 } }.toList().reversed()
        return if (path.first() == source) path else null
    }

    fun buildRoute(graph: RoadGraph, path: List<Int>, cost: CostModel, expanded: Int, micros: Long, algorithm: String): Route {
        var length = 0.0
        var total = 0.0
        var maxRisk = 0.0
        var weightedRisk = 0.0
        for ((a, b) in path.zipWithNext()) {
            val edge = graph.neighbors(a).filter { it.to == b }.minBy { cost.cost(graph, it) }
            length += edge.lengthMeters
            total += cost.cost(graph, edge)
            val r = cost.risk(graph, edge)
            maxRisk = maxOf(maxRisk, r)
            weightedRisk += r * edge.lengthMeters
        }
        return Route(path, total, length, maxRisk, if (length > 0) weightedRisk / length else 0.0, expanded, micros, algorithm)
    }
}
