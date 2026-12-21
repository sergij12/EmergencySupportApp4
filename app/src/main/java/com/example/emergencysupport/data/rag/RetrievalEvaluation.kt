package com.example.emergencysupport.data.rag

data class EvalQuestion(val query: String, val relevantDocIds: Set<String>)

data class RetrievalMetrics(
    val name: String,
    val recallAt1: Double,
    val recallAt3: Double,
    val recallAt5: Double,
    val mrr: Double,
    val avgLatencyMicros: Double,
    val questions: Int
) {
    fun summary(): String =
        "$name: Recall@1=${fmt(recallAt1)}, Recall@3=${fmt(recallAt3)}, Recall@5=${fmt(recallAt5)}, MRR=${fmt(mrr)}, " +
            "час≈${"%.0f".format(avgLatencyMicros)} мкс"

    private fun fmt(v: Double) = "%.2f".format(v)
}

object RetrievalEvaluator {

    /** Ранг (1..k) першого фрагмента з релевантного документа; null — не знайдено. */
    fun firstRelevantRank(results: List<ScoredChunk>, relevant: Set<String>): Int? {
        val docsInOrder = results.map { it.chunk.documentId }.distinct()
        val index = docsInOrder.indexOfFirst { it in relevant }
        return if (index < 0) null else index + 1
    }

    fun evaluate(retriever: Retriever, dataset: List<EvalQuestion>, depth: Int = 10): RetrievalMetrics {
        require(dataset.isNotEmpty())
        var r1 = 0
        var r3 = 0
        var r5 = 0
        var rr = 0.0
        var totalNanos = 0L
        for (q in dataset) {
            val t0 = System.nanoTime()
            val results = retriever.search(q.query, depth)
            totalNanos += System.nanoTime() - t0
            val rank = firstRelevantRank(results, q.relevantDocIds)
            if (rank != null) {
                if (rank <= 1) r1++
                if (rank <= 3) r3++
                if (rank <= 5) r5++
                rr += 1.0 / rank
            }
        }
        val n = dataset.size.toDouble()
        return RetrievalMetrics(retriever.name, r1 / n, r3 / n, r5 / n, rr / n, totalNanos / n / 1000.0, dataset.size)
    }
}

/**
 * Еталонний датасет: розмовні запитання -> документи, де є відповідь.
 * Для магістерської його варто розширити до 100–300 запитань.
 */
object RagEvalDataset {
    val questions: List<EvalQuestion> = listOf(
        q("пахне газом у під'їзді", "gas_leak"),
        q("на кухні запах газу що робити", "gas_leak"),
        q("чую як шипить газовий балон", "gas_leak"),
        q("чи можна вмикати світло якщо витік газу", "gas_leak"),
        q("горить квартира", "fire_home"),
        q("пожежа вдома куди дзвонити", "fire_home"),
        q("загорілась проводка в кімнаті", "fire_home"),
        q("вогонь відрізав вихід з квартири", "fire_home"),
        q("у під'їзді багато диму не можу вийти", "smoke"),
        q("як рухатися коли все задимлено", "smoke"),
        q("почалась тривога а я вдома", "air_alert"),
        q("сирена що робити", "air_alert"),
        q("правило двох стін", "air_alert"),
        q("коли можна виходити з укриття", "air_alert"),
        q("почалась тривога а я в метро", "metro_alert"),
        q("тривога застала на вулиці", "metro_alert"),
        q("знайшов уламок ракети біля дому", "explosives"),
        q("лежить нерозірваний снаряд", "explosives"),
        q("підозрілий предмет у дворі", "explosives"),
        q("викид хлору на заводі", "chemical"),
        q("аварія з аміаком куди йти вгору чи вниз", "chemical"),
        q("хімічна небезпека як захистити дихання", "chemical"),
        q("аварія на аес що робити", "radiation"),
        q("коли пити йод", "radiation"),
        q("затопило вулицю вода піднімається", "flood"),
        q("повінь як врятувати документи", "flood"),
        q("вимкнули світло надовго", "power_outage"),
        q("де ставити генератор", "power_outage", "carbon_monoxide"),
        q("блекаут чим освітлювати квартиру", "power_outage"),
        q("болить голова і нудить у кімнаті з генератором", "carbon_monoxide"),
        q("отруєння чадним газом", "carbon_monoxide"),
        q("немає води скільки треба запасти", "water_outage"),
        q("чи можна пити воду з криниці", "water_outage"),
        q("оголосили евакуацію", "evacuation"),
        q("що взяти з собою при евакуації", "evacuation", "go_bag"),
        q("що покласти в тривожну валізу", "go_bag"),
        q("тривожний рюкзак список", "go_bag"),
        q("дитина обпеклась окропом", "burns"),
        q("опік руки від праски", "burns"),
        q("чи можна мазати опік олією", "burns"),
        q("сильно тече кров з ноги", "bleeding"),
        q("як накласти турнікет", "bleeding"),
        q("глибокий поріз кров не зупиняється", "bleeding"),
        q("людина не дихає", "cpr", "drowning"),
        q("як робити масаж серця", "cpr"),
        q("людина знепритомніла але дихає", "unconscious"),
        q("стабільне положення на боці", "unconscious"),
        q("дитина вдавилася", "choking"),
        q("людина подавилась і не може кашляти", "choking"),
        q("зламав руку", "fracture"),
        q("перелом ноги як допомогти", "fracture"),
        q("вдарило струмом", "electric_shock"),
        q("людина торкнулась дроту під напругою", "electric_shock"),
        q("обморозив пальці", "hypothermia"),
        q("переохолодження взимку", "hypothermia"),
        q("тепловий удар у спеку", "heatstroke"),
        q("людина тоне в озері", "drowning"),
        q("номер газової служби", "emergency_numbers", "gas_leak"),
        q("куди дзвонити без сім карти", "emergency_numbers"),
        q("як правильно викликати швидку", "emergency_numbers")
    )

    /** Запитання поза межами бази — асистент має відмовитися відповідати. */
    val outOfDomain: List<String> = listOf(
        "який курс біткоїна",
        "рецепт борщу",
        "хто виграв чемпіонат світу з футболу",
        "порадь гарний фільм на вечір",
        "як вивчити англійську швидко",
        "скільки коштує квиток на потяг"
    )

    private fun q(query: String, vararg docs: String) = EvalQuestion(query, docs.toSet())
}
