package com.example.emergencysupport.data.routing

import kotlin.math.pow
import kotlin.math.sqrt

enum class ShelterKind(val title: String) {
    SHELTER("Укриття"),
    INVINCIBILITY_POINT("Пункт незламності"),
    EVACUATION_POINT("Пункт евакуації"),
    /** Підземний паркінг або перехід — не сертифіковане сховище, але краще, ніж відкрита вулиця. */
    SIMPLE_SHELTER("Найпростіше укриття")
}

data class Shelter(
    val id: String,
    val name: String,
    val point: GeoPoint,
    val capacity: Int,
    val occupancy: Int = 0,
    val wheelchairAccessible: Boolean = true,
    val kind: ShelterKind = ShelterKind.SHELTER,
    /** false — місткість невідома (у даних OpenStreetMap її часто немає). */
    val capacityKnown: Boolean = true
) {
    val freePlaces: Int get() = (capacity - occupancy).coerceAtLeast(0)
    val loadRatio: Double get() = if (capacity <= 0) 1.0 else occupancy.toDouble() / capacity
    val isFull: Boolean get() = occupancy >= capacity
}

data class ShelterWeights(
    /** Вага часу в дорозі (на хвилину ходьби). */
    val travel: Double = 1.0,
    /** Штраф за заповненість (на 100 % завантаження, в «хвилинах»). */
    val load: Double = 12.0,
    /** Штраф за ризик маршруту (на одиницю максимального ризику). */
    val risk: Double = 10.0
)

data class ShelterOption(
    val shelter: Shelter,
    val route: Route,
    val score: Double,
    val explanation: String
)

/**
 * Багатокритеріальний вибір укриття: не обов'язково найближче, а найкраще з урахуванням
 * відстані (через вартість маршруту), заповненості, ризику та доступності.
 */
object ShelterSelector {

    /** Найпростіше укриття обираємо, лише якщо справжнє значно далі (≈ на 8 хв ходьби). */
    const val SIMPLE_SHELTER_PENALTY_MINUTES = 8.0
    const val MAX_CANDIDATES = 40

    fun rank(
        graph: RoadGraph,
        start: Int,
        shelters: List<Shelter>,
        cost: CostModel,
        weights: ShelterWeights = ShelterWeights(),
        kinds: Set<ShelterKind> = ShelterKind.entries.toSet()
    ): List<ShelterOption> {
        val cost = cost.relaxedFor(graph.points[start])
        val (dist, parent) = PathFinders.dijkstraAll(graph, start, cost)
        val startPoint = graph.points[start]
        return shelters
            .asSequence()
            .filter { it.kind in kinds }
            // На реальній карті укриттів може бути сотні — маршрути будуємо лише до найближчих по прямій.
            .sortedBy { haversineMeters(it.point, startPoint) }
            .take(MAX_CANDIDATES)
            .filter { !it.isFull }
            .filter { !cost.requireAccessible || it.wheelchairAccessible }
            .mapNotNull { shelter ->
                val target = graph.nearestNode(shelter.point)
                if (dist[target] == Double.POSITIVE_INFINITY) return@mapNotNull null
                val path = PathFinders.pathFromParents(parent, start, target) ?: return@mapNotNull null
                val route = PathFinders.buildRoute(graph, path, cost, 0, 0, "Dijkstra (усі вершини)")
                val score = weights.travel * route.walkingMinutes +
                    weights.load * shelter.loadRatio.pow(2) +
                    weights.risk * route.maxRisk +
                    (if (shelter.kind == ShelterKind.SIMPLE_SHELTER) SIMPLE_SHELTER_PENALTY_MINUTES else 0.0)
                ShelterOption(
                    shelter, route, score,
                    "≈${route.walkingMinutes.toInt()} хв пішки, " +
                        (if (shelter.capacityKnown) "заповнено ${(shelter.loadRatio * 100).toInt()}%, " else "місткість невідома, ") +
                        "ризик маршруту ${(route.maxRisk * 100).toInt()}%"
                )
            }
            .sortedBy { it.score }
            .toList()
    }
}

enum class AllocationStrategy(val title: String) {
    NEAREST("Усім — найближче укриття"),
    CAPACITY_AWARE("З урахуванням місткості (розподіл навантаження)")
}

data class AllocationResult(
    val strategy: AllocationStrategy,
    /** Індекс укриття для кожної людини, або -1 якщо місця не знайшлося. */
    val assignment: IntArray,
    val loads: IntArray,
    val avgTravelMinutes: Double,
    val maxLoadRatio: Double,
    val overflowPeople: Int,
    val unassigned: Int,
    val jainFairness: Double
) {
    fun summary(): String =
        "${strategy.title}: середній шлях ${"%.1f".format(avgTravelMinutes)} хв, макс. завантаження ${(maxLoadRatio * 100).toInt()}%, " +
            "понад місткість $overflowPeople, без місця $unassigned, рівномірність (Jain) ${"%.2f".format(jainFairness)}"
}

/**
 * Моделювання масової евакуації: якщо всім запропонувати одне укриття, воно переповниться.
 * CAPACITY_AWARE послідовно призначає людей з урахуванням поточного завантаження
 * (штраф зростає квадратично) і жорсткої межі місткості.
 */
object EvacuationAllocator {

    fun allocate(
        graph: RoadGraph,
        peopleNodes: List<Int>,
        shelters: List<Shelter>,
        cost: CostModel,
        strategy: AllocationStrategy,
        congestionPenaltyMinutes: Double = 15.0
    ): AllocationResult {
        // Відстань від кожного укриття до всіх вершин (граф неорієнтований).
        val shelterDist = shelters.map { s -> PathFinders.dijkstraAll(graph, graph.nearestNode(s.point), cost).first }
        val loads = IntArray(shelters.size) { shelters[it].occupancy }
        val assignment = IntArray(peopleNodes.size) { -1 }
        var travelSum = 0.0
        var travelCount = 0

        // Спочатку ті, кому найдалі до найближчого укриття (у них менше альтернатив).
        val order = peopleNodes.indices.sortedByDescending { p ->
            shelters.indices.minOfOrNull { shelterDist[it][peopleNodes[p]] } ?: 0.0
        }

        for (p in order) {
            val node = peopleNodes[p]
            val chosen = when (strategy) {
                AllocationStrategy.NEAREST -> shelters.indices
                    .filter { shelterDist[it][node] < Double.POSITIVE_INFINITY }
                    .minByOrNull { shelterDist[it][node] }
                AllocationStrategy.CAPACITY_AWARE -> shelters.indices
                    .filter { shelterDist[it][node] < Double.POSITIVE_INFINITY && loads[it] < shelters[it].capacity }
                    .minByOrNull {
                        val minutes = shelterDist[it][node] / 75.0
                        val ratio = loads[it].toDouble() / shelters[it].capacity
                        minutes + congestionPenaltyMinutes * ratio * ratio
                    }
            }
            if (chosen != null) {
                assignment[p] = chosen
                loads[chosen]++
                travelSum += shelterDist[chosen][node] / 75.0
                travelCount++
            }
        }

        val ratios = shelters.indices.map { loads[it].toDouble() / shelters[it].capacity }
        val overflow = shelters.indices.sumOf { (loads[it] - shelters[it].capacity).coerceAtLeast(0) }
        val jain = if (ratios.all { it == 0.0 }) 1.0 else ratios.sum().pow(2) / (ratios.size * ratios.sumOf { it * it })
        return AllocationResult(
            strategy = strategy,
            assignment = assignment,
            loads = loads,
            avgTravelMinutes = if (travelCount == 0) 0.0 else travelSum / travelCount,
            maxLoadRatio = ratios.maxOrNull() ?: 0.0,
            overflowPeople = overflow,
            unassigned = assignment.count { it < 0 },
            jainFairness = jain
        )
    }

    fun stdDev(values: List<Double>): Double {
        val mean = values.average()
        return sqrt(values.sumOf { (it - mean).pow(2) } / values.size)
    }
}
