package com.example.emergencysupport.ui.screen.checklist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import com.example.emergencysupport.ui.component.GlassCard
import com.example.emergencysupport.ui.component.Layout
import com.example.emergencysupport.ui.component.ScreenHeader
import com.example.emergencysupport.ui.theme.CardDark
import com.example.emergencysupport.ui.theme.EmergencyRed
import com.example.emergencysupport.ui.theme.MidnightNavy
import com.example.emergencysupport.ui.theme.SafeMint
import com.example.emergencysupport.ui.theme.SafetyAmber
import com.example.emergencysupport.ui.theme.TextOnDark
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.emergencysupport.data.local.entity.ChecklistItemEntity
import com.example.emergencysupport.ui.viewmodel.MainViewModel

@Composable
fun ChecklistScreen(viewModel: MainViewModel) {
    val checklist by viewModel.checklist.collectAsStateWithLifecycle()
    val checkedCount by viewModel.checkedChecklistCount.collectAsStateWithLifecycle()
    val totalCount by viewModel.totalChecklistCount.collectAsStateWithLifecycle()
    var editingItem by remember { mutableStateOf<ChecklistItemEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    val progress = if (totalCount == 0) 0f else checkedCount.toFloat() / totalCount

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Layout.ScreenPadding)
                .testTag("checklist_list"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                ScreenHeader(
                    title = "Чек-лист готовності",
                    subtitle = "Додавайте, редагуйте та відмічайте власні пункти.",
                    icon = Icons.Default.Checklist,
                    accent = SafetyAmber,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("$checkedCount із $totalCount", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(50)),
                            color = SafetyAmber,
                            trackColor = SafetyAmber.copy(alpha = 0.15f),
                            drawStopIndicator = {}
                        )
                    }
                }
            }
            items(checklist, key = { it.id }) { item ->
                ChecklistRow(
                    item = item,
                    onToggle = { viewModel.toggleChecklistItem(item) },
                    onEdit = { editingItem = item },
                    onDelete = { viewModel.deleteChecklistItem(item) }
                )
            }
            item { Spacer(Modifier.height(88.dp)) } // місце під кнопку «+»
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = SafetyAmber,
            contentColor = MidnightNavy,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "Додати пункт")
        }
    }

    if (showAddDialog) {
        ChecklistEditorDialog(
            title = "Новий пункт",
            initialTitle = "",
            initialCategory = "Власне",
            onDismiss = { showAddDialog = false },
            onSave = { itemTitle, category ->
                viewModel.addChecklistItem(itemTitle, category)
                showAddDialog = false
            }
        )
    }

    editingItem?.let { item ->
        ChecklistEditorDialog(
            title = "Редагувати пункт",
            initialTitle = item.title,
            initialCategory = item.category,
            onDismiss = { editingItem = null },
            onSave = { itemTitle, category ->
                viewModel.editChecklistItem(item, itemTitle, category)
                editingItem = null
            }
        )
    }
}

/** Рядок пункту: чекбокс, назва на всю ширину, дії — у меню «⋮» (не забирають місце на вузьких екранах). */
@Composable
private fun ChecklistRow(item: ChecklistItemEntity, onToggle: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    GlassCard(
        modifier = Modifier.fillMaxWidth().testTag("checklist_item"),
        containerColor = if (item.isChecked) Color(0xFF15302E) else CardDark,
        onClick = onToggle
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = item.isChecked,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(checkedColor = SafeMint, checkmarkColor = MidnightNavy)
            )
            Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (item.isChecked) TextDecoration.LineThrough else null,
                    color = if (item.isChecked) TextOnDark.copy(alpha = 0.6f) else TextOnDark
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val (catIcon, catColor) = iconForCategory(item.category)
                    Icon(catIcon, contentDescription = null, tint = catColor, modifier = Modifier.size(14.dp))
                    Text(text = item.category, style = MaterialTheme.typography.labelSmall, color = TextOnDark.copy(alpha = 0.65f))
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Дії з пунктом") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Редагувати") },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                        onClick = { menu = false; onEdit() }
                    )
                    DropdownMenuItem(
                        text = { Text("Видалити") },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = EmergencyRed) },
                        onClick = { menu = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun ChecklistEditorDialog(
    title: String,
    initialTitle: String,
    initialCategory: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var itemTitle by remember { mutableStateOf(initialTitle) }
    var category by remember { mutableStateOf(initialCategory) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = itemTitle, onValueChange = { itemTitle = it }, label = { Text("Назва пункту") })
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Категорія") })
            }
        },
        confirmButton = { Button(onClick = { onSave(itemTitle, category) }) { Text("Зберегти") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Скасувати") } }
    )
}

private fun iconForCategory(category: String): Pair<androidx.compose.ui.graphics.vector.ImageVector, androidx.compose.ui.graphics.Color> = when {
    category.contains("мед", ignoreCase = true) || category.contains("апт", ignoreCase = true) ->
        Icons.Default.MedicalServices to com.example.emergencysupport.ui.theme.EmergencyRed
    category.contains("док", ignoreCase = true) || category.contains("зв", ignoreCase = true) ->
        Icons.Default.Description to com.example.emergencysupport.ui.theme.RescueBlue
    category.contains("дім", ignoreCase = true) -> Icons.Default.Home to com.example.emergencysupport.ui.theme.SafetyAmber
    category.contains("евак", ignoreCase = true) -> Icons.Default.Backpack to com.example.emergencysupport.ui.theme.SafetyAmber
    else -> Icons.Default.TaskAlt to com.example.emergencysupport.ui.theme.SafeMint
}
