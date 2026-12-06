package com.mizan.screenguard.ui

import android.widget.ImageView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.ui.theme.MizanCard
import com.mizan.screenguard.ui.theme.MizanEmerald
import com.mizan.screenguard.ui.theme.MizanGold
import com.mizan.screenguard.ui.theme.MizanLine
import com.mizan.screenguard.ui.theme.MizanMuted
import com.mizan.screenguard.ui.theme.MizanRed
import com.mizan.screenguard.ui.theme.MizanSurface
import com.mizan.screenguard.ui.theme.MizanText

@Composable
fun MizanCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MizanSurface,
    borderColor: Color? = null,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = RoundedCornerShape(20.dp),
        border = borderColor?.let { androidx.compose.foundation.BorderStroke(1.dp, it) }
    ) {
        Box(Modifier.fillMaxWidth().padding(16.dp)) { content() }
    }
}

@Composable
fun SectionHeader(title: String, subtitle: String? = null, emoji: String? = null) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (emoji != null) {
                Text(emoji, fontSize = 18.sp)
                Spacer(Modifier.size(8.dp))
            }
            Text(title, color = MizanText, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, color = MizanMuted, fontSize = 12.sp)
        }
    }
}

@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun PermissionRow(
    label: String,
    description: String,
    enabled: Boolean,
    actionLabel: String = "فتح",
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = MizanText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Spacer(Modifier.height(2.dp))
            Text(description, color = MizanMuted, fontSize = 11.sp)
        }
        Spacer(Modifier.size(10.dp))
        StatusPill(
            text = if (enabled) "مفعّلة" else actionLabel,
            color = if (enabled) MizanEmerald else MizanGold
        )
    }
}

@Composable
fun MetricTile(label: String, value: String, accent: Color = MizanEmerald, modifier: Modifier = Modifier) {
    MizanCard(modifier = modifier, containerColor = MizanCard) {
        Column {
            Text(value, color = accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(label, color = MizanMuted, fontSize = 12.sp)
        }
    }
}

@Composable
fun BudgetRing(
    usedSeconds: Long,
    limitMinutes: Int,
    armed: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 188.dp,
    centerTitle: String,
    centerSubtitle: String
) {
    val fraction = if (!armed) 0f else
        (usedSeconds.toFloat() / (limitMinutes.coerceAtLeast(1) * 60f)).coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(500),
        label = "budget"
    )
    val ringColor = when {
        !armed -> MizanMuted
        fraction >= 1f -> MizanRed
        fraction >= 0.8f -> MizanGold
        else -> MizanEmerald
    }
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 16.dp.toPx()
            val arcSize = androidx.compose.ui.geometry.Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(
                color = MizanLine,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (animated > 0f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(centerTitle, color = MizanText, fontWeight = FontWeight.Bold, fontSize = 22.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(2.dp))
            Text(centerSubtitle, color = MizanMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun AppIcon(packageName: String, size: Dp = 44.dp) {
    val context = LocalContext.current
    val icon = remember(packageName) {
        runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()
    }
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(MizanCard),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        setImageDrawable(icon)
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                    }
                },
                modifier = Modifier.size(size - 8.dp)
            )
        } else {
            Text(packageName.take(1).uppercase(), color = MizanEmerald, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun CategoryChip(
    label: String,
    selected: Boolean,
    accent: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { Text(label, fontSize = 12.sp) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = accent.copy(alpha = 0.22f),
            selectedLabelColor = accent,
            containerColor = MizanCard,
            labelColor = MizanMuted
        )
    )
}

@Composable
fun EmptyState(message: String, emoji: String = "🌙") {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(emoji, fontSize = 32.sp)
        Spacer(Modifier.height(8.dp))
        Text(message, color = MizanMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

fun AppCategory.label(): String = when (this) {
    AppCategory.USEFUL -> "مفيد"
    AppCategory.NEUTRAL -> "محايد"
    AppCategory.DISTRACTING -> "مشتّت"
}

fun AppCategory.color(): Color = when (this) {
    AppCategory.USEFUL -> MizanEmerald
    AppCategory.NEUTRAL -> MizanMuted
    AppCategory.DISTRACTING -> MizanGold
}

fun AppCategory.emoji(): String = when (this) {
    AppCategory.USEFUL -> "✅"
    AppCategory.NEUTRAL -> "⚖️"
    AppCategory.DISTRACTING -> "⚠️"
}

fun formatLongDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    return if (hours > 0) "$hours س $minutes د" else "$minutes د"
}

@Composable
fun DividerLine() {
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MizanLine)
    )
}
