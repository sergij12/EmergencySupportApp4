package com.example.emergencysupport.ui.screen.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Shield
import androidx.compose.ui.graphics.Color
import com.example.emergencysupport.ui.component.GlassCard
import com.example.emergencysupport.ui.component.IconBadge
import com.example.emergencysupport.ui.theme.EmergencyRed
import com.example.emergencysupport.ui.theme.SafeMint
import com.example.emergencysupport.ui.theme.SafetyAmber
import androidx.compose.ui.unit.dp
import com.example.emergencysupport.ui.theme.DeepOcean
import com.example.emergencysupport.ui.theme.MidnightNavy
import com.example.emergencysupport.ui.theme.RescueBlue

@Composable
fun OnboardingScreen(onContinue: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(MidnightNavy, DeepOcean, Color(0xFF1C3F73)))),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconBadge(Icons.Default.Shield, EmergencyRed, size = 64.dp)
            Text("Emergency Support", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(
                text = "Персональний помічник для дій у надзвичайних ситуаціях: пожежа, повінь, хімічна небезпека, медична допомога, евакуація, відключення.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f)
            )
            val features = listOf(
                Triple(Icons.Default.Psychology, SafetyAmber, "Асистент за інструкціями ДСНС / МОЗ — офлайн"),
                Triple(Icons.Default.Directions, SafeMint, "Маршрут до укриття в обхід небезпечних зон"),
                Triple(Icons.Default.Hub, EmergencyRed, "SOS через mesh-мережу без інтернету")
            )
            features.forEach { (icon, accent, text) ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconBadge(icon, accent, size = 40.dp)
                        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                }
            }
            Button(onClick = onContinue, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("Перейти до застосунку", modifier = Modifier.padding(vertical = 4.dp))
            }
        }
    }
}
