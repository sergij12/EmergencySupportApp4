package com.example.emergencysupport.ui.screen.resources

import com.example.emergencysupport.ui.component.GlassBorder
import com.example.emergencysupport.ui.component.Layout
import com.example.emergencysupport.ui.component.ScreenHeader
import com.example.emergencysupport.ui.component.Pill
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.Inventory2
import com.example.emergencysupport.ui.theme.RescueBlue
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.emergencysupport.ui.component.ResourceToggleCard
import com.example.emergencysupport.ui.viewmodel.MainViewModel

@Composable
fun ResourcesScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val resources by viewModel.resources.collectAsStateWithLifecycle()
    val selectedType by viewModel.selectedEmergencyType.collectAsStateWithLifecycle()
    val missingCritical by viewModel.missingCriticalResources.collectAsStateWithLifecycle()

    fun openMap(query: String) {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(query)}")))
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Layout.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      item {
        ScreenHeader(
            title = "Мої ресурси та карти",
            subtitle = "Відмічайте, що вже є вдома, і знаходьте допомогу поруч.",
            icon = Icons.Default.Inventory2,
            accent = RescueBlue,
            modifier = Modifier.padding(top = 16.dp)
        ) { Pill("Сценарій: ${selectedType.title}", RescueBlue) }
      }
      item {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MapCard("Лікарні", "Знайти найближчу допомогу", Icons.Default.LocalHospital, EmergencyRedC, Modifier.width(190.dp)) { openMap("лікарня поруч") }
            MapCard("Укриття", "Сховища та безпечні місця", Icons.Default.Shield, SafeMintC, Modifier.width(190.dp)) { openMap("укриття поруч") }
            MapCard("Пункти незламності", "Тепло, зарядка, зв'язок", Icons.Default.Power, AmberC, Modifier.width(210.dp)) { openMap("пункт незламності поруч") }
            MapCard("Аптеки", "Ліки та базова допомога", Icons.Default.Medication, BlueC, Modifier.width(190.dp)) { openMap("аптека поруч") }
        }
      }
      item {

        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), border = GlassBorder, colors = CardDefaults.cardColors(containerColor = Color(0xFF18233A))) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Корисні локації", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("У розділ додано окремі карти: лікарні, укриття, пункти незламності та аптеки. Натискання відкриває пошук на онлайн-карті. Без інтернету скористайтеся розділом «Укриття» — офлайн-маршрут по карті всієї України.")
            }
        }
      }

        if (missingCritical.isNotEmpty()) {
          item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), border = GlassBorder, colors = CardDefaults.cardColors(containerColor = Color(0xFF2F2212))) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Критично для цього сценарію", style = MaterialTheme.typography.titleMedium)
                    missingCritical.forEach { Text("• $it") }
                }
            }
          }
        }

        items(resources, key = { it.id }) { item ->
            ResourceToggleCard(
                title = item.title,
                checked = item.isAvailable,
                onCheckedChange = { viewModel.toggleResource(item) }
            )
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private val EmergencyRedC = com.example.emergencysupport.ui.theme.EmergencyRed
private val SafeMintC = com.example.emergencysupport.ui.theme.SafeMint
private val AmberC = com.example.emergencysupport.ui.theme.SafetyAmber
private val BlueC = com.example.emergencysupport.ui.theme.RescueBlue

@Composable
private fun MapCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    com.example.emergencysupport.ui.component.GlassCard(modifier = modifier, onClick = onClick) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            com.example.emergencysupport.ui.component.IconBadge(icon, accent, size = 52.dp)
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
        }
    }
}
