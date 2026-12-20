package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voip.CallQualityStats
import java.util.Locale

enum class CallHealthTier(val label: String, val color: Color) {
    EXCELLENT("Excellent", Color(0xFF10B981)),
    GOOD("Good", Color(0xFF3B82F6)),
    FAIR("Fair", Color(0xFFF59E0B)),
    POOR("Poor", Color(0xFFEF4444))
}

fun classifyCallHealth(stats: CallQualityStats): CallHealthTier {
    return when {
        stats.packetLossPct >= 3.0f || stats.jitterMs >= 45.0f || stats.roundTripTimeMs >= 250.0f -> CallHealthTier.POOR
        stats.packetLossPct >= 1.0f || stats.jitterMs >= 25.0f || stats.roundTripTimeMs >= 150.0f -> CallHealthTier.FAIR
        stats.packetLossPct > 0.2f || stats.jitterMs >= 10.0f || stats.roundTripTimeMs >= 60.0f -> CallHealthTier.GOOD
        else -> CallHealthTier.EXCELLENT
    }
}

/**
 * Simplified real-time active-call diagnostics overlay displaying Latency (RTT),
 * Jitter, and Packet Loss via synchronized sparkline charts + plain-language health pill.
 */
@Composable
fun CallDiagnosticsChartOverlay(
    latestStats: CallQualityStats,
    history: List<CallQualityStats>,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(true) }
    val isMeasuring = remember(latestStats) {
        latestStats.codec == "N/A" || latestStats.mosRating <= 0f
    }
    val health = remember(latestStats) { classifyCallHealth(latestStats) }
    val statusColor = if (isMeasuring) MaterialTheme.colorScheme.onSurfaceVariant else health.color
    val statusLabel = if (isMeasuring) "Measuring..." else health.label
    val samples = remember(latestStats, history) {
        if (history.isEmpty()) listOf(latestStats) else history
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("call_diagnostics_overlay"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Simplified Health Summary Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .testTag("toggle_call_charts_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Default.NetworkCheck,
                        contentDescription = "Call Signal Quality",
                        tint = statusColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text(
                            text = "Call Signal: $statusLabel",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isMeasuring) {
                                "Measuring RTT • Jitter • Loss"
                            } else {
                                "${latestStats.roundTripTimeMs.toInt()}ms RTT • ${String.format(Locale.US, "%.1f", latestStats.jitterMs)}ms Jitter • ${String.format(Locale.US, "%.1f", latestStats.packetLossPct)}% Loss"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse live charts" else "Expand live charts",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DiagnosticSparklineCard(
                            title = "Latency",
                            valueText = if (isMeasuring) "—" else "${latestStats.roundTripTimeMs.toInt()} ms",
                            values = samples.map { it.roundTripTimeMs },
                            maxAxisValue = 250f,
                            thresholdValue = 150f,
                            lineColor = Color(0xFF3B82F6),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chart_latency")
                        )
                        DiagnosticSparklineCard(
                            title = "Jitter",
                            valueText = if (isMeasuring) "—" else "${String.format(Locale.US, "%.1f", latestStats.jitterMs)} ms",
                            values = samples.map { it.jitterMs },
                            maxAxisValue = 60f,
                            thresholdValue = 25f,
                            lineColor = Color(0xFF10B981),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chart_jitter")
                        )
                        DiagnosticSparklineCard(
                            title = "Packet Loss",
                            valueText = if (isMeasuring) "—" else "${String.format(Locale.US, "%.1f", latestStats.packetLossPct)}%",
                            values = samples.map { it.packetLossPct },
                            maxAxisValue = 5f,
                            thresholdValue = 1f,
                            lineColor = if (latestStats.packetLossPct >= 1f) Color(0xFFEF4444) else Color(0xFFF59E0B),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chart_packet_loss")
                        )
                    }

                    // Compact technical footer
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${latestStats.codec} • ${latestStats.encryption}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        val mosText = if (isMeasuring) "MOS —" else "MOS ${String.format(Locale.US, "%.1f", latestStats.mosRating)}"
                        Text(
                            text = "$mosText • ${latestStats.bitrateKbps.toInt()} kbps",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticSparklineCard(
    title: String,
    valueText: String,
    values: List<Float>,
    maxAxisValue: Float,
    thresholdValue: Float,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Text(
                text = title,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = valueText,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(6.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
            ) {
                val width = size.width
                val height = size.height
                if (width <= 0f || height <= 0f) return@Canvas

                val effectiveMax = maxOf(maxAxisValue, (values.maxOrNull() ?: 0f) * 1.15f).coerceAtLeast(1f)
                val thresholdY = height - ((thresholdValue / effectiveMax).coerceIn(0f, 1f) * height)

                // Dashed warning threshold guide
                drawLine(
                    color = Color.Gray.copy(alpha = 0.35f),
                    start = Offset(0f, thresholdY),
                    end = Offset(width, thresholdY),
                    strokeWidth = 1.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                )

                val points = if (values.size == 1) listOf(values.first(), values.first()) else values
                val stepX = width / (points.size - 1).coerceAtLeast(1)

                val linePath = Path()
                val fillPath = Path()

                points.forEachIndexed { index, raw ->
                    val x = index * stepX
                    val norm = (raw / effectiveMax).coerceIn(0f, 1f)
                    val y = (height - 3f) - norm * (height - 6f)
                    if (index == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, height)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                    if (index == points.lastIndex) {
                        fillPath.lineTo(x, height)
                        fillPath.close()
                    }
                }

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            lineColor.copy(alpha = 0.28f),
                            lineColor.copy(alpha = 0.02f)
                        )
                    )
                )

                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                // Latest sample dot
                val lastVal = (points.last() / effectiveMax).coerceIn(0f, 1f)
                val lastY = (height - 3f) - lastVal * (height - 6f)
                drawCircle(
                    color = lineColor,
                    radius = 4.2f,
                    center = Offset(width, lastY)
                )
            }
        }
    }
}
