package com.example.emergencysupport.ui.screen.mesh

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import com.example.emergencysupport.ui.component.GlassCard
import com.example.emergencysupport.ui.component.Layout
import com.example.emergencysupport.ui.component.PulsingSosButton
import com.example.emergencysupport.ui.component.ScreenHeader
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.emergencysupport.data.mesh.MeshMessageType
import com.example.emergencysupport.data.mesh.MeshMessageView
import com.example.emergencysupport.data.mesh.NearbyMeshTransport
import com.example.emergencysupport.ui.theme.CardDark
import com.example.emergencysupport.ui.theme.DeepOcean
import com.example.emergencysupport.ui.theme.EmergencyRed
import com.example.emergencysupport.ui.theme.MidnightNavy
import com.example.emergencysupport.ui.theme.RescueBlue
import com.example.emergencysupport.ui.theme.SafeMint
import com.example.emergencysupport.ui.theme.SafetyAmber
import com.example.emergencysupport.ui.viewmodel.MeshViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MeshScreen(viewModel: MeshViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val info by viewModel.info.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(MeshMessageType.HELP_NEEDED) }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }

    val permissions = NearbyMeshTransport.requiredPermissions()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) {
            permissionDenied = false
            viewModel.start()
        } else {
            permissionDenied = true
        }
    }

    fun startMesh() {
        val missing = permissions.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) viewModel.start() else launcher.launch(missing.toTypedArray())
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Layout.ScreenPadding)
            .testTag("mesh_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenHeader(
                title = "Mesh-мережа без інтернету",
                subtitle = "Телефони передають повідомлення ланцюжком через Bluetooth / Wi-Fi, коли немає світла і зв'язку. " +
                    "SOS іде першим, кожне повідомлення підписане, підробки відкидаються.",
                icon = Icons.Default.Hub,
                accent = SafetyAmber,
                modifier = Modifier.padding(top = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusDot(active = state.isRunning)
                    Text(
                        "${state.status} · сусідів: ${state.connectedPeers}",
                        color = if (state.isRunning) SafeMint else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).testTag("mesh_status")
                    )
                }
                Text("Мій ID: ${state.nodeId}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f))
                if (permissionDenied) {
                    Text("Без дозволів Bluetooth / «Пристрої поруч» mesh не працює. Надайте їх у налаштуваннях.", color = EmergencyRed)
                }
                if (state.isRunning) {
                    OutlinedButton(onClick = { viewModel.stop() }) { Text("Вимкнути mesh") }
                } else {
                    Button(onClick = { startMesh() }) { Text("Увімкнути mesh") }
                }
            }
        }

        item {
            PulsingSosButton(
                text = "SOS — надіслати всім поруч",
                subtitle = "Пріоритетне повідомлення, передається першим",
                onClick = { viewModel.send(MeshMessageType.SOS, text); text = "" },
                modifier = Modifier.padding(vertical = 6.dp),
                testTag = "mesh_sos_button"
            )
        }

        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Повідомлення для людей поруч", style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(MeshMessageType.HELP_NEEDED, MeshMessageType.INFO, MeshMessageType.OFFICIAL_ALERT).forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = {
                                Text(if (t == MeshMessageType.OFFICIAL_ALERT) "Офіційне (демо-ключ)" else t.title)
                            })
                        }
                    }
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(500) },
                        modifier = Modifier.fillMaxWidth().testTag("mesh_text"),
                        placeholder = { Text("Напр.: «вулиця Х перекрита», «потрібна вода, під'їзд 3»") },
                        maxLines = 3
                    )
                    Button(
                        onClick = {
                            viewModel.send(type, text, asDemoAuthority = type == MeshMessageType.OFFICIAL_ALERT)
                            text = ""
                        },
                        modifier = Modifier.testTag("mesh_send_button")
                    ) { Text("Надіслати") }
                    info?.let { Text(it, color = SafeMint, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }

        item {
            val s = state.stats
            Text(
                "Протокол: отримано ${s.received}, прийнято ${s.accepted}, дублікатів ${s.duplicates}, відхилено ${s.rejected}, переслано ${s.forwarded}",
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodySmall
            )
        }

        item {
            Text("Повідомлення (${messages.size})", color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        if (messages.isEmpty()) {
            item {
                com.example.emergencysupport.ui.component.EmptyState(
                    icon = androidx.compose.material.icons.Icons.Default.Hub,
                    title = "Повідомлень поки немає",
                    text = "Увімкніть mesh на 2–3 телефонах і вимкніть мобільний інтернет — повідомлення пройдуть ланцюжком від телефона до телефона.",
                    accent = com.example.emergencysupport.ui.theme.SafetyAmber
                )
            }
        }
        items(messages, key = { it.message.id }) { MeshMessageCard(it) }
        item { androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun MeshMessageCard(view: MeshMessageView) {
    val m = view.message
    val accent = when (m.type) {
        MeshMessageType.SOS -> EmergencyRed
        MeshMessageType.OFFICIAL_ALERT -> SafetyAmber
        MeshMessageType.HELP_NEEDED -> Color(0xFFFF8A65)
        MeshMessageType.SHELTER_STATUS, MeshMessageType.ROAD_STATUS -> RescueBlue
        MeshMessageType.INFO -> SafeMint
    }
    val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(m.createdAt))
    GlassCard(Modifier.fillMaxWidth().testTag("mesh_message")) {
      Row(Modifier.height(IntrinsicSize.Min)) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(accent))
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(m.type.title, color = accent, fontWeight = FontWeight.Bold)
                Text(time, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
                if (view.isOwn) Text("моє", color = RescueBlue, style = MaterialTheme.typography.bodySmall)
            }
            Text(m.text, color = MaterialTheme.colorScheme.onSurface)
            val trust = when {
                m.type == MeshMessageType.OFFICIAL_ALERT -> "✔ підпис довіреного джерела"
                view.confirmed && view.confirmations > 1 -> "✔ підтверджено ${view.confirmations} незалежними джерелами"
                m.type == MeshMessageType.SHELTER_STATUS || m.type == MeshMessageType.ROAD_STATUS -> "одне джерело — не підтверджено"
                else -> "підпис автора перевірено"
            }
            Text(
                "Переходів: ${m.hopCount} · TTL: ${m.ttlHops} · $trust",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                style = MaterialTheme.typography.bodySmall
            )
        }
      }
    }
}

/** Пульсуюча точка стану mesh: зелена — працює, сіра — вимкнено. */
@Composable
private fun StatusDot(active: Boolean) {
    val alpha by rememberInfiniteTransition(label = "dot").animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "dotAlpha"
    )
    Box(
        Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(if (active) SafeMint.copy(alpha = alpha) else Color.Gray)
    )
}
