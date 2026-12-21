package com.example.emergencysupport.data.mesh

import kotlin.math.hypot
import kotlin.random.Random

enum class MeshStrategy(val title: String) {
    /** Базовий варіант: наївне затоплення без пріоритетів і без обміну векторами підсумку. */
    NAIVE_FLOODING("Наївне затоплення"),
    /** Запропонований протокол: пріоритети + summary vector + TTL + енергозбереження. */
    PRIORITY_EPIDEMIC("Пріоритетний store-and-forward")
}

data class MeshSimulationConfig(
    val nodes: Int = 30,
    val areaMeters: Double = 1_000.0,
    val radioRangeMeters: Double = 70.0,
    val stepSeconds: Int = 10,
    val durationMinutes: Int = 60,
    val minSpeed: Double = 0.5,
    val maxSpeed: Double = 1.5,
    val sosMessages: Int = 5,
    val infoMessages: Int = 40,
    /** Пропускна здатність: скільки повідомлень можна передати за один крок одному сусіду. */
    val perContactCapacity: Int = 2,
    val txEnergyCost: Float = 0.0015f,
    val scanEnergyCostPerStep: Float = 0.0002f,
    val initialBattery: Float = 1f,
    val seed: Int = 42
)

data class MeshSimulationResult(
    val strategy: MeshStrategy,
    val nodes: Int,
    val deliveryRatio: Double,
    val sosDeliveryRatio: Double,
    val avgLatencySec: Double,
    val sosAvgLatencySec: Double,
    val infoAvgLatencySec: Double,
    val transmissions: Int,
    val duplicates: Int,
    val avgEnergyUsed: Double
) {
    fun summary(): String =
        "${strategy.title} (N=$nodes): доставлено ${pct(deliveryRatio)} (SOS ${pct(sosDeliveryRatio)}), " +
            "затримка SOS ${"%.0f".format(sosAvgLatencySec)} с / інфо ${"%.0f".format(infoAvgLatencySec)} с, " +
            "передач $transmissions, дублікатів $duplicates, енергія ${pct(avgEnergyUsed)}"

    private fun pct(v: Double) = "${"%.1f".format(v * 100)}%"
}

/** Дискретно-подієвий симулятор mobile mesh (модель Random Waypoint). */
class MeshSimulator(private val config: MeshSimulationConfig) {

    private class SimNode(
        var x: Double, var y: Double,
        var tx: Double, var ty: Double,
        var speed: Double,
        var battery: Float
    )

    fun run(strategy: MeshStrategy): MeshSimulationResult {
        val rnd = Random(config.seed)
        val area = config.areaMeters
        val nodes = List(config.nodes) {
            SimNode(
                rnd.nextDouble() * area, rnd.nextDouble() * area,
                rnd.nextDouble() * area, rnd.nextDouble() * area,
                config.minSpeed + rnd.nextDouble() * (config.maxSpeed - config.minSpeed),
                config.initialBattery
            )
        }
        var nowMs = 0L
        val clock = { nowMs }
        val routerConfig = MeshRouterConfig(verifySignatures = false, maxMessagesPerOriginPerWindow = Int.MAX_VALUE, bufferCapacity = 1_000)
        val identities = List(config.nodes) { MeshIdentity.generate("node$it") }
        val routers = identities.map { MeshRouter(it, config = routerConfig, clock = clock) }

        // Розклад генерації повідомлень.
        val totalSteps = config.durationMinutes * 60 / config.stepSeconds
        val generationWindow = (totalSteps / 3).coerceAtLeast(1)
        data class Planned(val step: Int, val node: Int, val type: MeshMessageType)
        val planned = (List(config.sosMessages) { MeshMessageType.SOS } + List(config.infoMessages) { MeshMessageType.INFO })
            .map { Planned(rnd.nextInt(generationWindow), rnd.nextInt(config.nodes), it) }
            .sortedBy { it.step }

        // Хто і коли отримав кожне повідомлення.
        val createdAt = HashMap<String, Long>()
        val typeOf = HashMap<String, MeshMessageType>()
        val receivedAt = HashMap<String, MutableMap<Int, Long>>()
        // Буфери для наївної стратегії.
        val naiveBuffers = List(config.nodes) { LinkedHashMap<String, MeshMessage>() }

        var transmissions = 0
        var duplicates = 0
        var plannedIndex = 0
        var previousContacts: Set<Long> = emptySet()
        val energyUsed = DoubleArray(config.nodes)

        for (step in 0 until totalSteps) {
            nowMs = step.toLong() * config.stepSeconds * 1000

            while (plannedIndex < planned.size && planned[plannedIndex].step == step) {
                val p = planned[plannedIndex++]
                val m = routers[p.node].createLocal(p.type, "${p.type.title} від вузла ${p.node}")
                createdAt[m.id] = nowMs
                typeOf[m.id] = m.type
                receivedAt.getOrPut(m.id) { HashMap() }[p.node] = nowMs
                if (strategy == MeshStrategy.NAIVE_FLOODING) naiveBuffers[p.node][m.id] = m
            }

            // Рух вузлів.
            nodes.forEach { n ->
                val dx = n.tx - n.x
                val dy = n.ty - n.y
                val dist = hypot(dx, dy)
                val move = n.speed * config.stepSeconds
                if (dist <= move) {
                    n.x = n.tx; n.y = n.ty
                    n.tx = rnd.nextDouble() * area; n.ty = rnd.nextDouble() * area
                } else {
                    n.x += dx / dist * move; n.y += dy / dist * move
                }
                n.battery -= config.scanEnergyCostPerStep
                energyUsed[nodes.indexOf(n)] += config.scanEnergyCostPerStep.toDouble()
            }

            // Контакти та обмін.
            val currentContacts = HashSet<Long>()
            for (i in nodes.indices) for (j in nodes.indices) {
                if (i == j) continue
                if (hypot(nodes[i].x - nodes[j].x, nodes[i].y - nodes[j].y) > config.radioRangeMeters) continue
                if (nodes[i].battery <= 0f) continue

                val toSend: List<MeshMessage> = when (strategy) {
                    MeshStrategy.PRIORITY_EPIDEMIC ->
                        routers[i].messagesFor("n$j", routers[j].summaryVector(), nodes[i].battery, config.perContactCapacity)
                    MeshStrategy.NAIVE_FLOODING ->
                        naiveBuffers[i].values.shuffled(rnd).take(config.perContactCapacity).map { it.forwarded() }
                }
                val pairKey = i.toLong() * config.nodes + j
                currentContacts += pairKey
                // Вектор підсумку передається один раз на нову зустріч (службове повідомлення).
                if (strategy == MeshStrategy.PRIORITY_EPIDEMIC && pairKey !in previousContacts) {
                    transmissions++
                    nodes[i].battery -= config.txEnergyCost / 4
                    energyUsed[i] += config.txEnergyCost / 4.0
                }
                for (m in toSend) {
                    transmissions++
                    nodes[i].battery -= config.txEnergyCost
                    energyUsed[i] += config.txEnergyCost.toDouble()
                    val isNew = when (strategy) {
                        MeshStrategy.PRIORITY_EPIDEMIC -> routers[j].receive(m, "n$i") == ReceiveResult.ACCEPTED
                        MeshStrategy.NAIVE_FLOODING -> if (naiveBuffers[j].containsKey(m.id)) false else {
                            if (m.ttlHops >= 0) naiveBuffers[j][m.id] = m
                            true
                        }
                    }
                    if (isNew) receivedAt.getOrPut(m.id) { HashMap() }.putIfAbsent(j, nowMs) else duplicates++
                }
            }
            previousContacts = currentContacts
        }

        val all = createdAt.keys
        fun ratio(ids: Collection<String>) = if (ids.isEmpty()) 0.0 else
            ids.map { (receivedAt[it]?.size ?: 0).toDouble() / config.nodes }.average()
        fun latency(ids: Collection<String>): Double {
            val values = ids.flatMap { id ->
                val c = createdAt.getValue(id)
                receivedAt[id].orEmpty().values.map { (it - c) / 1000.0 }.filter { it > 0 }
            }
            return if (values.isEmpty()) 0.0 else values.average()
        }
        val sos = all.filter { typeOf[it] == MeshMessageType.SOS }
        val info = all.filter { typeOf[it] == MeshMessageType.INFO }

        return MeshSimulationResult(
            strategy = strategy,
            nodes = config.nodes,
            deliveryRatio = ratio(all),
            sosDeliveryRatio = ratio(sos),
            avgLatencySec = latency(all),
            sosAvgLatencySec = latency(sos),
            infoAvgLatencySec = latency(info),
            transmissions = transmissions,
            duplicates = duplicates,
            avgEnergyUsed = energyUsed.average()
        )
    }
}
