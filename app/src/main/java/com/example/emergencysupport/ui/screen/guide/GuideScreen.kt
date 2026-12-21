package com.example.emergencysupport.ui.screen.guide

import com.example.emergencysupport.ui.component.GlassBorder
import com.example.emergencysupport.ui.component.Layout
import com.example.emergencysupport.ui.component.ScreenHeader
import com.example.emergencysupport.ui.component.Pill
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.MenuBook
import com.example.emergencysupport.ui.theme.RescueBlue
import androidx.compose.foundation.background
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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

private data class GuideItem(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val category: String,
    val risk: String,
    val firstAction: String,
    val details: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuideScreen() {
    var query by remember { mutableStateOf("") }
    val items = remember {
        listOf(
            GuideItem(Icons.Default.LocalFireDepartment, "Пожежа", "Евакуація", "Високий ризик", "Вийти без ліфта", "Тримайтеся нижче диму, закрийте двері за собою, після виходу телефонуйте 101."),
            GuideItem(Icons.Default.FlashlightOn, "Відключення світла", "Автономність", "Середній ризик", "Увімкнути резервне світло", "Економте заряд телефону, використовуйте павербанк, ліхтарик, радіо та запас води."),
            GuideItem(Icons.Default.NotificationsActive, "Повітряна тривога", "Укриття", "Високий ризик", "Перейти в укриття", "Візьміть документи, воду, аптечку та залишайтеся в укритті до офіційного відбою."),
            GuideItem(Icons.Default.WaterDrop, "Відсутність води", "Побут", "Середній ризик", "Перевірити запас", "Розділіть питну й технічну воду, підготуйте чисті ємності та засоби гігієни."),
            GuideItem(Icons.Default.MedicalServices, "Перша допомога", "Медицина", "Високий ризик", "Оцінити стан", "Усуньте небезпеку, перевірте дихання, використайте аптечку та викликайте 103 за потреби."),
            GuideItem(Icons.Default.Flood, "Повінь", "Евакуація", "Високий ризик", "Підняти документи", "Вимкніть електрику, підніміть речі вище, підготуйте маршрут евакуації."),
            GuideItem(Icons.Default.Science, "Хімічна небезпека", "Захист", "Високий ризик", "Ізолювати приміщення", "Зачиніть вікна й двері, використайте респіратор або вологу тканину, слухайте офіційні повідомлення."),
            GuideItem(Icons.Default.Warning, "Витік газу", "Дім", "Критичний ризик", "Не вмикати світло", "Перекрийте газ, відкрийте вікна, вийдіть із приміщення та телефонуйте 104."),
            GuideItem(Icons.Default.AcUnit, "Мороз / заметіль", "Погода", "Середній ризик", "Зберегти тепло", "Перевірте теплий одяг, пледи, заряд пристроїв, запас їжі та мінімізуйте вихід надвір."),
            GuideItem(Icons.Default.Backpack, "Термінова евакуація", "Маршрут", "Високий ризик", "Взяти тривожну валізу", "Документи, вода, аптечка, телефон, зарядка, готівка й заздалегідь визначене місце збору.")
        )
    }

    val filteredItems = items.filter {
        query.isBlank() || it.title.contains(query, true) || it.category.contains(query, true) || it.details.contains(query, true)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Layout.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            ScreenHeader(
                title = "Довідник дій",
                subtitle = "Кожна картка має позначку, рівень ризику й першу дію.",
                icon = Icons.AutoMirrored.Filled.MenuBook,
                accent = RescueBlue,
                modifier = Modifier.padding(top = 16.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Пошук за ситуацією") },
                    singleLine = true
                )
            }
        }
            items(filteredItems) { item ->
                val risk = com.example.emergencysupport.ui.component.riskColor(item.risk)
                com.example.emergencysupport.ui.component.GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        com.example.emergencysupport.ui.component.IconBadge(item.icon, risk, size = 48.dp)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                com.example.emergencysupport.ui.component.Pill(item.category, RescueBlue)
                                com.example.emergencysupport.ui.component.Pill(item.risk, risk)
                            }
                            Text("Перша дія: ${item.firstAction}", fontWeight = FontWeight.SemiBold, color = risk)
                            Text(item.details, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

