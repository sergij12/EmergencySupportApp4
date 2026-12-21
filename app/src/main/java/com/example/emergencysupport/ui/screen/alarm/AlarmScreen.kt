package com.example.emergencysupport.ui.screen.alarm

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextOverflow
import com.example.emergencysupport.ui.component.AdaptiveGrid
import com.example.emergencysupport.ui.component.GlassBorder
import com.example.emergencysupport.ui.component.GlassCard
import com.example.emergencysupport.ui.component.IconBadge
import com.example.emergencysupport.ui.component.Layout
import com.example.emergencysupport.ui.component.Pill
import com.example.emergencysupport.ui.component.PulsingSosButton
import com.example.emergencysupport.ui.component.ScreenHeader
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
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
import com.example.emergencysupport.ui.theme.CardDark
import com.example.emergencysupport.ui.theme.EmergencyRed
import com.example.emergencysupport.ui.theme.RescueBlue
import com.example.emergencysupport.ui.theme.SafeMint
import com.example.emergencysupport.ui.viewmodel.MainViewModel

@Composable
fun AlarmScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val selectedType by viewModel.selectedEmergencyType.collectAsStateWithLifecycle()
    val planItems by viewModel.getPlanFlow(selectedType).collectAsStateWithLifecycle(initialValue = emptyList())
    val missingResources by viewModel.missingCriticalResources.collectAsStateWithLifecycle()
    val recommendedKit by viewModel.recommendedKit.collectAsStateWithLifecycle()

    fun openDialer(number: String) {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
    }

    fun openMap(query: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(query)}"))
        context.startActivity(intent)
    }

    fun shareEmergencyNote() {
        val text = buildString {
            append("Надзвичайна ситуація: ${selectedType.title}. ")
            append("Перші кроки: ")
            append(planItems.take(3).joinToString("; ") { "${it.stepOrder}. ${it.stepText}" })
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Поділитися планом"))
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Layout.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenHeader(
                title = "Центр швидких дій",
                subtitle = selectedType.shortDescription,
                icon = Icons.Default.Warning,
                accent = EmergencyRed,
                modifier = Modifier.padding(top = 16.dp)
            ) { Pill("Сценарій: ${selectedType.title}", RescueBlue) }
        }

        item {
            PulsingSosButton(
                text = "SOS · ВИКЛИК 112",
                subtitle = "Натисніть, щоб відкрити набір номера",
                onClick = { openDialer("112") },
                modifier = Modifier.padding(vertical = 6.dp),
                testTag = "alarm_sos"
            )
        }

        item {
            val services = listOf(
                Triple("101", "Пожежна", EmergencyRed to Icons.Default.Warning),
                Triple("102", "Поліція", RescueBlue to Icons.Default.LocalPolice),
                Triple("103", "Швидка", SafeMint to Icons.Default.LocalHospital)
            )
            AdaptiveGrid(itemCount = services.size, minItemWidth = 88.dp) { i, mod ->
                val (num, name, style) = services[i]
                QuickActionCard(num, name, style.first, style.second, mod) { openDialer(num) }
            }
        }

        item {
            val utils = listOf(
                Triple("Лікарні поруч", Icons.Default.LocationOn) { openMap("лікарня поруч") },
                Triple("Укриття поруч", Icons.Default.LocationOn) { openMap("укриття поруч") },
                Triple("Пункти незламності", Icons.Default.LocationOn) { openMap("пункт незламності поруч") },
                Triple("Поділитися планом", Icons.Default.Share) { shareEmergencyNote() }
            )
            AdaptiveGrid(itemCount = utils.size, minItemWidth = 140.dp, maxColumns = 4) { i, mod ->
                val (t, icon, action) = utils[i]
                SmallUtilityCard(t, icon, mod, action)
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), border = GlassBorder, colors = CardDefaults.cardColors(containerColor = Color(0xFF181D31))) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Перші кроки", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    planItems.take(5).forEach { item -> Text("${item.stepOrder}. ${item.stepText}") }
                }
            }
        }

        if (missingResources.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), border = GlassBorder, colors = CardDefaults.cardColors(containerColor = Color(0xFF2F2212))) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Ще варто підготувати", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        missingResources.forEach { Text("• $it") }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), border = GlassBorder, colors = CardDefaults.cardColors(containerColor = Color(0xFF132C2C))) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Рекомендований набір саме зараз", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    recommendedKit.take(6).forEach { Text("• $it") }
                }
            }
        }
    }
}

@Composable
private fun QuickActionCard(
    title: String,
    value: String,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    GlassCard(modifier = modifier, onClick = onClick) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            IconBadge(icon, accent, size = 36.dp, contentDescription = value)
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SmallUtilityCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    GlassCard(modifier = modifier.heightIn(min = 64.dp), onClick = onClick) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        }
    }
}
