package com.example.emergencysupport.ui.component

import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.emergencysupport.ui.theme.CardDark
import com.example.emergencysupport.ui.theme.DeepOcean
import com.example.emergencysupport.ui.theme.EmergencyRed
import com.example.emergencysupport.ui.theme.MidnightNavy
import com.example.emergencysupport.ui.theme.RescueBlue
import com.example.emergencysupport.ui.theme.SafeMint
import com.example.emergencysupport.ui.theme.TextOnDark

/** Межі ширини контенту: на планшеті екрани не розтягуються на всю ширину. */
object Layout {
    val MaxContentWidth = 920.dp
    /** З якої ширини навігація стає бічною (rail), а маршрут — двопанельним. */
    val WideBreakpoint = 600.dp
    val ScreenPadding = 16.dp
}

/** Режим високої контрастності (для літніх людей і слабкого зору). */
val LocalHighContrast = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Тонка «скляна» рамка для карток; у високій контрастності — чітка світла рамка. */
val GlassBorder: BorderStroke
    @Composable get() = if (LocalHighContrast.current) BorderStroke(1.5.dp, Color.White.copy(alpha = 0.55f))
    else BorderStroke(1.dp, Color.White.copy(alpha = 0.07f))

/** Темний фон з м'яким сяйвом у кутах — однаковий для всіх екранів. */
@Composable
fun AppBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val highContrast = LocalHighContrast.current
    Box(
        modifier
            .fillMaxSize()
            .background(if (LocalHighContrast.current) Color.Black else MidnightNavy)
            .drawBehind {
                if (highContrast) return@drawBehind
                drawCircle(
                    Brush.radialGradient(listOf(RescueBlue.copy(alpha = 0.16f), Color.Transparent), center = Offset(size.width * 0.05f, 0f), radius = size.maxDimension * 0.55f),
                    radius = size.maxDimension * 0.55f, center = Offset(size.width * 0.05f, 0f)
                )
                drawCircle(
                    Brush.radialGradient(listOf(com.example.emergencysupport.ui.theme.CalmIndigo.copy(alpha = 0.10f), Color.Transparent), center = Offset(size.width, size.height * 0.85f), radius = size.maxDimension * 0.5f),
                    radius = size.maxDimension * 0.5f, center = Offset(size.width, size.height * 0.85f)
                )
            }
    ) { content() }
}

/**
 * Шапка екрана: градієнт у кольорі розділу, круглий значок, заголовок і опис.
 * У [content] можна додати чипи, статус чи кнопки.
 */
@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    accent: Color = RescueBlue,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.30f), DeepOcean, CardDark)))
            .border(GlassBorder, RoundedCornerShape(28.dp))
            .padding(if (compact) 14.dp else 18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val back = LocalBackAction.current
                if (back != null) {
                    androidx.compose.material3.FilledTonalIconButton(
                        onClick = back,
                        modifier = Modifier.size(if (compact) 36.dp else 44.dp).testTag("header_back")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                } else if (icon != null) IconBadge(icon, accent, size = if (compact) 36.dp else 44.dp)
                Text(
                    title,
                    style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextOnDark,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            if (subtitle != null && !compact) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextOnDark.copy(alpha = 0.82f))
            }
            content()
        }
    }
}

/**
 * Дія «Назад» для вкладених розділів (відкритих з Головної). Якщо задана — шапка екрана
 * показує кнопку «←» замість іконки розділу.
 */
val LocalBackAction = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
fun IconBadge(icon: ImageVector, accent: Color, size: Dp = 44.dp, contentDescription: String? = null) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(accent.copy(alpha = 0.20f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(size * 0.32f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = accent, modifier = Modifier.size(size * 0.55f))
    }
}

/** Картка зі «скляною» рамкою. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    containerColor: Color = CardDark,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = if (onClick != null) modifier.pressScale(onClick) else modifier,
        shape = RoundedCornerShape(24.dp),
        border = GlassBorder,
        colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = TextOnDark),
        content = content
    )
}

/**
 * Адаптивна сітка: кількість колонок залежить від ширини (не менше [minItemWidth] на елемент),
 * усі елементи в ряду однакової ширини. На вузькому телефоні — 2 колонки, на планшеті — 4–6.
 */
@Composable
fun AdaptiveGrid(
    itemCount: Int,
    minItemWidth: Dp,
    modifier: Modifier = Modifier,
    spacing: Dp = 10.dp,
    maxColumns: Int = 6,
    item: @Composable (index: Int, modifier: Modifier) -> Unit
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = gridColumns(maxWidth.value, minItemWidth.value, spacing.value, maxColumns, itemCount)
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            (0 until itemCount).chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    row.forEach { index -> item(index, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Скільки колонок вміщається: кожен елемент не вужчий за [minItem], не більше [maxColumns] і кількості елементів. */
fun gridColumns(width: Float, minItem: Float, spacing: Float, maxColumns: Int, itemCount: Int): Int {
    if (itemCount <= 0) return 1
    val fit = ((width + spacing) / (minItem + spacing)).toInt()
    return fit.coerceIn(1, maxColumns).coerceAtMost(itemCount)
}

/** Чи вважати екран широким (бічна навігація, двопанельний маршрут). */
fun isWideLayout(widthDp: Float): Boolean = widthDp >= Layout.WideBreakpoint.value

/** Плитка дії: значок + підпис, рівна ширина в сітці. */
@Composable
fun ActionTile(title: String, icon: ImageVector, accent: Color, onClick: () -> Unit, modifier: Modifier = Modifier, subtitle: String? = null) {
    GlassCard(modifier = modifier.heightIn(min = 104.dp), onClick = onClick) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            IconBadge(icon, accent, size = 40.dp)
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextOnDark.copy(alpha = 0.7f))
        }
    }
}

/** Кільце прогресу з анімацією заповнення (готовність у %). */
@Composable
fun ReadinessRing(percent: Int, modifier: Modifier = Modifier, size: Dp = 92.dp, accent: Color = SafeMint, label: String = "готовність") {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(percent) { anim.animateTo(percent.coerceIn(0, 100) / 100f, tween(900, easing = FastOutSlowInEasing)) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = this.size.minDimension * 0.10f
            val inset = stroke / 2
            val arcSize = androidx.compose.ui.geometry.Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(Color.White.copy(alpha = 0.10f), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            drawArc(
                Brush.sweepGradient(listOf(RescueBlue, accent, RescueBlue)),
                -90f, 360f * anim.value, false, Offset(inset, inset), arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$percent%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = TextOnDark)
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextOnDark.copy(alpha = 0.7f), textAlign = TextAlign.Center)
        }
    }
}

/** Велика червона кнопка SOS з «пульсом» навколо (висота підлаштовується під шрифт). */
@Composable
fun PulsingSosButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, subtitle: String? = null, testTag: String = "sos_button") {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val transition = rememberInfiniteTransition(label = "sos")
    val pulse by transition.animateFloat(1f, 1.035f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "pulse")
    val glow by transition.animateFloat(0.25f, 0.55f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "glow")
    Box(
        modifier
            .fillMaxWidth()
            .scale(pulse)
            .drawBehind {
                drawRoundRect(
                    com.example.emergencysupport.ui.theme.EmergencyRedFill.copy(alpha = glow * 0.5f),
                    topLeft = Offset(-6.dp.toPx(), -6.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(size.width + 12.dp.toPx(), size.height + 12.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(30.dp.toPx())
                )
            }
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.horizontalGradient(com.example.emergencysupport.ui.theme.EmergencyRedFillGradient))
            .clickable {
                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                onClick()
            }
            .testTag(testTag)
            .heightIn(min = 64.dp)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, color = Color.White, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (subtitle != null) Text(subtitle, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

/** Пігулка-мітка (чип без дії). */
@Composable
fun Pill(text: String, accent: Color = TextOnDark, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) { Text(text, color = accent, style = MaterialTheme.typography.labelMedium) }
}

/** Заголовок секції всередині екрана. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = TextOnDark, modifier = Modifier.weight(1f))
        trailing()
    }
}

/**
 * Натискання з «пружинним» стисканням (Material 3 Expressive: spring-анімація масштабу)
 * і тактильним відгуком. Дає відчуття фізичної кнопки, яке особливо важливе під стресом.
 */
@Composable
fun Modifier.pressScale(onClick: () -> Unit, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp)): Modifier {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 0.96f else 1f,
        androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 600f),
        label = "press"
    )
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    return this
        .scale(scale)
        .clip(shape)
        .clickable(interactionSource = source, indication = androidx.compose.material3.ripple()) {
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

/** Колір рівня ризику: однаковий у Довіднику, плані та асистенті. */
fun riskColor(risk: String): Color = when {
    risk.contains("критич", ignoreCase = true) -> EmergencyRed
    risk.contains("висок", ignoreCase = true) -> Color(0xFFFF8A4C)
    risk.contains("середн", ignoreCase = true) -> com.example.emergencysupport.ui.theme.SafetyAmber
    else -> SafeMint
}

/** Ранкове / денне / вечірнє привітання для головного екрана. */
fun greetingFor(hour: Int): String = when (hour) {
    in 5..11 -> "Доброго ранку"
    in 12..17 -> "Доброго дня"
    in 18..22 -> "Доброго вечора"
    else -> "Доброї ночі"
}

/**
 * Порожній стан: ілюстрація (значок у колах-«хвилях»), заголовок, пояснення і одна чітка дія.
 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    text: String,
    accent: Color = RescueBlue,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    GlassCard(modifier = modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    listOf(1f to 0.06f, 0.74f to 0.10f, 0.5f to 0.18f).forEach { (r, a) ->
                        drawCircle(accent.copy(alpha = a), radius = size.minDimension / 2 * r)
                    }
                }
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(40.dp))
            }
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = TextOnDark.copy(alpha = 0.75f), textAlign = TextAlign.Center)
            if (actionLabel != null && onAction != null) {
                androidx.compose.material3.FilledTonalButton(onClick = onAction, modifier = Modifier.padding(top = 4.dp)) { Text(actionLabel) }
            }
        }
    }
}

/**
 * Поява елемента списку: плавне проявлення і підйом на 24dp із затримкою за порядком ([index]).
 * Анімація грає лише перші [windowMs] мс після відкриття екрана, щоб не повторюватися під час прокрутки.
 */
@Composable
fun Modifier.appear(index: Int, screenStart: Long, windowMs: Long = 700): Modifier {
    val fresh = remember { System.currentTimeMillis() - screenStart < windowMs }
    val progress = remember { Animatable(if (fresh) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (fresh) {
            kotlinx.coroutines.delay(index * 55L)
            progress.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 220f))
        }
    }
    return this.graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1f - progress.value) * 24.dp.toPx()
    }
}
