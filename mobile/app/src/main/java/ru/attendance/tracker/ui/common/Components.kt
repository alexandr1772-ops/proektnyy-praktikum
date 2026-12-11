package ru.attendance.tracker.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.attendance.tracker.data.Risk
import ru.attendance.tracker.ui.theme.LocalAppColors

val ScreenPadding = 18.dp

private val IosBadgeRed = Color(0xFFFF3B30)

/** Мягкий тактильный отклик при нажатии (только GPU-слой graphicsLayer, без relayout). */
fun Modifier.pressScale(
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
        label = "pressScale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

/** Минималистичная современная карточка с тонкой рамкой. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalAppColors.current
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.card)
            .border(BorderStroke(1.dp, colors.cardBorder), shape)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * Современная шапка экрана: заголовок всегда в одну строку (без переносов),
 * справа — только компактные кнопки действий, ниже — контекст (чип группы + подпись).
 */
@Composable
fun ScreenHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    contextChip: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val colors = LocalAppColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = ScreenPadding, end = ScreenPadding, top = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = colors.title,
                fontSize = 26.sp,
                letterSpacing = (-0.6).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    trailing()
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            contextChip?.invoke()
            Text(
                text = subtitle,
                color = colors.muted,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Современный iOS-стиль segmented control (единый трек + белая активная таблетка). */
@Composable
fun SegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.soft)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) colors.card else Color.Transparent,
                animationSpec = tween(180, easing = FastOutSlowInEasing),
                label = "segBg",
            )
            val borderColor by animateColorAsState(
                targetValue = if (selected) colors.cardBorder else Color.Transparent,
                animationSpec = tween(180),
                label = "segBorder",
            )
            val fg by animateColorAsState(
                targetValue = if (selected) colors.title else colors.muted,
                animationSpec = tween(180),
                label = "segFg",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(bg)
                    .border(1.dp, borderColor, RoundedCornerShape(11.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (!selected) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(index)
                        }
                    }
                    .padding(vertical = 9.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Минималистичная компактная кнопка-иконка в шапке экрана. */
@Composable
fun HeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(13.dp)
    val bg by animateColorAsState(if (active) colors.primary else colors.card, tween(180), label = "headerBtnBg")
    val tint by animateColorAsState(if (active) colors.onPrimary else colors.icon, tween(180), label = "headerBtnTint")
    Box(
        modifier = modifier
            .size(40.dp)
            .pressScale(onClick = onClick)
            .clip(shape)
            .background(bg)
            .border(1.dp, if (active) colors.primary else colors.cardBorder, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(20.dp))
    }
}

/** Кнопка обновления с плавным вращением во время загрузки. */
@Composable
fun RefreshIconButton(
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(13.dp)
    val rotation = if (busy) {
        val infinite = rememberInfiniteTransition(label = "refreshSpin")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Restart),
            label = "spinAngle",
        ).value
    } else 0f

    Box(
        modifier = modifier
            .size(40.dp)
            .pressScale(enabled = !busy, onClick = onClick)
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.cardBorder, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.Refresh,
            contentDescription = "Обновить",
            tint = if (busy) colors.primary else colors.icon,
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer { rotationZ = rotation },
        )
    }
}

/**
 * Кнопка уведомлений с iOS-бейджем: красный кружок с числом и обводкой в цвет фона.
 */
@Composable
fun NotificationBellButton(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(13.dp)
    val badgeText = if (count > 99) "99+" else "$count"

    Box(
        modifier = modifier.size(40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .pressScale(onClick = onClick)
                .clip(shape)
                .background(colors.card)
                .border(1.dp, colors.cardBorder, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (count > 0) Icons.Filled.Notifications else Icons.Outlined.Notifications,
                contentDescription = "Уведомления о пропусках",
                tint = if (count > 0) colors.title else colors.icon,
                modifier = Modifier.size(20.dp),
            )
        }

        AnimatedVisibility(
            visible = count > 0,
            enter = scaleIn(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) + fadeIn(tween(180)),
            exit = scaleOut(tween(150)) + fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 5.dp, y = (-5).dp),
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                    .clip(CircleShape)
                    .background(IosBadgeRed)
                    .border(2.dp, colors.background, CircleShape)
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = badgeText,
                    transitionSpec = {
                        (fadeIn(tween(160)) + scaleIn(initialScale = 0.85f)) togetherWith fadeOut(tween(110))
                    },
                    label = "badgeCount",
                ) { text ->
                    Text(
                        text = text,
                        color = Color.White,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 11.sp,
                    )
                }
            }
        }
    }
}

/** Компактный выбор группы: «IS-21 ˅». */
@Composable
fun GroupChip(group: String, groups: List<String>, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalAppColors.current
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .pressScale { open = true }
                .clip(shape)
                .background(colors.card)
                .border(1.dp, colors.cardBorder, shape)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Groups, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(group, color = colors.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Spacer(Modifier.width(2.dp))
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = colors.muted, modifier = Modifier.size(16.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            groups.forEach { item ->
                DropdownMenuItem(text = { Text(item) }, onClick = { onSelect(item); open = false })
            }
        }
    }
}

/** Маленькая «таблетка» с выпадающим списком, например «По риску ˅». */
@Composable
fun OptionChip(selected: String, options: List<String>, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalAppColors.current
    var open by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .pressScale { open = true }
                .clip(RoundedCornerShape(10.dp))
                .background(colors.soft)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(selected, color = colors.title, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(3.dp))
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = colors.muted, modifier = Modifier.size(16.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { item ->
                DropdownMenuItem(text = { Text(item) }, onClick = { onSelect(item); open = false })
            }
        }
    }
}

/** Круглый аватар с инициалами. */
@Composable
fun Avatar(initials: String, background: Color, foreground: Color, size: Dp = 44.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, color = foreground, fontSize = (size.value * 0.34f).sp, fontWeight = FontWeight.Bold)
    }
}

/** Цвета аватара для студента без риска. */
@Composable
fun avatarColors(id: Int, risk: Risk = Risk.Low): Pair<Color, Color> {
    val colors = LocalAppColors.current
    return when (risk) {
        Risk.High -> colors.dangerSoft to colors.dangerText
        Risk.Medium -> colors.warningSoft to colors.warningText
        Risk.Low -> when (id % 4) {
            0 -> colors.successSoft to colors.successText
            1 -> (if (colors.isDark) Color(0xFF172540) else Color(0xFFEFF6FF)) to colors.primary
            2 -> colors.soft to colors.title
            else -> (if (colors.isDark) Color(0xFF211F3F) else Color(0xFFF3F0FF)) to
                (if (colors.isDark) Color(0xFFA78BFA) else Color(0xFF6D28D9))
        }
    }
}

/**
 * Горизонтальная полоска прогресса: один drawBehind без вложенных Box.
 */
@Composable
fun ProgressBar(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    animated: Boolean = false,
) {
    val track = LocalAppColors.current.track
    val target = fraction.coerceIn(0f, 1f)
    val value = if (animated) {
        animateFloatAsState(
            targetValue = target,
            animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            label = "progressBar",
        ).value
    } else target

    Spacer(
        modifier = modifier
            .height(height)
            .drawBehind {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(color = track, cornerRadius = radius)
                if (value > 0f) {
                    drawRoundRect(
                        color = color,
                        size = Size(size.width * value, size.height),
                        cornerRadius = radius,
                    )
                }
            },
    )
}

/** Цветная метка: «Высокий», «Низкий» и т. п. */
@Composable
fun Badge(text: String, foreground: Color, background: Color) {
    Text(
        text = text,
        color = foreground,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Цвет процента посещаемости. */
@Composable
fun percentColor(percent: Int): Color {
    val colors = LocalAppColors.current
    return when {
        percent >= 80 -> colors.successText
        percent >= 60 -> colors.warningText
        else -> colors.dangerText
    }
}

/** Цвет заполнения полоски по проценту. */
@Composable
fun percentBarColor(percent: Int): Color {
    val colors = LocalAppColors.current
    return when {
        percent >= 80 -> colors.success
        percent >= 60 -> colors.warning
        else -> colors.danger
    }
}

/** Нажимаемый фон без «волны». */
@Composable
fun Modifier.plainClickable(onClick: () -> Unit): Modifier =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)

/** Пустой блок-обёртка для центрирования содержимого. */
@Composable
fun CenterBox(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier = modifier, contentAlignment = Alignment.Center, content = content)
}

/** Форматирует score (0..1) для отображения в интерфейсе, например «0.58». */
fun formatRiskScore(score: Double?): String? =
    score?.let { String.format(java.util.Locale.US, "%.2f", it) }

/** Форматирует ISO-дату расчёта риска в локальное время «dd.MM HH:mm». */
fun formatCalculatedAt(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    return runCatching {
        val instant = java.time.OffsetDateTime.parse(iso).toInstant()
        val local = instant.atZone(java.time.ZoneId.systemDefault())
        local.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm", java.util.Locale.forLanguageTag("ru")))
    }.getOrElse {
        runCatching {
            val instant = java.time.Instant.parse(iso)
            val local = instant.atZone(java.time.ZoneId.systemDefault())
            local.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm", java.util.Locale.forLanguageTag("ru")))
        }.getOrNull()
    }
}
