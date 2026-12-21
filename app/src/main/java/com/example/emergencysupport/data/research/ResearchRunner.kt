package com.example.emergencysupport.data.research

import com.example.emergencysupport.data.mesh.MeshSimulationConfig
import com.example.emergencysupport.data.mesh.MeshSimulationResult
import com.example.emergencysupport.data.mesh.MeshSimulator
import com.example.emergencysupport.data.mesh.MeshStrategy
import com.example.emergencysupport.data.rag.Chunker
import com.example.emergencysupport.data.rag.ChunkingStrategy
import com.example.emergencysupport.data.rag.EmergencyKnowledgeBase
import com.example.emergencysupport.data.rag.EmergencyRagAssistant
import com.example.emergencysupport.data.rag.AnswerMode
import com.example.emergencysupport.data.rag.HybridRetriever
import com.example.emergencysupport.data.rag.RagEvalDataset
import com.example.emergencysupport.data.rag.RetrievalEvaluator
import com.example.emergencysupport.data.rag.RetrievalMetrics
import com.example.emergencysupport.data.rag.RetrievalMode
import com.example.emergencysupport.data.rag.buildRetriever
import com.example.emergencysupport.data.routing.AllocationResult
import com.example.emergencysupport.data.routing.AllocationStrategy
import com.example.emergencysupport.data.routing.CostModel
import com.example.emergencysupport.data.routing.EvacuationAllocator
import com.example.emergencysupport.data.routing.OfflineMap
import com.example.emergencysupport.data.routing.PathFinders
import com.example.emergencysupport.data.routing.RoutingAlgorithm
import kotlin.random.Random

data class RoutingBenchmark(
    val algorithm: RoutingAlgorithm,
    val avgMicros: Double,
    val avgExpanded: Double,
    val avgCost: Double,
    val pairs: Int
) {
    fun summary() = "${algorithm.title}: ${"%.0f".format(avgMicros)} мкс, розкрито вершин ${"%.1f".format(avgExpanded)}, " +
        "середня вартість ${"%.0f".format(avgCost)} (пар: $pairs)"
}

data class ResearchSection(val title: String, val lines: List<String>)

/** Експерименти для розділу «Дослідження» магістерської роботи (виконуються на телефоні офлайн). */
object ResearchRunner {

    fun ragByRetrievalMode(): List<RetrievalMetrics> {
        val chunks = Chunker.chunk(EmergencyKnowledgeBase.documents, ChunkingStrategy.BY_SECTION)
        return RetrievalMode.entries.map { RetrievalEvaluator.evaluate(buildRetriever(chunks, it), RagEvalDataset.questions) }
    }

    fun ragByChunking(): List<Pair<ChunkingStrategy, RetrievalMetrics>> = ChunkingStrategy.entries.map { strategy ->
        val chunks = Chunker.chunk(EmergencyKnowledgeBase.documents, strategy)
        strategy to RetrievalEvaluator.evaluate(HybridRetriever(chunks), RagEvalDataset.questions)
    }

    /** Частка правильних відмов на запитання поза базою та хибних відмов на запитання з бази. */
    suspend fun refusalQuality(): Pair<Double, Double> {
        val assistant = EmergencyRagAssistant()
        val correctRefusals = RagEvalDataset.outOfDomain.count { assistant.answer(it).mode == AnswerMode.REFUSED }
        val falseRefusals = RagEvalDataset.questions.count { assistant.answer(it.query).mode == AnswerMode.REFUSED }
        return correctRefusals.toDouble() / RagEvalDataset.outOfDomain.size to
            falseRefusals.toDouble() / RagEvalDataset.questions.size
    }

    fun meshComparison(nodeCounts: List<Int> = listOf(15, 30, 50)): List<MeshSimulationResult> =
        nodeCounts.flatMap { n ->
            MeshStrategy.entries.map { MeshSimulator(MeshSimulationConfig(nodes = n)).run(it) }
        }

    fun routingBenchmark(map: OfflineMap, pairs: Int = 150, seed: Int = 3): List<RoutingBenchmark> {
        val rnd = Random(seed)
        val cost = CostModel(hazards = map.defaultHazards)
        val n = map.graph.nodeCount
        val queries = List(pairs) { rnd.nextInt(n) to rnd.nextInt(n) }
        // Прогрів JIT, щоб перший алгоритм не був у програшному становищі.
        RoutingAlgorithm.entries.forEach { a -> queries.take(20).forEach { (s, t) -> PathFinders.find(a, map.graph, s, t, cost) } }
        return RoutingAlgorithm.entries.map { algorithm ->
            val routes = queries.mapNotNull { (s, t) -> PathFinders.find(algorithm, map.graph, s, t, cost) }
            RoutingBenchmark(
                algorithm,
                routes.map { it.computeTimeMicros.toDouble() }.average(),
                routes.map { it.expandedNodes.toDouble() }.average(),
                routes.map { it.cost }.average(),
                routes.size
            )
        }
    }

    fun allocationComparison(map: OfflineMap, people: Int = 900, seed: Int = 5): List<AllocationResult> {
        val rnd = Random(seed)
        val peopleNodes = List(people) { rnd.nextInt(map.graph.nodeCount) }
        val shelters = map.shelters.map { it.copy(occupancy = 0) }
        val cost = CostModel(hazards = map.defaultHazards)
        return AllocationStrategy.entries.map { EvacuationAllocator.allocate(map.graph, peopleNodes, shelters, cost, it) }
    }

    suspend fun runAll(map: OfflineMap): List<ResearchSection> {
        val (refusal, falseRefusal) = refusalQuality()
        return listOf(
            ResearchSection(
                "Тип 1 · Пошук інструкцій (RAG), ${RagEvalDataset.questions.size} запитань",
                ragByRetrievalMode().map { it.summary() }
            ),
            ResearchSection(
                "Тип 1 · Способи поділу на фрагменти",
                ragByChunking().map { (s, m) -> "${s.title}: Recall@3=${"%.2f".format(m.recallAt3)}, MRR=${"%.2f".format(m.mrr)}" }
            ),
            ResearchSection(
                "Тип 1 · Перевірка відповіді (відмова без підтвердження)",
                listOf(
                    "Правильні відмови на запитання поза базою: ${"%.0f".format(refusal * 100)}%",
                    "Хибні відмови на запитання з бази: ${"%.0f".format(falseRefusal * 100)}%"
                )
            ),
            ResearchSection("Тип 2 · Mesh-мережа (симуляція, Random Waypoint)", meshComparison().map { it.summary() }),
            ResearchSection("Тип 3 · Алгоритми маршрутизації (${map.name})", routingBenchmark(map).map { it.summary() }),
            ResearchSection("Тип 3 · Розподіл людей між укриттями", allocationComparison(map).map { it.summary() })
        )
    }
}
