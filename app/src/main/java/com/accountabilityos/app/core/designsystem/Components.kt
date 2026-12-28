package com.accountabilityos.app.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

enum class PillTone {
    EMERALD,
    GOLD,
    TERRACOTTA,
    CRIMSON,
    SLATE,
    OUTLINE
}

@Composable
fun AccountabilityCard(
    modifier: Modifier = Modifier,
    containerColor: Color = PureCardWhite,
    borderColor: Color = CardHairlineBorder,
    topAccentColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.dp
    ) {
        Column {
            if (topAccentColor != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(topAccentColor)
                )
            }
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content
            )
        }
    }
}

@Composable
fun CircularIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    containerColor: Color = ForestEmeraldSoft,
    iconTint: Color = ForestEmerald,
    size: Dp = 42.dp,
    iconSize: Dp = 20.dp
) {
    Surface(
        modifier = modifier.size(size),
        shape = CircleShape,
        color = containerColor
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
fun StatusPillBadge(
    text: String,
    tone: PillTone = PillTone.EMERALD,
    modifier: Modifier = Modifier
) {
    val (bg, fg, border) = when (tone) {
        PillTone.EMERALD -> Triple(ForestEmeraldSoft, ForestEmeraldDark, Color.Transparent)
        PillTone.GOLD -> Triple(AntiqueGoldSoft, AntiqueGoldDark, Color.Transparent)
        PillTone.TERRACOTTA -> Triple(TerracottaSoft, TerracottaAlert, Color.Transparent)
        PillTone.CRIMSON -> Triple(CrimsonSoft, CrimsonDestructive, Color.Transparent)
        PillTone.SLATE -> Triple(MutedSlateSoft, WarmSlate, Color.Transparent)
        PillTone.OUTLINE -> Triple(PureCardWhite, WarmSlate, CardHairlineBorder)
    }

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = bg,
        border = if (border != Color.Transparent) BorderStroke(1.dp, border) else null
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun EmeraldPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = ForestEmerald,
            contentColor = Color.White
        )
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = Color.White
        )
    }
}

@Composable
fun SegmentedTabRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        color = MintSurfaceTonal,
        border = BorderStroke(1.dp, CardHairlineBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (selected) ForestEmerald else Color.Transparent)
                        .clickable { onSelect(index) }
                        .padding(vertical = 9.dp, horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Color.White else WarmSlate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun ValidationWarningPopup(
    message: String?,
    onDismiss: () -> Unit
) {
    if (message == null) return
    val isBangla = com.accountabilityos.app.core.strings.LocalAppStrings.current.isBangla
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureCardWhite,
        title = {
            Text(
                text = if (isBangla) "⚠️ তথ্য অসম্পূর্ণ / সংশোধন করুন" else "⚠️ Check Missing Info",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = CrimsonDestructive
            )
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = CharcoalInk
            )
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = ForestEmerald)
            ) {
                Text(if (isBangla) "ঠিক আছে" else "OK", color = Color.White)
            }
        }
    )
}

@Composable
fun CircularThresholdGauge(
    percentage: Double,
    formattedPercent: String,
    thresholdPercent: Int = 80,
    size: Dp = 100.dp,
    strokeWidth: Dp = 9.dp,
    onDarkSurface: Boolean = false
) {
    val clamped = percentage.coerceIn(0.0, 100.0)
    val isSafe = clamped >= thresholdPercent.toDouble()
    val trackColor = if (onDarkSurface) HeroRingTrack else WarmSurfaceContainer
    val progressColor = when {
        onDarkSurface && isSafe -> HeroRingOnTarget
        onDarkSurface -> HeroRingBelowTarget
        isSafe -> ForestEmerald
        else -> CrimsonDestructive
    }
    val tickColor = if (onDarkSurface) Color.White.copy(alpha = 0.65f) else AntiqueGold
    val centerPctColor = if (onDarkSurface) Color.White else progressColor
    val centerSubColor = if (onDarkSurface) Color.White.copy(alpha = 0.82f) else AntiqueGoldDark

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f + 4.dp.toPx()
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)

            // Track ring
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Progress arc
            drawArc(
                color = progressColor,
                startAngle = -90f,
                sweepAngle = (360.0 * (clamped / 100.0)).toFloat(),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Threshold marker tick
            val angleRad = Math.toRadians((-90.0 + 360.0 * (thresholdPercent / 100.0)))
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = arcSize.width / 2f
            val innerR = radius - strokePx * 0.85f
            val outerR = radius + strokePx * 0.85f
            drawLine(
                color = tickColor,
                start = Offset(
                    x = center.x + (innerR * cos(angleRad)).toFloat(),
                    y = center.y + (innerR * sin(angleRad)).toFloat()
                ),
                end = Offset(
                    x = center.x + (outerR * cos(angleRad)).toFloat(),
                    y = center.y + (outerR * sin(angleRad)).toFloat()
                ),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val isBangla = com.accountabilityos.app.core.strings.LocalAppStrings.current.isBangla
            Text(
                text = formattedPercent,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = centerPctColor
            )
            Text(
                text = if (isBangla) "${thresholdPercent}% লক্ষ্য" else "${thresholdPercent}% Goal",
                style = MaterialTheme.typography.labelSmall,
                color = centerSubColor
            )
        }
    }
}
