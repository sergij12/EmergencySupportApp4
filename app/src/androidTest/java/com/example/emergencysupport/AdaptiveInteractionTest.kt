package com.example.emergencysupport

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.emergencysupport.ui.screen.ai.AiAssistantScreen
import com.example.emergencysupport.ui.screen.alarm.AlarmScreen
import com.example.emergencysupport.ui.screen.auth.AuthScreen
import com.example.emergencysupport.ui.screen.checklist.ChecklistScreen
import com.example.emergencysupport.ui.screen.home.HomeScreen
import com.example.emergencysupport.ui.screen.mesh.MeshScreen
import com.example.emergencysupport.ui.screen.route.RouteScreen
import com.example.emergencysupport.ui.theme.EmergencySupportTheme
import com.example.emergencysupport.ui.viewmodel.MainViewModel
import com.example.emergencysupport.ui.viewmodel.MainViewModelFactory
import com.example.emergencysupport.ui.viewmodel.MeshViewModel
import com.example.emergencysupport.ui.viewmodel.RouteViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Взаємодія з екранами на різних розмірах: чи все клікабельне, видиме та на своєму місці. */
@RunWith(AndroidJUnit4::class)
class AdaptiveInteractionTest {

    @get:Rule
    val rule = createComposeRule()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as EmergencySupportApp
    private val factory = MainViewModelFactory(app)
    private val main by lazy { factory.create(MainViewModel::class.java) }

    private fun show(size: DpSize, font: Float = 1f, content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size) then DeviceConfigurationOverride.FontScale(font)) {
                EmergencySupportTheme { content() }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun home_metricTilesHaveEqualWidthOnSmallPhone() {
        show(DpSize(320.dp, 640.dp)) { HomeScreen(main, {}, {}, {}, {}, {}) }
        val tiles = rule.onAllNodesWithTag("metric_tile")
        assertEquals(3, tiles.fetchSemanticsNodes().size)
        val bounds = (0 until 3).map { tiles[it].getUnclippedBoundsInRoot() }
        val widths = bounds.map { it.width }
        // Усі три в одному ряду (однаковий top) і не вужчі за 80dp.
        assertTrue("$bounds", bounds.map { it.top }.distinct().size == 1 && widths.min() >= 80.dp)
        // Плитки метрик в одному ряду: однакова ширина (±1dp), жодна не стиснута.
        assertTrue("$widths", widths.max() - widths.min() <= 1.dp)
    }

    @Test
    fun home_offlineTilesClickableOnTablet() {
        var opened = ""
        show(DpSize(1280.dp, 800.dp)) {
            HomeScreen(main, {}, {}, {}, {}, {}, onOpenAssistant = { opened = "ai" }, onOpenRoute = { opened = "route" }, onOpenMesh = { opened = "mesh" })
        }
        rule.onNodeWithText("Укриття").performClick()
        assertEquals("route", opened)
        rule.onNodeWithText("Mesh SOS").performClick()
        assertEquals("mesh", opened)
    }

    @Test
    fun checklist_menuEditAndDeleteWorkOnSmallPhone() {
        show(DpSize(320.dp, 640.dp)) { ChecklistScreen(main) }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("checklist_item").fetchSemanticsNodes().isNotEmpty() }
        // прибираємо залишки попередніх запусків
        main.checklist.value.filter { it.title == "Тестовий пункт адаптивності" }.forEach { main.deleteChecklistItem(it) }
        rule.waitUntil(5_000) { main.checklist.value.none { it.title == "Тестовий пункт адаптивності" } }
        val before = main.checklist.value.size
        // додати пункт
        rule.onNodeWithContentDescription("Додати пункт").performClick()
        rule.onAllNodesWithText("Назва пункту").onFirst().performTextInput("Тестовий пункт адаптивності")
        rule.onNodeWithText("Зберегти").performClick()
        val title = "Тестовий пункт адаптивності"
        rule.waitUntil(5_000) { main.checklist.value.any { it.title == title } }
        // новий пункт — у кінці списку: прокручуємо до нього, потім відкриваємо меню «⋮» у його рядку
        rule.onNodeWithTag("checklist_list").performScrollToNode(androidx.compose.ui.test.hasText(title))
        rule.onNodeWithText(title, useUnmergedTree = true).assertIsDisplayed()
        val titleTop = rule.onNodeWithText(title, useUnmergedTree = true).getUnclippedBoundsInRoot().top
        val menuNodes = rule.onAllNodesWithContentDescription("Дії з пунктом")
        val index = (0 until menuNodes.fetchSemanticsNodes().size).minBy {
            kotlin.math.abs((menuNodes[it].getUnclippedBoundsInRoot().top - titleTop).value)
        }
        menuNodes[index].performClick()
        rule.onNodeWithText("Видалити").performClick()
        rule.waitUntil(5_000) { main.checklist.value.none { it.title == title } }
        assertEquals(before, main.checklist.value.size)
    }

    @Test
    fun assistant_landscapeLeavesRoomForChat() {
        show(DpSize(780.dp, 360.dp)) { AiAssistantScreen(main) }
        rule.onNodeWithTag("ai_input").assertIsDisplayed()
        rule.onNodeWithTag("ai_send").assertIsDisplayed()
        // Привітання асистента має бути видно (чат не з'їдений шапкою).
        rule.onAllNodesWithTag("chat_bot").onFirst().assertIsDisplayed()
    }

    @Test
    fun assistant_answersOnTabletWithLargeFont() {
        show(DpSize(1000.dp, 700.dp), font = 1.3f) { AiAssistantScreen(main) }
        rule.onNodeWithTag("ai_input").performTextInput("пахне газом у під'їзді")
        rule.onNodeWithTag("ai_send").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Джерело", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun route_tabletShowsMapAndSummaryTogether() {
        val route = factory.create(RouteViewModel::class.java)
        show(DpSize(1280.dp, 800.dp)) { RouteScreen(route) }
        rule.onNodeWithTag("offline_map").assertIsDisplayed()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("route_summary").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("route_summary").assertIsDisplayed()
        // Карта квадратна і вміщується по висоті.
        val map = rule.onNodeWithTag("offline_map").getUnclippedBoundsInRoot()
        assertTrue("map ${map.width}x${map.height}", (map.width - map.height).value in -2f..2f && map.height <= 800.dp)
    }

    @Test
    fun route_landscapePhoneMapFitsScreenHeight() {
        val route = factory.create(RouteViewModel::class.java)
        show(DpSize(780.dp, 360.dp)) { RouteScreen(route) }
        val map = rule.onNodeWithTag("offline_map").getUnclippedBoundsInRoot()
        assertTrue("map bottom ${map.bottom}", map.bottom <= 360.dp)
    }

    @Test
    fun mesh_sosButtonVisibleWithLargeFont() {
        val mesh = factory.create(MeshViewModel::class.java)
        show(DpSize(360.dp, 780.dp), font = 1.5f) { MeshScreen(mesh) }
        rule.onNodeWithTag("mesh_screen").performScrollToNode(hasTestTag("mesh_sos_button"))
        val sos = rule.onNodeWithTag("mesh_sos_button").getUnclippedBoundsInRoot()
        assertTrue("SOS повинна бути не нижчою за 64dp: ${sos.height}", sos.height >= 64.dp)
        rule.onNodeWithText("SOS — надіслати всім поруч").assertIsDisplayed()
    }

    @Test
    fun alarm_sosAndServicesOnSmallPhone() {
        show(DpSize(320.dp, 640.dp)) { AlarmScreen(main) }
        rule.onNodeWithTag("alarm_sos").assertIsDisplayed()
        listOf("101", "102", "103").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.onNodeWithText("Швидка").assertIsDisplayed()
    }

    @Test
    fun auth_formReachableInLandscape() {
        var logged = false
        show(DpSize(780.dp, 360.dp)) { AuthScreen(onLogin = { logged = true }) }
        rule.onNodeWithTag("auth_screen").assertExists()
        rule.onNodeWithText("Увійти та продовжити").performScrollTo().performClick()
        assertTrue(logged)
    }
}
