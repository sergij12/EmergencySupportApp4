package com.example.emergencysupport.ui.screen.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import com.example.emergencysupport.ui.component.ActionTile
import com.example.emergencysupport.ui.component.IconBadge
import com.example.emergencysupport.ui.component.greetingFor
import com.example.emergencysupport.ui.component.pressScale
import com.example.emergencysupport.ui.component.appear
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lightbulb
import com.example.emergencysupport.ui.component.AdaptiveGrid
import com.example.emergencysupport.ui.component.GlassBorder
import com.example.emergencysupport.ui.component.GlassCard
import com.example.emergencysupport.ui.component.Layout
import com.example.emergencysupport.ui.component.Pill
import com.example.emergencysupport.ui.component.ReadinessRing
import com.example.emergencysupport.ui.component.SectionTitle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.emergencysupport.data.model.EmergencyType
import com.example.emergencysupport.ui.component.SectionCard
import com.example.emergencysupport.ui.theme.CardDark
import com.example.emergencysupport.ui.theme.DeepOcean
import com.example.emergencysupport.ui.theme.EmergencyRed
import com.example.emergencysupport.ui.theme.MidnightNavy
import com.example.emergencysupport.ui.theme.RescueBlue
import com.example.emergencysupport.ui.theme.SafeMint
import com.example.emergencysupport.ui.theme.SafetyAmber
import com.example.emergencysupport.ui.viewmodel.MainViewModel

@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    onOpenAlarm: () -> Unit,
    onOpenPlanner: () -> Unit,
    onOpenResources: () -> Unit,
    onOpenChecklist: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenAssistant: () -> Unit = {},
    onOpenRoute: () -> Unit = {},
    onOpenMesh: () -> Unit = {},
    onOpenResearch: () -> Unit = {}
) {
    val selectedType by viewModel.selectedEmergencyType.collectAsStateWithLifecycle()
    val selectedCustom by viewModel.selectedCustomEmergency.collectAsStateWithLifecycle()
    val customEmergencies by viewModel.customEmergencies.collectAsStateWithLifecycle()
    val preparednessScore by viewModel.preparednessScore.collectAsStateWithLifecycle()
    val smartAdvice by viewModel.smartAdvice.collectAsStateWithLifecycle()
    val availableResources by viewModel.availableResourcesCount.collectAsStateWithLifecycle()
    val totalResources by viewModel.totalResourcesCount.collectAsStateWithLifecycle()
    val checkedChecklistCount by viewModel.checkedChecklistCount.collectAsStateWithLifecycle()
    val totalChecklistCount by viewModel.totalChecklistCount.collectAsStateWithLifecycle()
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val recommendedKit by viewModel.recommendedKit.collectAsStateWithLifecycle()

    val screenStart = androidx.compose.runtime.remember { System.currentTimeMillis() }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Layout.ScreenPadding)
            .testTag("home_list"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Box(Modifier.appear(0, screenStart)) {
            HeroCard(
                name = profile.fullName,
                scenario = selectedCustom?.title ?: selectedType.title,
                score = preparednessScore,
                modifier = Modifier.padding(top = 16.dp)
            )
            }
        }

        item { Box(Modifier.appear(1, screenStart)) { EmergencyCallRow(onOpenAlarm) } }

        item {
            Box(Modifier.appear(2, screenStart)) {
            AdaptiveGrid(itemCount = 3, minItemWidth = 80.dp) { index, mod ->
                when (index) {
                    0 -> DashboardMetricCard("Ресурси", "$availableResources/$totalResources",
                        if (totalResources == 0) 0f else availableResources.toFloat() / totalResources, RescueBlue, mod)
                    1 -> DashboardMetricCard("Чек-лист", "$checkedChecklistCount/$totalChecklistCount",
                        if (totalChecklistCount == 0) 0f else checkedChecklistCount.toFloat() / totalChecklistCount, SafeMint, mod)
                    else -> DashboardMetricCard("Готовність", "$preparednessScore%", preparednessScore / 100f, SafetyAmber, mod)
                }
            }
            }
        }

        item {
            Box(Modifier.appear(3, screenStart)) {
            SectionTitle("Працює без інтернету") { Pill("офлайн", SafeMint) }
            }
        }
        item {
            Box(Modifier.appear(4, screenStart)) {
            val offline = listOf(
                Triple("Асистент", Icons.Default.Psychology, SafetyAmber) to onOpenAssistant,
                Triple("Укриття", Icons.Default.Directions, SafeMint) to onOpenRoute,
                Triple("Mesh SOS", Icons.Default.Hub, EmergencyRed) to onOpenMesh
            )
            val subtitles = listOf("Інструкції ДСНС / МОЗ", "Маршрут в обхід небезпеки", "Зв'язок без мережі")
            AdaptiveGrid(itemCount = offline.size, minItemWidth = 84.dp) { i, mod ->
                val (t, action) = offline[i]
                ActionTile(t.first, t.second, t.third, action, mod, subtitle = subtitles[i])
            }
            }
        }

        item { Box(Modifier.appear(5, screenStart)) { SectionTitle("Підготовка") } }
        item {
            Box(Modifier.appear(6, screenStart)) {
            val tools = listOf(
                Triple("Ресурси", Icons.Default.Map, RescueBlue) to onOpenResources,
                Triple("План", Icons.Default.Shield, SafeMint) to onOpenPlanner,
                Triple("Чек-лист", Icons.Default.Checklist, SafetyAmber) to onOpenChecklist
            )
            AdaptiveGrid(itemCount = tools.size, minItemWidth = 96.dp, maxColumns = 3) { i, mod ->
                val (t, action) = tools[i]
                ActionTile(t.first, t.second, t.third, action, mod)
            }
            }
        }

        item {
            SectionTitle("Сценарії надзвичайних ситуацій")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EmergencyType.entries.forEach { type ->
                    val active = selectedCustom == null && type == selectedType
                    Card(
                        modifier = Modifier
                            .width(188.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .clickable { viewModel.selectEmergencyType(type) },
                        shape = RoundedCornerShape(24.dp),
                        border = if (active) BorderStroke(1.5.dp, SafeMint) else GlassBorder,
                        colors = CardDefaults.cardColors(
                            containerColor = if (active) Color(0xFF173A3A) else CardDark
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (active) Pill("обрано", SafeMint)
                            Text(
                                text = type.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = type.shortDescription,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.84f)
                            )
                        }
                    }
                }


                customEmergencies.forEach { scenario ->
                    val active = selectedCustom?.id == scenario.id
                    Card(
                        modifier = Modifier
                            .width(210.dp)
                            .clickable {
                                viewModel.selectCustomEmergency(scenario)
                                onOpenPlanner()
                            },
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (active) Color(0xFF123A34) else Color(0xFF182235)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "AI • ${scenario.title}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { viewModel.deleteCustomEmergency(scenario) }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Видалити НС",
                                        tint = EmergencyRed
                                    )
                                }
                            }
                            Text(
                                text = "Персональні підказки",
                                style = MaterialTheme.typography.bodySmall,
                                color = SafetyAmber,
                                fontWeight = FontWeight.SemiBold
                            )

                            Text(
                                text = scenario.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.84f)
                            )
                        }
                    }
                }
            }
        }

        item {
            InfoListCard(
                title = "Персональні підказки",
                icon = Icons.Default.Lightbulb,
                accent = SafeMint,
                items = smartAdvice,
                empty = "Поки що підказок немає. Оберіть сценарій або заповніть профіль."
            )
        }

        item {
            InfoListCard(
                title = "Що ще покласти у набір",
                icon = Icons.Default.Backpack,
                accent = SafetyAmber,
                items = recommendedKit,
                empty = "Базовий набір уже зібрано добре. Перевірте маршрути та екстрені контакти."
            )
        }

        if (profile.bloodType.isNotBlank() || profile.emergencyContact.isNotBlank() || profile.medicalNotes.isNotBlank()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    border = GlassBorder,
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1B2138))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Особиста картка безпеки",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (profile.bloodType.isNotBlank()) Text("Група крові: ${profile.bloodType}")
                        if (profile.emergencyContact.isNotBlank()) Text("Екстрений контакт: ${profile.emergencyContact}")
                        if (profile.medicalNotes.isNotBlank()) Text("Медичні нотатки: ${profile.medicalNotes}")
                    }
                }
            }
        }

        item { SectionTitle("Знання та дослідження") }
        item {
            AdaptiveGrid(itemCount = 2, minItemWidth = 140.dp) { i, mod ->
                if (i == 0) ActionTile("Довідник дій", Icons.AutoMirrored.Filled.MenuBook, RescueBlue, onOpenGuide, mod, subtitle = "10 ситуацій: перша дія і ризик")
                else ActionTile("Дослідження та метрики", Icons.Default.Insights, SafeMint, onOpenResearch, mod, subtitle = "Експерименти магістерської роботи")
            }
        }
        item { Box(modifier = Modifier.height(16.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroCard(name: String, scenario: String, score: Int, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF13305C), DeepOcean, Color(0xFF2B2461))))
            .border(GlassBorder, RoundedCornerShape(30.dp))
            .padding(20.dp)
    ) {
        BoxWithConstraints {
            val ringBeside = maxWidth >= 300.dp
            val text: @Composable (Modifier) -> Unit = { mod ->
                Column(mod, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("● Офлайн-режим готовий", SafeMint)
                    Text(
                        text = greetingFor(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) +
                            if (name.isBlank()) "" else ", ${name.substringBefore(' ')}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Підтримка під час пожежі, витоку газу, тривоги, повені й медичних випадків — навіть без інтернету.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f)
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("Сценарій: $scenario", Color.White)
                    }
                }
            }
            if (ringBeside) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    text(Modifier.weight(1f))
                    ReadinessRing(score)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    text(Modifier)
                    ReadinessRing(score)
                }
            }
        }
    }
}

@Composable
private fun DashboardMetricCard(title: String, value: String, progress: Float, accent: Color, modifier: Modifier = Modifier) {
    GlassCard(modifier = modifier.testTag("metric_tile")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)),
                color = accent,
                trackColor = accent.copy(alpha = 0.15f),
                drawStopIndicator = {}
            )
        }
    }
}

/** Великий «112» + перехід до швидких дій: допомога за один дотик з головного екрана. */
@Composable
private fun EmergencyCallRow(onOpenAlarm: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier
                .weight(1.4f)
                .heightIn(min = 64.dp)
                .pressScale({
                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:112")))
                })
                .background(Brush.horizontalGradient(com.example.emergencysupport.ui.theme.EmergencyRedFillGradient))
                .testTag("home_call_112")
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Default.Call, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
            Column {
                Text("112", color = Color.White, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge)
                Text("Екстрений виклик", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        GlassCard(modifier = Modifier.weight(1f).heightIn(min = 64.dp), onClick = onOpenAlarm) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Bolt, contentDescription = null, tint = SafetyAmber)
                Text("Швидкі дії", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            }
        }
    }
}

/** Картка-список зі значком у шапці (підказки, набір). */
@Composable
private fun InfoListCard(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, accent: Color, items: List<String>, empty: String) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBadge(icon, accent, size = 36.dp)
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            if (items.isEmpty()) Text(empty, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
            else items.forEach { tip ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.padding(top = 7.dp).size(6.dp).clip(RoundedCornerShape(50)).background(accent))
                    Text(tip, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
