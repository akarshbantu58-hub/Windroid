package com.example.ui.components

import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.CheckStatus
import com.example.domain.model.EngineConnectionState
import com.example.domain.model.VmPowerState
import com.example.ui.theme.LocalWindroidColors
import java.util.Locale

/**
 * Full-bleed ambient Liquid Glass mesh backdrop with softly drifting luminous orbs.
 * Translucent glass panels above this layer naturally refract depth and color.
 */
@Composable
fun LiquidGlassBackdrop(modifier: Modifier = Modifier) {
    val semantic = LocalWindroidColors.current
    val transition = rememberInfiniteTransition(label = "liquid_orbs")
    val driftA by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "driftA"
    )
    val driftB by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 19000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "driftB"
    )

    val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(48.dp)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(blurModifier)
        ) {
            val w = size.width
            val h = size.height

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(semantic.orbPrimary, Color.Transparent),
                    center = Offset(w * (0.18f + 0.14f * driftA), h * (0.16f + 0.08f * driftB)),
                    radius = w * 0.65f
                ),
                center = Offset(w * (0.18f + 0.14f * driftA), h * (0.16f + 0.08f * driftB)),
                radius = w * 0.65f
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(semantic.orbSecondary, Color.Transparent),
                    center = Offset(w * (0.85f - 0.18f * driftB), h * (0.42f + 0.12f * driftA)),
                    radius = w * 0.58f
                ),
                center = Offset(w * (0.85f - 0.18f * driftB), h * (0.42f + 0.12f * driftA)),
                radius = w * 0.58f
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(semantic.orbTertiary, Color.Transparent),
                    center = Offset(w * (0.35f + 0.25f * driftA), h * (0.85f - 0.10f * driftB)),
                    radius = w * 0.60f
                ),
                center = Offset(w * (0.35f + 0.25f * driftA), h * (0.85f - 0.10f * driftB)),
                radius = w * 0.60f
            )
        }
    }
}

@Composable
fun FluentCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    borderColor: Color? = null,
    shape: Shape = MaterialTheme.shapes.medium,
    content: @Composable ColumnScope.() -> Unit
) {
    val semantic = LocalWindroidColors.current
    val bg = if (elevated) semantic.cardElevated else semantic.cardSurface
    val borderBrush = if (borderColor != null) {
        Brush.linearGradient(listOf(borderColor, borderColor.copy(alpha = 0.35f)))
    } else {
        Brush.linearGradient(listOf(semantic.glassRimTopLeft, semantic.glassRimBottomRight))
    }

    Surface(
        modifier = modifier,
        shape = shape,
        color = bg,
        border = BorderStroke(1.dp, borderBrush),
        shadowElevation = if (elevated) 10.dp else 4.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(semantic.glassSheenTop, semantic.glassSheenBottom)
                    )
                )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                content = content
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.32f))
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(6.dp)
                        .size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun VmStateBadge(
    powerState: VmPowerState,
    modifier: Modifier = Modifier
) {
    val semantic = LocalWindroidColors.current
    val (color, label) = when (powerState) {
        VmPowerState.STOPPED -> semantic.neutral to "Stopped"
        VmPowerState.STARTING -> MaterialTheme.colorScheme.primary to "Starting"
        VmPowerState.RUNNING -> semantic.success to "Running"
        VmPowerState.PAUSED -> semantic.warning to "Paused"
        VmPowerState.ERROR -> semantic.error to "Error"
    }
    StatusPill(label = label, accent = color, modifier = modifier)
}

@Composable
fun EngineConnectionBadge(
    connectionState: EngineConnectionState,
    modifier: Modifier = Modifier
) {
    val semantic = LocalWindroidColors.current
    val (color, label) = when (connectionState) {
        EngineConnectionState.DISCONNECTED -> semantic.warning to "Engine Disconnected"
        EngineConnectionState.READY -> MaterialTheme.colorScheme.primary to "Engine Ready"
        EngineConnectionState.ACTIVE -> semantic.success to "Engine Active"
        EngineConnectionState.FAULTED -> semantic.error to "Engine Fault"
    }
    StatusPill(label = label, accent = color, modifier = modifier)
}

@Composable
fun StatusPill(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(listOf(Color.White.copy(alpha = 0.35f), accent.copy(alpha = 0.45f)))
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(7.dp),
                shape = CircleShape,
                color = accent
            ) {}
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun MetricProgressBar(
    label: String,
    valueText: String,
    progress: Float,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    LiquidGlassProgressBar(
        label = label,
        progress = progress,
        accentColor = accentColor,
        detailText = valueText,
        showPercentageBadge = false,
        modifier = modifier
    )
}

/**
 * Premium Liquid Glass animated determinate progress bar featuring spring-interpolated fill,
 * traveling specular shimmer highlight, glass rim border, and glowing leading-edge pulse.
 */
@Composable
fun LiquidGlassProgressBar(
    label: String,
    progress: Float,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.tertiary,
    detailText: String? = null,
    showPercentageBadge: Boolean = true
) {
    val semantic = LocalWindroidColors.current
    val clamped = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 240f),
        label = "liquid_progress_fill"
    )
    val transition = rememberInfiniteTransition(label = "liquid_progress_shimmer")
    val shimmerOffset by transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1700, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_x"
    )
    val tipPulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "tip_pulse"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            if (showPercentageBadge) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accentColor.copy(alpha = 0.18f),
                    border = BorderStroke(
                        1.dp,
                        Brush.linearGradient(listOf(semantic.glassRimTopLeft, accentColor.copy(alpha = 0.5f)))
                    )
                ) {
                    Text(
                        text = "${(animatedProgress * 100f).toInt().coerceIn(0, 100)}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                    )
                }
            } else if (!detailText.isNullOrBlank()) {
                Text(
                    text = detailText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(semantic.cardElevated)
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(semantic.glassRimTopLeft, semantic.glassRimBottomRight)
                    ),
                    shape = RoundedCornerShape(999.dp)
                )
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val radius = CornerRadius(h / 2f, h / 2f)

                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(semantic.glassSheenTop, semantic.glassSheenBottom)
                    ),
                    cornerRadius = radius
                )

                val fillW = (w * animatedProgress).coerceIn(0f, w)
                if (fillW > 2f) {
                    clipRect(left = 0f, top = 0f, right = fillW, bottom = h) {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = 0.85f),
                                    secondaryColor,
                                    accentColor
                                ),
                                startX = 0f,
                                endX = w.coerceAtLeast(1f)
                            ),
                            size = Size(fillW, h),
                            cornerRadius = radius
                        )

                        val bandW = w * 0.28f
                        val shimmerCenter = w * shimmerOffset
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.42f),
                                    Color.Transparent
                                ),
                                startX = shimmerCenter - bandW / 2f,
                                endX = shimmerCenter + bandW / 2f
                            ),
                            topLeft = Offset.Zero,
                            size = Size(fillW, h)
                        )

                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.55f),
                                    Color.Transparent
                                ),
                                startY = 0f,
                                endY = h * 0.52f
                            ),
                            topLeft = Offset(0f, 1f),
                            size = Size(fillW, h * 0.48f),
                            cornerRadius = radius
                        )
                    }

                    if (animatedProgress in 0.02f..0.99f) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = tipPulse * 0.85f),
                                    accentColor.copy(alpha = tipPulse * 0.45f),
                                    Color.Transparent
                                ),
                                center = Offset(fillW, h / 2f),
                                radius = h * 1.15f
                            ),
                            center = Offset(fillW, h / 2f),
                            radius = h * 1.15f
                        )
                    }
                }
            }
        }
        if (showPercentageBadge && !detailText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = detailText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Premium Liquid Glass indeterminate progress bar with a luminous traveling energy pill.
 */
@Composable
fun LiquidGlassIndeterminateBar(
    label: String,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.tertiary,
    detailText: String? = null
) {
    val semantic = LocalWindroidColors.current
    val transition = rememberInfiniteTransition(label = "liquid_indeterminate")
    val sweep by transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "indeterminate_sweep"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(7.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(semantic.cardElevated)
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(semantic.glassRimTopLeft, semantic.glassRimBottomRight)
                    ),
                    shape = RoundedCornerShape(999.dp)
                )
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val radius = CornerRadius(h / 2f, h / 2f)

                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(semantic.glassSheenTop, semantic.glassSheenBottom)
                    ),
                    cornerRadius = radius
                )

                val segmentW = w * 0.42f
                val center = w * sweep
                val startX = (center - segmentW / 2f).coerceIn(0f, w)
                val endX = (center + segmentW / 2f).coerceIn(0f, w)
                val drawW = (endX - startX).coerceAtLeast(0f)
                if (drawW > 2f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                accentColor,
                                Color.White.copy(alpha = 0.85f),
                                secondaryColor,
                                Color.Transparent
                            ),
                            startX = center - segmentW / 2f,
                            endX = center + segmentW / 2f
                        ),
                        topLeft = Offset(startX, 0f),
                        size = Size(drawW, h),
                        cornerRadius = radius
                    )
                }
            }
        }
        if (!detailText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = detailText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun AlertBanner(
    title: String,
    message: String,
    severity: CheckStatus,
    modifier: Modifier = Modifier
) {
    val semantic = LocalWindroidColors.current
    val (accent, icon) = when (severity) {
        CheckStatus.PASS -> semantic.success to Icons.Outlined.CheckCircle
        CheckStatus.WARN -> semantic.warning to Icons.Outlined.WarningAmber
        CheckStatus.FAIL -> semantic.error to Icons.Outlined.ErrorOutline
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(listOf(Color.White.copy(alpha = 0.28f), accent.copy(alpha = 0.45f)))
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = accent
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun InfoTipBanner(
    text: String,
    modifier: Modifier = Modifier
) {
    val semantic = LocalWindroidColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(
                listOf(semantic.glassRimTopLeft, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            )
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun ConfirmActionDialog(
    title: String,
    message: String,
    confirmLabel: String,
    isDestructive: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = LocalWindroidColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (semantic.isDark) Color(0xEB132038) else Color(0xF5FFFFFF),
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = if (isDestructive) semantic.error else MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("dialog_confirm_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dialog_cancel_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

fun formatBytesHuman(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}
