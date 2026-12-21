package com.example.emergencysupport

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.emergencysupport.ui.navigation.AppNavGraph
import com.example.emergencysupport.ui.screen.ai.AiAssistantScreen
import com.example.emergencysupport.ui.screen.alarm.AlarmScreen
import com.example.emergencysupport.ui.screen.auth.AuthScreen
import com.example.emergencysupport.ui.screen.checklist.ChecklistScreen
import com.example.emergencysupport.ui.screen.guide.GuideScreen
import com.example.emergencysupport.ui.screen.home.HomeScreen
import com.example.emergencysupport.ui.screen.mesh.MeshScreen
import com.example.emergencysupport.ui.screen.onboarding.OnboardingScreen
import com.example.emergencysupport.ui.screen.planner.PlannerScreen
import com.example.emergencysupport.ui.screen.profile.ProfileScreen
import com.example.emergencysupport.ui.screen.research.ResearchScreen
import com.example.emergencysupport.ui.screen.resources.ResourcesScreen
import com.example.emergencysupport.ui.screen.route.RouteScreen
import com.example.emergencysupport.ui.theme.EmergencySupportTheme
import com.example.emergencysupport.ui.viewmodel.MainViewModel
import com.example.emergencysupport.ui.viewmodel.MainViewModelFactory
import com.example.emergencysupport.ui.viewmodel.MeshViewModel
import com.example.emergencysupport.ui.viewmodel.ResearchViewModel
import com.example.emergencysupport.ui.viewmodel.RouteViewModel
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Адаптивність: кожен екран рендериться на «різних пристроях» (малий телефон, звичайний,
 * альбомна орієнтація, планшет) і з великим шрифтом. Перевіряємо, що жоден елемент
 * не вилазить за правий/лівий край екрана (поза горизонтально прокручуваними рядами).
 */
@RunWith(AndroidJUnit4::class)
class AdaptiveLayoutTest {

    @get:Rule
    val rule = createComposeRule()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as EmergencySupportApp
    private val factory = MainViewModelFactory(app)
    private val main = factory.create(MainViewModel::class.java)
    private val mesh = factory.create(MeshViewModel::class.java)
    private val route = factory.create(RouteViewModel::class.java)
    private val research = factory.create(ResearchViewModel::class.java)

    private val screens: List<Pair<String, @Composable () -> Unit>> = listOf(
        "home" to { HomeScreen(main, {}, {}, {}, {}, {}) },
        "alarm" to { AlarmScreen(main) },
        "planner" to { PlannerScreen(main) },
        "resources" to { ResourcesScreen(main) },
        "checklist" to { ChecklistScreen(main) },
        "guide" to { GuideScreen() },
        "profile" to { ProfileScreen(main) },
        "assistant" to { AiAssistantScreen(main) },
        "route" to { RouteScreen(route) },
        "mesh" to { MeshScreen(mesh) },
        "research" to { ResearchScreen(research) },
        "auth" to { AuthScreen(onLogin = {}) },
        "onboarding" to { OnboardingScreen(onContinue = {}) }
    )

    private var current by mutableStateOf(0)

    private fun checkAll(size: DpSize, fontScale: Float = 1f) {
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size) then DeviceConfigurationOverride.FontScale(fontScale)) {
                EmergencySupportTheme { screens[current].second() }
            }
        }
        val problems = mutableListOf<String>()
        screens.indices.forEach { index ->
            current = index
            rule.waitForIdle()
            problems += overflowing().map { "${screens[index].first} @ ${size.width}x${size.height} font=$fontScale: $it" }
            saveShot("${size.width.value.toInt()}x${size.height.value.toInt()}_f${(fontScale * 10).toInt()}_${screens[index].first}")
        }
        assertTrue("Елементи виходять за межі екрана:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    /** Знімок екрана для візуальної перевірки: /data/local/tmp/screens/<розмір>_<екран>.png */
    private fun saveShot(name: String) {
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = java.io.File(app.getExternalFilesDir(null), "screens").apply { mkdirs() }
        java.io.File(dir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
    }

    @org.junit.After
    fun exportShots() {
        val dir = java.io.File(app.getExternalFilesDir(null), "screens")
        if (!dir.exists()) return
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        ui.executeShellCommand("mkdir -p /data/local/tmp/screens").close()
        ui.executeShellCommand("sh -c 'cp ${dir.absolutePath}/*.png /data/local/tmp/screens/'").close()
        Thread.sleep(500)
    }

    /** Вузли, чия незрізана рамка виходить за ширину екрана, і які не лежать у горизонтальному скролі. */
    private fun overflowing(): List<String> {
        val nodes = rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes()
        val root = nodes.firstOrNull { it.parent == null } ?: return emptyList()
        val width = root.size.width
        return nodes.filter { node ->
            if (node.size.width == 0 || inHorizontalScroll(node)) return@filter false
            val left = node.positionInRoot.x
            val right = left + node.size.width
            left < -2f || right > width + 2f
        }.map { node ->
            val text = node.config.getOrElseNullable(SemanticsProperties.Text) { null }?.joinToString()
                ?: node.config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }?.joinToString()
                ?: node.config.getOrElseNullable(SemanticsProperties.TestTag) { null } ?: "#${node.id}"
            "'${text.take(40)}' x=${node.positionInRoot.x.toInt()}..${(node.positionInRoot.x + node.size.width).toInt()} / $width px"
        }.distinct().take(15)
    }

    private fun inHorizontalScroll(node: SemanticsNode): Boolean {
        var p: SemanticsNode? = node.parent
        while (p != null) {
            if (p.config.contains(SemanticsProperties.HorizontalScrollAxisRange)) return true
            p = p.parent
        }
        return false
    }

    @Test fun smallPhone_320x640() = checkAll(DpSize(320.dp, 640.dp))
    @Test fun regularPhone_360x780() = checkAll(DpSize(360.dp, 780.dp))
    @Test fun phoneLandscape_780x360() = checkAll(DpSize(780.dp, 360.dp))
    @Test fun tablet_1280x800() = checkAll(DpSize(1280.dp, 800.dp))
    @Test fun largeFont_360x780_x1_5() = checkAll(DpSize(360.dp, 780.dp), fontScale = 1.5f)

    /** На широкому екрані навігація — бічна панель (rail), на телефоні — нижня. */
    @Test
    fun navigation_switchesToRailOnWideScreens() {
        var size by mutableStateOf(DpSize(360.dp, 780.dp))
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                EmergencySupportTheme { AppNavGraph(viewModel = main, factory = factory) }
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("nav_bottom").fetchSemanticsNodes().isNotEmpty() ||
            rule.onAllNodesWithTag("nav_rail").fetchSemanticsNodes().isNotEmpty() ||
            rule.onAllNodesWithTag("auth_screen").fetchSemanticsNodes().isNotEmpty() }
        if (rule.onAllNodesWithTag("auth_screen").fetchSemanticsNodes().isNotEmpty()) return // ще не увійшли — навігації немає
        assertTrue(rule.onAllNodesWithTag("nav_bottom").fetchSemanticsNodes().isNotEmpty())
        size = DpSize(1000.dp, 700.dp)
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("nav_rail").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithTag("nav_bottom").fetchSemanticsNodes().isEmpty())
    }

    /** «Головна» повертає на Головну з будь-якого розділу, а в розділах є кнопка «Назад». */
    @Test
    fun navigation_homeTabAndBackButtonLeaveSubScreens() {
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 780.dp))) {
                EmergencySupportTheme { AppNavGraph(viewModel = main, factory = factory) }
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("home_list").fetchSemanticsNodes().isNotEmpty() ||
            rule.onAllNodesWithTag("auth_screen").fetchSemanticsNodes().isNotEmpty() }
        if (rule.onAllNodesWithTag("auth_screen").fetchSemanticsNodes().isNotEmpty()) return
        fun openResearch() {
            rule.onNodeWithTag("home_list").performScrollToNode(androidx.compose.ui.test.hasText("Дослідження та метрики"))
            rule.onNodeWithText("Дослідження та метрики").performClick()
            rule.waitUntil(5_000) { rule.onAllNodesWithTag("research_screen").fetchSemanticsNodes().isNotEmpty() }
        }
        // 1) Вкладка «Головна» з розділу — на Головну (раніше відновлювала той самий розділ).
        openResearch()
        rule.onNodeWithTag("nav_home").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("home_list").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(rule.onAllNodesWithTag("research_screen").fetchSemanticsNodes().isEmpty())
        // 2) Повторне натискання «Головна» теж не повертає в розділ.
        rule.onNodeWithTag("nav_home").performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("research_screen").fetchSemanticsNodes().isEmpty())
        // 3) Кнопка «Назад» у шапці розділу.
        openResearch()
        rule.onNodeWithTag("header_back").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("home_list").fetchSemanticsNodes().isNotEmpty() }
        // 4) Після вкладки «Маршрут» «Головна» теж веде на Головну.
        rule.onNodeWithTag("nav_route").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("nav_home").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("home_list").fetchSemanticsNodes().isNotEmpty() }
    }
}
