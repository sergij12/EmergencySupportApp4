package com.example.emergencysupport.data.rag

import kotlin.math.ln
import kotlin.math.sqrt

data class ScoredChunk(
    val chunk: KnowledgeChunk,
    val score: Double,
    val lexicalScore: Double = 0.0,
    val vectorScore: Double = 0.0
)

interface Retriever {
    val name: String
    fun search(query: String, k: Int = 5): List<ScoredChunk>
}

/** Класичний лексичний пошук BM25 по основах слів і концептах словника. */
class Bm25Retriever(
    private val chunks: List<KnowledgeChunk>,
    private val k1: Double = 1.2,
    private val b: Double = 0.75
) : Retriever {
    override val name = "BM25"

    private val docTerms: List<Map<String, Int>> = chunks.map { chunk ->
        UkrainianText.indexTerms(chunk.indexText).groupingBy { it }.eachCount()
    }
    private val docLengths = docTerms.map { it.values.sum().toDouble() }
    private val avgLength = if (docLengths.isEmpty()) 0.0 else docLengths.average()
    private val documentFrequency: Map<String, Int> = buildMap {
        docTerms.forEach { terms -> terms.keys.forEach { put(it, (get(it) ?: 0) + 1) } }
    }

    fun idf(term: String): Double {
        val n = chunks.size.toDouble()
        val df = (documentFrequency[term] ?: 0).toDouble()
        return ln(1.0 + (n - df + 0.5) / (df + 0.5))
    }

    fun scoreAll(query: String): DoubleArray {
        val queryTerms = UkrainianText.indexTerms(query).distinct()
        return DoubleArray(chunks.size) { i ->
            val terms = docTerms[i]
            queryTerms.sumOf { term ->
                val tf = (terms[term] ?: 0).toDouble()
                if (tf == 0.0) 0.0
                else idf(term) * (tf * (k1 + 1)) / (tf + k1 * (1 - b + b * docLengths[i] / avgLength))
            }
        }
    }

    override fun search(query: String, k: Int): List<ScoredChunk> {
        val scores = scoreAll(query)
        return scores.indices
            .filter { scores[it] > 0.0 }
            .sortedByDescending { scores[it] }
            .take(k)
            .map { ScoredChunk(chunks[it], scores[it], lexicalScore = scores[it]) }
    }
}

/**
 * Модель векторних представлень (embedding). Інтерфейс дозволяє підключити
 * multilingual-e5-small через ONNX Runtime; за замовчуванням — офлайн хешування n-грам.
 */
interface TextEmbedder {
    val name: String
    fun embed(text: String): FloatArray
}

/**
 * Легка офлайн-модель: TF-хешування символьних 3/4-грам слів + концептів (hashing trick),
 * L2-нормалізація. Стійка до відмінків і помилок набору, не потребує файлів моделей.
 */
class HashingNgramEmbedder(private val dimensions: Int = 1024) : TextEmbedder {
    override val name = "Char n-gram hashing ($dimensions)"

    override fun embed(text: String): FloatArray {
        val vector = FloatArray(dimensions)
        val words = UkrainianText.tokenize(text).filter { it !in UkrainianText.stopWords }
        for (word in words) {
            val padded = "<$word>"
            for (n in 3..4) {
                if (padded.length < n) continue
                for (i in 0..padded.length - n) {
                    add(vector, padded.substring(i, i + n), 1f)
                }
            }
        }
        Synonyms.concepts(text).forEach { add(vector, it, 3f) }
        normalize(vector)
        return vector
    }

    private fun add(vector: FloatArray, feature: String, weight: Float) {
        val h = feature.hashCode()
        val index = Math.floorMod(h, dimensions)
        val sign = if ((h ushr 31) == 0) 1f else -1f
        vector[index] += sign * weight
    }

    private fun normalize(v: FloatArray) {
        var sum = 0.0
        for (x in v) sum += x * x
        val norm = sqrt(sum).toFloat()
        if (norm > 0f) for (i in v.indices) v[i] /= norm
    }
}

fun cosine(a: FloatArray, b: FloatArray): Double {
    require(a.size == b.size)
    var dot = 0.0
    var na = 0.0
    var nb = 0.0
    for (i in a.indices) {
        dot += a[i] * b[i]
        na += a[i] * a[i]
        nb += b[i] * b[i]
    }
    return if (na == 0.0 || nb == 0.0) 0.0 else dot / (sqrt(na) * sqrt(nb))
}

class VectorRetriever(
    private val chunks: List<KnowledgeChunk>,
    private val embedder: TextEmbedder = HashingNgramEmbedder()
) : Retriever {
    override val name = "Vector (${embedder.name})"
    private val vectors = chunks.map { embedder.embed(it.indexText) }

    fun scoreAll(query: String): DoubleArray {
        val q = embedder.embed(query)
        return DoubleArray(chunks.size) { cosine(q, vectors[it]) }
    }

    override fun search(query: String, k: Int): List<ScoredChunk> {
        val scores = scoreAll(query)
        return scores.indices
            .filter { scores[it] > 0.0 }
            .sortedByDescending { scores[it] }
            .take(k)
            .map { ScoredChunk(chunks[it], scores[it], vectorScore = scores[it]) }
    }
}

/** Гібридний пошук: злиття рангів BM25 і векторного пошуку (Reciprocal Rank Fusion). */
class HybridRetriever(
    private val chunks: List<KnowledgeChunk>,
    embedder: TextEmbedder = HashingNgramEmbedder(),
    private val rrfK: Int = 60
) : Retriever {
    override val name = "Hybrid (BM25 + vector, RRF)"
    private val bm25 = Bm25Retriever(chunks)
    private val vector = VectorRetriever(chunks, embedder)

    override fun search(query: String, k: Int): List<ScoredChunk> {
        val lexical = bm25.scoreAll(query)
        val semantic = vector.scoreAll(query)
        val lexRank = rankOf(lexical)
        val vecRank = rankOf(semantic)
        val fused = DoubleArray(chunks.size) { i ->
            (if (lexical[i] > 0) 1.0 / (rrfK + lexRank[i]) else 0.0) +
                (if (semantic[i] > 0) 1.0 / (rrfK + vecRank[i]) else 0.0)
        }
        return fused.indices
            .filter { fused[it] > 0.0 }
            .sortedByDescending { fused[it] }
            .take(k)
            .map { ScoredChunk(chunks[it], fused[it], lexical[it], semantic[it]) }
    }

    private fun rankOf(scores: DoubleArray): IntArray {
        val order = scores.indices.sortedByDescending { scores[it] }
        val rank = IntArray(scores.size)
        order.forEachIndexed { position, index -> rank[index] = position + 1 }
        return rank
    }
}

enum class RetrievalMode(val title: String) { BM25("BM25"), VECTOR("Векторний"), HYBRID("Гібридний") }

fun buildRetriever(chunks: List<KnowledgeChunk>, mode: RetrievalMode): Retriever = when (mode) {
    RetrievalMode.BM25 -> Bm25Retriever(chunks)
    RetrievalMode.VECTOR -> VectorRetriever(chunks)
    RetrievalMode.HYBRID -> HybridRetriever(chunks)
}
