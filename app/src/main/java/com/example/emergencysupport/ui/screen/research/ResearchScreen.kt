package com.example.emergencysupport.ui.screen.research

import com.example.emergencysupport.ui.theme.RescueBlue
import com.example.emergencysupport.ui.component.GlassBorder
import com.example.emergencysupport.ui.component.Layout
import com.example.emergencysupport.ui.component.ScreenHeader
import com.example.emergencysupport.ui.component.Pill
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.emergencysupport.ui.theme.CardDark
import com.example.emergencysupport.ui.theme.DeepOcean
import com.example.emergencysupport.ui.theme.MidnightNavy
import com.example.emergencysupport.ui.theme.SafetyAmber
import com.example.emergencysupport.ui.viewmodel.ResearchViewModel

@Composable
fun ResearchScreen(viewModel: ResearchViewModel) {
    val sections by viewModel.sections.collectAsStateWithLifecycle()
    val running by viewModel.running.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Layout.ScreenPadding)
            .testTag("research_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenHeader(
                title = "Дослідження та метрики",
                subtitle = "Експерименти для магістерської роботи виконуються прямо на телефоні, без інтернету: " +
                    "точність пошуку (Recall@k, MRR), відмови без підтвердження, симуляція mesh, " +
                    "швидкодія алгоритмів маршрутизації та розподіл людей між укриттями.",
                icon = Icons.Default.Insights,
                accent = RescueBlue,
                modifier = Modifier.padding(top = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { viewModel.run() }, enabled = !running, modifier = Modifier.testTag("research_run")) {
                        Text(if (sections.isEmpty()) "Запустити експерименти" else "Повторити")
                    }
                    if (running) {
                        Spacer(Modifier.size(12.dp))
                        CircularProgressIndicator(Modifier.size(28.dp))
                    }
                }
            }
        }
        items(sections) { section ->
            Card(
                modifier = Modifier.fillMaxWidth().testTag("research_section"),
                shape = RoundedCornerShape(22.dp),
                border = GlassBorder,
                colors = CardDefaults.cardColors(containerColor = CardDark)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(section.title, color = SafetyAmber, fontWeight = FontWeight.SemiBold)
                    section.lines.forEach { Text("• $it", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
