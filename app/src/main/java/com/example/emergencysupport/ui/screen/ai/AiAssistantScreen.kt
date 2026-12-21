package com.example.emergencysupport.ui.screen.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import com.example.emergencysupport.ui.component.Layout
import com.example.emergencysupport.ui.component.GlassBorder
import com.example.emergencysupport.ui.component.ScreenHeader
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.emergencysupport.data.model.AiChatMessage
import com.example.emergencysupport.data.model.EmergencyType
import com.example.emergencysupport.ui.theme.CardDark
import com.example.emergencysupport.ui.theme.DeepOcean
import com.example.emergencysupport.ui.theme.MidnightNavy
import com.example.emergencysupport.ui.theme.RescueBlue
import com.example.emergencysupport.ui.theme.SafeMint
import com.example.emergencysupport.ui.theme.SafetyAmber
import com.example.emergencysupport.ui.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(viewModel: MainViewModel) {
    val messages by viewModel.aiMessages.collectAsStateWithLifecycle()
    val selectedType by viewModel.selectedEmergencyType.collectAsStateWithLifecycle()
    val preparednessScore by viewModel.preparednessScore.collectAsStateWithLifecycle()
    val profileCompleteness by viewModel.profileCompleteness.collectAsStateWithLifecycle()
    val isAiLoading by viewModel.isAiLoading.collectAsStateWithLifecycle()
    var question by rememberSaveable { mutableStateOf("") }

    fun sendQuestion(text: String = question) {
        if (text.isNotBlank()) {
            viewModel.askAi(text)
            question = ""
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    // Низький екран (альбомна орієнтація): компактна шапка, щоб лишалося місце для чату.
    val short = maxHeight < 560.dp
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Layout.ScreenPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ScreenHeader(
            title = "Асистент з НС (офлайн)",
            subtitle = "Відповідає лише за інструкціями ДСНС / МОЗ, з посиланням на джерело. Працює без інтернету.",
            icon = Icons.Default.Psychology,
            accent = SafetyAmber,
            compact = short
        ) {
            if (!short) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill("Сценарій: ${selectedType.title}", RescueBlue)
                    StatusPill("Готовність: $preparednessScore%", SafeMint)
                    StatusPill("Профіль: $profileCompleteness%", SafetyAmber)
                }
            }
        }

        if (!short) {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EmergencyType.entries.take(5).forEach { type ->
                    SuggestionChip(
                        onClick = { viewModel.selectEmergencyType(type) },
                        label = { Text(type.title, maxLines = 1) },
                        colors = SuggestionChipDefaults.suggestionChipColors(
                            containerColor = if (type == selectedType) Color(0xFF2B1B4A) else CardDark,
                            labelColor = MaterialTheme.colorScheme.onSurface
                        )
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickQuestionChip("Пахне газом") { sendQuestion("пахне газом у під'їзді") }
            QuickQuestionChip("Дитина обпеклась") { sendQuestion("дитина обпеклась") }
            QuickQuestionChip("Тривога в метро") { sendQuestion("почалась тривога, а я в метро") }
            QuickQuestionChip("Оціни готовність") { sendQuestion("Оціни мій рівень готовності та ризики") }
        }

        val listState = rememberLazyListState()
        LaunchedEffect(messages.size, isAiLoading) {
            val last = messages.size + (if (isAiLoading) 1 else 0) - 1
            if (last >= 0) listState.animateScrollToItem(last)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(messages) { message ->
                ChatBubble(message)
            }
            if (isAiLoading) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = CardDark)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator()
                                Text("Шукаю в інструкціях...", color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                modifier = Modifier.weight(1f).testTag("ai_input"),
                placeholder = { Text("Опишіть ситуацію…", maxLines = 1) },
                minLines = 1,
                maxLines = 3,
                shape = RoundedCornerShape(22.dp)
            )
            IconButton(onClick = { viewModel.clearAiChat() }) {
                Icon(Icons.Default.Delete, contentDescription = "Очистити чат")
            }
            FilledIconButton(
                onClick = { sendQuestion() },
                enabled = !isAiLoading,
                modifier = Modifier.size(52.dp).testTag("ai_send"),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = SafetyAmber, contentColor = MidnightNavy)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Надіслати")
            }
        }
    }
    }
}

@Composable
private fun StatusPill(text: String, accent: Color) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.18f))
    ) {
        Text(
            text = text,
            modifier = Modifier
                .widthIn(min = 96.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun QuickQuestionChip(text: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CardDark)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ChatBubble(message: AiChatMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start
    ) {
        Card(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(if (message.isUser) 0.82f else 0.94f),
            border = if (message.isUser) null else GlassBorder,
            shape = RoundedCornerShape(
                topStart = 22.dp,
                topEnd = 22.dp,
                bottomStart = if (message.isUser) 22.dp else 6.dp,
                bottomEnd = if (message.isUser) 6.dp else 22.dp
            ),
            colors = CardDefaults.cardColors(
                containerColor = if (message.isUser) RescueBlue.copy(alpha = 0.28f) else CardDark
            )
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                message.modeLabel?.let {
                    Text(
                        text = it,
                        color = if (message.isRefusal) SafetyAmber else SafeMint,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("ai_mode")
                    )
                }
                Text(
                    text = message.text,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag(if (message.isUser) "chat_user" else "chat_bot")
                )
                message.verificationNote?.let {
                    Text(
                        text = "Перевірка: $it",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}
