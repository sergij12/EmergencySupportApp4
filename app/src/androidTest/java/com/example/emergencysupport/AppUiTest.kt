package com.example.emergencysupport

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Наскрізні UI-тести на емуляторі: вхід, асистент, маршрут, mesh, дослідження. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class AppUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Before
    fun passAuthAndOnboardingIfNeeded() {
        rule.waitForIdle()
        if (rule.onAllNodesWithText("Увійти та продовжити").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithText("Увійти та продовжити").performClick()
            rule.waitForIdle()
        }
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Перейти до застосунку").fetchSemanticsNodes().isNotEmpty() ||
                rule.onAllNodesWithTag("nav_home").fetchSemanticsNodes().isNotEmpty()
        }
        if (rule.onAllNodesWithText("Перейти до застосунку").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithText("Перейти до застосунку").performClick()
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("nav_home").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun bottomNavigation_hasNewOfflineSections() {
        listOf("nav_home", "nav_ai_assistant", "nav_route", "nav_mesh", "nav_profile").forEach {
            rule.onNodeWithTag(it).assertExists()
        }
    }

    @Test
    fun assistant_answersGasQuestionWithSourceOffline() {
        rule.onNodeWithTag("nav_ai_assistant").performClick()
        rule.onNodeWithTag("ai_input").performTextInput("пахне газом у під'їзді")
        rule.onNodeWithTag("ai_send").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Джерело", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("104", substring = true).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
    }

    @Test
    fun assistant_refusesOutOfDomainQuestion() {
        rule.onNodeWithTag("nav_ai_assistant").performClick()
        rule.onNodeWithTag("ai_input").performTextInput("рецепт борщу")
        rule.onNodeWithTag("ai_send").performClick()
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("не знайшов в офіційних інструкціях", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("Немає підтвердженої відповіді", substring = true).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
    }

    @Test
    fun assistant_quickChipBurns() {
        rule.onNodeWithTag("nav_ai_assistant").performClick()
        rule.onNodeWithText("Дитина обпеклась").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("20 хвилин", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun route_buildsRouteToShelterOffline() {
        rule.onNodeWithTag("nav_route").performClick()
        waitForRouteSummary()
        rule.onAllNodesWithText("Рекомендовано:", substring = true).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
    }

    @Test
    fun route_tapOnMapChangesStartAndRecomputes() {
        rule.onNodeWithTag("nav_route").performClick()
        waitForRouteSummary()
        rule.onNodeWithTag("route_screen").performScrollToNode(hasTestTag("offline_map"))
        rule.onNodeWithTag("offline_map").performTouchInput { click(centerRight) }
        rule.waitForIdle()
        waitForRouteSummary()
    }

    @Test
    fun route_accessibleModeStillFindsShelter() {
        rule.onNodeWithTag("nav_route").performClick()
        waitForRouteSummary()
        rule.onNodeWithTag("route_screen").performScrollToNode(hasTestTag("accessible_switch"))
        rule.onNodeWithTag("accessible_switch").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("route_screen").performScrollToNode(hasTestTag("route_summary"))
        rule.onNodeWithTag("route_summary").assertExists()
    }

    /** Картка маршруту під картою: прокручуємо список, доки її не буде обчислено і показано. */
    private fun waitForRouteSummary() {
        rule.waitUntil(20_000) {
            runCatching {
                rule.onNodeWithTag("route_screen").performScrollToNode(hasTestTag("route_summary"))
            }.isSuccess
        }
    }

    @Test
    fun mesh_sendSosAppearsInList() {
        rule.onNodeWithTag("nav_mesh").performClick()
        rule.onNodeWithTag("mesh_sos_button").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("mesh_screen").performScrollToNode(hasTestTag("mesh_message"))
        rule.onAllNodesWithText("SOS! Потрібна негайна допомога.", substring = true).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
    }

    @Test
    fun mesh_sendCustomHelpMessage() {
        rule.onNodeWithTag("nav_mesh").performClick()
        val text = "Потрібна вода, під'їзд 3 #${System.currentTimeMillis() % 10000}"
        rule.onNodeWithTag("mesh_text").performTextInput(text)
        rule.onNodeWithTag("mesh_send_button").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("mesh_screen").performScrollToNode(hasText(text))
        rule.onNodeWithText(text).assertExists()
    }

    @Test
    fun research_runsAllExperimentsOnDevice() {
        rule.onNodeWithTag("nav_home").performClick()
        rule.onNodeWithTag("home_list").performScrollToNode(hasText("Дослідження та метрики"))
        rule.onNodeWithText("Дослідження та метрики").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("research_run").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("research_run").performClick()
        rule.waitUntil(180_000) { rule.onAllNodesWithTag("research_section").fetchSemanticsNodes().size >= 3 }
        rule.onNodeWithTag("research_screen").performScrollToNode(hasText("Тип 1 · Пошук", substring = true))
        rule.onAllNodesWithText("Recall@3", substring = true).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
    }

    @Test
    fun home_offlineTilesOpenScreens() {
        rule.onNodeWithTag("nav_home").performClick()
        rule.onNodeWithTag("home_list").performScrollToNode(hasText("Mesh SOS"))
        rule.onNodeWithText("Mesh SOS").performClick()
        rule.onNodeWithTag("mesh_screen").assertExists()
    }
}
