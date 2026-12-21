package com.example.emergencysupport.rag

import com.example.emergencysupport.data.rag.Bm25Retriever
import com.example.emergencysupport.data.rag.ChunkingStrategy
import com.example.emergencysupport.data.rag.Chunker
import com.example.emergencysupport.data.rag.EmergencyKnowledgeBase
import com.example.emergencysupport.data.rag.HashingNgramEmbedder
import com.example.emergencysupport.data.rag.HybridRetriever
import com.example.emergencysupport.data.rag.RagEvalDataset
import com.example.emergencysupport.data.rag.RetrievalEvaluator
import com.example.emergencysupport.data.rag.RetrievalMode
import com.example.emergencysupport.data.rag.Synonyms
import com.example.emergencysupport.data.rag.UkrainianText
import com.example.emergencysupport.data.rag.VectorRetriever
import com.example.emergencysupport.data.rag.buildRetriever
import com.example.emergencysupport.data.rag.cosine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UkrainianTextTest {

    @Test
    fun normalize_unifiesApostrophesAndCase() {
        assertEquals("під'їзд", UkrainianText.normalize("ПІД’ЇЗД"))
        assertEquals("під'їзд", UkrainianText.normalize("підʼїзд"))
    }

    @Test
    fun tokenize_dropsPunctuation() {
        assertEquals(listOf("пахне", "газом", "у", "під'їзді"), UkrainianText.tokenize("Пахне газом, у під’їзді!"))
    }

    @Test
    fun stem_reducesInflectedFormsToSameStem() {
        assertEquals(UkrainianText.stem("газом"), UkrainianText.stem("газу"))
        assertEquals(UkrainianText.stem("пожежі"), UkrainianText.stem("пожежа"))
        assertEquals(UkrainianText.stem("укриття"), UkrainianText.stem("укриттям"))
        assertEquals("112", UkrainianText.stem("112"))
    }

    @Test
    fun stem_keepsShortWordsIntact() {
        assertEquals("газ", UkrainianText.stem("газ"))
        assertEquals("дим", UkrainianText.stem("дим"))
    }

    @Test
    fun contentStems_removeStopWords() {
        val stems = UkrainianText.contentStems("що мені робити якщо я в метро")
        assertTrue(stems.none { it == "що" || it == "я" || it == "в" })
        assertTrue(stems.contains(UkrainianText.stem("метро")))
    }

    @Test
    fun synonyms_mapColloquialPhrasesToConcepts() {
        assertTrue("#газ" in Synonyms.concepts("пахне газом у під'їзді"))
        assertTrue("#запах" in Synonyms.concepts("пахне газом у під'їзді"))
        assertTrue("#опік" in Synonyms.concepts("дитина обпеклась"))
        assertTrue("#тривога" in Synonyms.concepts("почалась тривога"))
        assertTrue("#метро" in Synonyms.concepts("я в метро"))
        assertTrue(Synonyms.concepts("рецепт борщу").isEmpty())
    }
}

class ChunkerTest {
    private val docs = EmergencyKnowledgeBase.documents

    @Test
    fun bySection_createsOneChunkPerSection() {
        val chunks = Chunker.chunk(docs, ChunkingStrategy.BY_SECTION)
        assertEquals(docs.sumOf { it.sections.size }, chunks.size)
        assertEquals(chunks.size, chunks.map { it.id }.toSet().size)
    }

    @Test
    fun fixedSize_respectsWordLimitAndCoversAllWords() {
        val chunks = Chunker.chunk(docs, ChunkingStrategy.FIXED_SIZE, fixedSizeWords = 30, overlapWords = 5)
        assertTrue(chunks.all { it.text.split(" ").size <= 30 })
        docs.forEach { doc ->
            val lastWord = doc.sections.last().text.split(Regex("\\s+")).last()
            assertTrue(chunks.filter { it.documentId == doc.id }.last().text.endsWith(lastWord))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun fixedSize_rejectsOverlapBiggerThanSize() {
        Chunker.chunk(docs, ChunkingStrategy.FIXED_SIZE, fixedSizeWords = 10, overlapWords = 10)
    }

    @Test
    fun sentenceWindow_producesMoreGranularChunks() {
        val sections = Chunker.chunk(docs, ChunkingStrategy.BY_SECTION)
        val windows = Chunker.chunk(docs, ChunkingStrategy.SENTENCE_WINDOW, sentencesPerWindow = 2)
        assertTrue(windows.size > sections.size)
        assertTrue(windows.all { Chunker.splitSentences(it.text).size <= 2 })
    }

    @Test
    fun everyChunkKeepsItsSource() {
        ChunkingStrategy.entries.forEach { strategy ->
            Chunker.chunk(docs, strategy).forEach { assertTrue(it.source.url.startsWith("https://")) }
        }
    }

    @Test
    fun knowledgeBaseIdsAreUnique() {
        assertEquals(docs.size, docs.map { it.id }.toSet().size)
        assertTrue(docs.size >= 20)
    }
}

class RetrieverTest {
    private val chunks = Chunker.chunk(EmergencyKnowledgeBase.documents, ChunkingStrategy.BY_SECTION)
    private val hybrid = HybridRetriever(chunks)

    private fun topDoc(query: String) = hybrid.search(query, 5).first().chunk.documentId

    @Test
    fun exampleQueriesFromTask_findCorrectInstruction() {
        assertEquals("gas_leak", topDoc("пахне газом у під'їзді"))
        assertEquals("burns", topDoc("дитина обпеклась"))
        assertEquals("metro_alert", topDoc("почалась тривога, а я в метро"))
    }

    @Test
    fun embedder_identicalTextsHaveCosineOne() {
        val e = HashingNgramEmbedder()
        assertEquals(1.0, cosine(e.embed("витік газу"), e.embed("витік газу")), 1e-6)
    }

    @Test
    fun embedder_similarTextsCloserThanUnrelated() {
        val e = HashingNgramEmbedder()
        val a = e.embed("запах газу в квартирі")
        val b = e.embed("пахне газом на кухні")
        val c = e.embed("перелом ноги")
        assertTrue(cosine(a, b) > cosine(a, c))
    }

    @Test
    fun bm25_returnsNothingForUnknownWords() {
        assertTrue(Bm25Retriever(chunks).search("квантова хромодинаміка", 5).isEmpty())
    }

    @Test
    fun vectorRetriever_resultsSortedByScore() {
        val results = VectorRetriever(chunks).search("опік окропом", 5)
        assertTrue(results.zipWithNext().all { (a, b) -> a.score >= b.score })
    }

    @Test
    fun hybrid_reachesTargetQualityOnDataset() {
        val metrics = RetrievalEvaluator.evaluate(hybrid, RagEvalDataset.questions)
        println(metrics.summary())
        assertTrue("Recall@3 = ${metrics.recallAt3}", metrics.recallAt3 >= 0.9)
        assertTrue("MRR = ${metrics.mrr}", metrics.mrr >= 0.8)
    }

    @Test
    fun hybrid_isNotWorseThanSingleMethods() {
        val results = RetrievalMode.entries.associateWith {
            RetrievalEvaluator.evaluate(buildRetriever(chunks, it), RagEvalDataset.questions)
        }
        results.values.forEach { println(it.summary()) }
        val hybridMrr = results.getValue(RetrievalMode.HYBRID).mrr
        assertTrue(hybridMrr >= results.getValue(RetrievalMode.VECTOR).mrr - 0.02)
        assertTrue(hybridMrr >= results.getValue(RetrievalMode.BM25).mrr - 0.05)
    }

    @Test
    fun chunkingStrategiesComparison_allReasonable() {
        ChunkingStrategy.entries.forEach { strategy ->
            val c = Chunker.chunk(EmergencyKnowledgeBase.documents, strategy)
            val m = RetrievalEvaluator.evaluate(HybridRetriever(c), RagEvalDataset.questions)
            println("${strategy.title}: ${c.size} фрагментів -> ${m.summary()}")
            assertTrue("${strategy.name} recall@5=${m.recallAt5}", m.recallAt5 >= 0.8)
        }
    }

    @Test
    fun evaluator_firstRelevantRankCountsDocumentsNotChunks() {
        val results = hybrid.search("пахне газом", 10)
        val rank = RetrievalEvaluator.firstRelevantRank(results, setOf("gas_leak"))
        assertEquals(1, rank)
        assertEquals(null, RetrievalEvaluator.firstRelevantRank(results, setOf("no_such_doc")))
    }
}
