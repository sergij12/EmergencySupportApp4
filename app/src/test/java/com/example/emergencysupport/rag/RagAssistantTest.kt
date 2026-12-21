package com.example.emergencysupport.rag

import com.example.emergencysupport.data.rag.AnswerGuard
import com.example.emergencysupport.data.rag.AnswerMode
import com.example.emergencysupport.data.rag.EmergencyKnowledgeBase
import com.example.emergencysupport.data.rag.EmergencyRagAssistant
import com.example.emergencysupport.data.rag.LlmClient
import com.example.emergencysupport.data.rag.RagEvalDataset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeLlm(
    private val reply: (String) -> String,
    private val available: Boolean = true,
    override val isOnDevice: Boolean = false
) : LlmClient {
    var calls = 0
    var lastPrompt = ""
    override val name = "fake"
    override fun isAvailable() = available
    override suspend fun generate(prompt: String): String {
        calls++
        lastPrompt = prompt
        return reply(prompt)
    }
}

class RagAssistantTest {

    @Test
    fun offline_answersGasLeakWithSourceAndSafetyHeader() = runTest {
        val answer = EmergencyRagAssistant().answer("пахне газом у під'їзді")
        assertEquals(AnswerMode.OFFLINE_EXTRACTIVE, answer.mode)
        assertTrue(answer.text.contains("Джерело"))
        assertTrue(answer.text.contains("dsns.gov.ua"))
        assertTrue(answer.text.contains("104"))
        assertTrue(answer.text.startsWith("⚠️"))
        assertTrue(answer.sources.isNotEmpty())
    }

    @Test
    fun offline_burnAnswerComesFromMoz() = runTest {
        val answer = EmergencyRagAssistant().answer("дитина обпеклась")
        assertTrue(answer.text.contains("20 хвилин"))
        assertTrue(answer.sources.any { it.contains("МОЗ") })
    }

    @Test
    fun burnAnswer_doesNotPullUnrelatedDocumentOnGenericWord() = runTest {
        val answer = EmergencyRagAssistant().answer("дитина обпеклась")
        assertFalse(answer.text.contains("Стороннє тіло"))
        assertFalse("Опік не позначено як загроза життю", answer.text.startsWith("⚠️"))
    }

    @Test
    fun generatorQuestion_addsCarbonMonoxideAsSecondAspect() = runTest {
        val answer = EmergencyRagAssistant().answer("болить голова і нудить у кімнаті з генератором")
        assertTrue(answer.text.contains("чадн", ignoreCase = true))
    }

    @Test
    fun offline_metroAnswerSaysStayAtStation() = runTest {
        val answer = EmergencyRagAssistant().answer("почалась тривога, а я в метро")
        assertTrue(answer.text.contains("залишайтеся на станції", ignoreCase = true))
    }

    @Test
    fun refusesOutOfDomainQuestionsAndShowsContacts() = runTest {
        val assistant = EmergencyRagAssistant()
        RagEvalDataset.outOfDomain.forEach { q ->
            val a = assistant.answer(q)
            assertEquals("Має відмовити: $q", AnswerMode.REFUSED, a.mode)
            assertTrue(a.text.contains("112"))
        }
    }

    @Test
    fun refusesEmptyQuestion() = runTest {
        assertEquals(AnswerMode.REFUSED, EmergencyRagAssistant().answer("   ").mode)
    }

    @Test
    fun answersAlmostAllInDomainQuestions() = runTest {
        val assistant = EmergencyRagAssistant()
        val refused = RagEvalDataset.questions.filter { assistant.answer(it.query).mode == AnswerMode.REFUSED }
        assertTrue("Хибні відмови: ${refused.map { it.query }}", refused.size <= 3)
    }

    @Test
    fun groundedLlmAnswerIsAccepted() = runTest {
        val llm = FakeLlm({
            "Не вмикайте і не вимикайте світло та електроприлади, не користуйтеся відкритим вогнем [1]. " +
                "Перекрийте газовий кран, якщо це безпечно, і відчиніть вікна [2]. " +
                "Викликайте аварійну газову службу 104 з безпечного місця [3]."
        })
        val a = EmergencyRagAssistant(llms = listOf(llm)).answer("пахне газом")
        assertEquals(AnswerMode.ONLINE_LLM, a.mode)
        assertEquals(1, llm.calls)
        assertTrue(llm.lastPrompt.contains("ЛИШЕ факти"))
        assertTrue(llm.lastPrompt.contains("[1]"))
    }

    @Test
    fun hallucinatedLlmAnswerIsRejectedAndFallsBackToInstruction() = runTest {
        val llm = FakeLlm({
            "Відкрийте газовий балон ширше і запаліть сірник, щоб перевірити витік. " +
                "Зателефонуйте за номером 0800500600 та зачекайте 45 хвилин у квартирі."
        })
        val a = EmergencyRagAssistant(llms = listOf(llm)).answer("пахне газом")
        assertEquals(AnswerMode.OFFLINE_EXTRACTIVE, a.mode)
        assertTrue(a.verificationNote!!.contains("відхилено"))
    }

    @Test
    fun llmNoAnswerMarkerFallsBack() = runTest {
        val llm = FakeLlm({ EmergencyRagAssistant.NO_ANSWER_MARKER })
        val a = EmergencyRagAssistant(llms = listOf(llm)).answer("сильно тече кров з ноги")
        assertEquals(AnswerMode.OFFLINE_EXTRACTIVE, a.mode)
    }

    @Test
    fun failingLlmFallsBackToNextThenOffline() = runTest {
        val broken = FakeLlm({ throw IllegalStateException("no network") })
        val onDevice = FakeLlm({ "Охолоджуйте обпечене місце прохолодною проточною водою протягом 20 хвилин [1]." }, isOnDevice = true)
        val a = EmergencyRagAssistant(llms = listOf(broken, onDevice)).answer("опік руки")
        assertEquals(AnswerMode.ON_DEVICE_LLM, a.mode)
        assertEquals(1, broken.calls)
    }

    @Test
    fun unavailableLlmIsNotCalled() = runTest {
        val llm = FakeLlm({ "x" }, available = false)
        val a = EmergencyRagAssistant(llms = listOf(llm)).answer("пахне газом")
        assertEquals(0, llm.calls)
        assertEquals(AnswerMode.OFFLINE_EXTRACTIVE, a.mode)
    }

    @Test
    fun llmIsNotCalledWhenRetrievalIsNotConfident() = runTest {
        val llm = FakeLlm({ "щось" })
        val a = EmergencyRagAssistant(llms = listOf(llm)).answer("рецепт борщу")
        assertEquals(AnswerMode.REFUSED, a.mode)
        assertEquals(0, llm.calls)
    }

    @Test
    fun latencyIsMeasured() = runTest {
        var t = 0L
        val a = EmergencyRagAssistant(clock = { t.also { t += 7 } }).answer("пахне газом")
        assertEquals(7, a.latencyMs)
    }
}

class AnswerGuardTest {
    private val chunks = EmergencyRagAssistant().chunks
    private val gas = chunks.filter { it.documentId == "gas_leak" }

    @Test
    fun groundedness_acceptsParaphraseOfContext() {
        val g = AnswerGuard.checkGroundedness(
            "Не користуйтеся відкритим вогнем і не вмикайте світло. Відчиніть вікна і двері для провітрювання.", gas
        )
        assertTrue(g.isGrounded)
        assertEquals(1.0, g.groundedRatio, 1e-9)
    }

    @Test
    fun groundedness_rejectsInventedNumbers() {
        val g = AnswerGuard.checkGroundedness("Перекрийте газовий кран і зачекайте 45 хвилин біля плити.", gas)
        assertFalse(g.isGrounded)
        assertTrue("45" in g.unsupportedNumbers)
    }

    @Test
    fun groundedness_allowsEmergencyNumbers() {
        val g = AnswerGuard.checkGroundedness("Викликайте аварійну газову службу 104 або рятувальників 101 з безпечного місця.", gas)
        assertTrue(g.unsupportedNumbers.isEmpty())
    }

    @Test
    fun groundedness_rejectsUnrelatedFacts() {
        val g = AnswerGuard.checkGroundedness(
            "Прийміть дві таблетки парацетамолу та ляжте відпочити на дивані. Вимкніть телевізор і зробіть гарячий чай з медом.", gas
        )
        assertFalse(g.isGrounded)
        assertEquals(2, g.unsupportedSentences.size)
    }

    @Test
    fun confidence_highForMatchingQuestionLowForUnrelated() {
        val assistant = EmergencyRagAssistant()
        val good = AnswerGuard.assessRetrieval("пахне газом", assistant.retrieve("пахне газом"), chunks)
        val bad = AnswerGuard.assessRetrieval("рецепт борщу", assistant.retrieve("рецепт борщу"), chunks)
        assertTrue(good.canAnswer)
        assertFalse(bad.canAnswer)
        assertTrue(good.score > bad.score)
    }

    @Test
    fun contacts_containAllServices() {
        listOf("112", "101", "102", "103", "104").forEach { assertTrue(EmergencyKnowledgeBase.EMERGENCY_CONTACTS.contains(it)) }
    }
}
