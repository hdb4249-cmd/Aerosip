package com.example.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * A highly polished, bespoke AeroSIP Logo drawn dynamically using Canvas.
 * Blends flight/wings (the aerodynamic fold) and SIP VoIP communication (expanding signal ripples).
 */
@Composable
fun AeroSipLogo(
    modifier: Modifier = Modifier,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.secondary,
    isAnimated: Boolean = true
) {
    val infiniteTransition = rememberInfiniteTransition(label = "logoPulse")
    
    // Scale pulse for the main wing
    val scalePulse by if (isAnimated) {
        infiniteTransition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "scale"
        )
    } else {
        remember { mutableStateOf(1f) }
    }

    // Signal broadcast ripples progress
    val rippleProgress by if (isAnimated) {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ripple"
        )
    } else {
        remember { mutableStateOf(0.4f) }
    }

    Box(
        modifier = modifier
            .scale(scalePulse)
            .aspectRatio(1f),
        contentAlignment = Alignment.Center
    ) {
        // Glowing Background Halo
        Box(
            modifier = Modifier
                .fillMaxSize(0.7f)
                .blur(24.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.25f),
                            secondaryColor.copy(alpha = 0.05f),
                            Color.Transparent
                        )
                    ),
                    shape = CircleShape
                )
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            val center = Offset(width / 2f, height / 2f)

            // Dynamic scaling for safe drawing
            val scale = width.coerceAtMost(height)

            // Draw VoIP Broadcast Ripples emanating from the top-right nose
            // Nose coordinate of the aerodynamic wing is at: (width * 0.72f, height * 0.28f)
            val noseX = width * 0.72f
            val noseY = height * 0.28f

            val baseRippleRadius = scale * 0.08f
            val maxRippleRadius = scale * 0.32f

            // Three phased ripples
            for (i in 0..2) {
                val phaseProgress = (rippleProgress + i / 3f) % 1f
                val radius = baseRippleRadius + (maxRippleRadius - baseRippleRadius) * phaseProgress
                val alpha = (1f - phaseProgress) * 0.7f

                // Draw an arc representing a communication signal wave pointing towards top-right
                // Angle centered around -45 degrees (top-right diagonal), sweep is 65 degrees
                drawArc(
                    color = secondaryColor.copy(alpha = alpha),
                    startAngle = -75f,
                    sweepAngle = 60f,
                    useCenter = false,
                    topLeft = Offset(noseX - radius, noseY - radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width = scale * 0.024f, cap = StrokeCap.Round)
                )
            }

            // Draw Aerodynamic origami-style airplane/wing representing swift "Aero" packets
            // We split it into two folds to create visual 3D shading: Left main flap and Right under-flap.
            
            // Coordinates of the wing:
            // Nose: (width * 0.70f, height * 0.30f)
            // Left Tip: (width * 0.18f, height * 0.65f)
            // Tail Base: (width * 0.48f, height * 0.52f)
            // Right Tip: (width * 0.58f, height * 0.82f)

            val pNose = Offset(width * 0.70f, height * 0.30f)
            val pLeftTip = Offset(width * 0.18f, height * 0.65f)
            val pTail = Offset(width * 0.48f, height * 0.52f)
            val pRightTip = Offset(width * 0.58f, height * 0.82f)

            // 1. Left Main Wing Fold (Primary vibrant gradient)
            val leftWingPath = Path().apply {
                moveTo(pNose.x, pNose.y)
                lineTo(pLeftTip.x, pLeftTip.y)
                lineTo(pTail.x, pTail.y)
                close()
            }
            drawPath(
                path = leftWingPath,
                brush = Brush.linearGradient(
                    colors = listOf(primaryColor, primaryColor.copy(alpha = 0.85f)),
                    start = pLeftTip,
                    end = pNose
                )
            )

            // 2. Right Wing Fold (Secondary color shading with depth)
            val rightWingPath = Path().apply {
                moveTo(pNose.x, pNose.y)
                lineTo(pTail.x, pTail.y)
                lineTo(pRightTip.x, pRightTip.y)
                close()
            }
            drawPath(
                path = rightWingPath,
                brush = Brush.linearGradient(
                    colors = listOf(secondaryColor, secondaryColor.copy(alpha = 0.75f)),
                    start = pTail,
                    end = pNose
                )
            )

            // 3. Central Fold highlight crease (Gives sharp futuristic physical 3D crease line)
            drawLine(
                color = Color.White.copy(alpha = 0.45f),
                start = pTail,
                end = pNose,
                strokeWidth = scale * 0.008f,
                cap = StrokeCap.Round
            )

            // 4. Subtle decorative communication dots on the signal path
            drawCircle(
                color = primaryColor,
                radius = scale * 0.016f,
                center = pNose
            )
        }
    }
}

/**
 * Gorgeous entry loading animation screen representing startup.
 */
@Composable
fun SplashScreen(
    modifier: Modifier = Modifier,
    onAnimationFinished: () -> Unit
) {
    var startProgress by remember { mutableStateOf(false) }
    var currentProgress by remember { mutableStateOf(0f) }

    LaunchedEffect(Unit) {
        startProgress = true
        // Animate progression smoothly over 1.9 seconds
        val duration = 1900
        val intervals = 40
        val step = 1f / intervals
        for (i in 1..intervals) {
            delay((duration / intervals).toLong())
            currentProgress = i * step
        }
        onAnimationFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0F172A), // Slate 900
                        Color(0xFF030712)  // Gray 950 dark space
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Futuristic background matrix accent lines
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height

            // Diagonal architectural grid lines in dark slate blue
            val lineColor = Color(0xFF1E293B).copy(alpha = 0.35f)
            val strokeWidth = 1.dp.toPx()

            for (i in 0..8) {
                val offset = i * (width / 8f)
                drawLine(
                    color = lineColor,
                    start = Offset(offset, 0f),
                    end = Offset(width, height - offset),
                    strokeWidth = strokeWidth
                )
                drawLine(
                    color = lineColor,
                    start = Offset(0f, offset),
                    end = Offset(width - offset, height),
                    strokeWidth = strokeWidth
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp)
        ) {
            // Animated bespoke vector Logo
            AeroSipLogo(
                modifier = Modifier
                    .size(150.dp)
                    .padding(8.dp),
                primaryColor = Color(0xFF38BDF8),   // Vibrant Cyber Sky Blue
                secondaryColor = Color(0xFF818CF8), // Deep Indigo Blue
                isAnimated = true
            )

            Spacer(modifier = Modifier.height(28.dp))

            // Brand Typography Headings
            Text(
                text = "A E R O S I P",
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 6.sp,
                fontFamily = FontFamily.SansSerif
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "SECURE DECENTRALIZED SIP CLIENT",
                color = Color(0xFF94A3B8), // Muted slate text
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )

            Spacer(modifier = Modifier.height(48.dp))

            // Sleek Loading linear tracker and diagnostics summary
            Box(
                modifier = Modifier
                    .width(180.dp)
                    .height(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LinearProgressIndicator(
                        progress = { currentProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = Color(0xFF38BDF8),
                        trackColor = Color(0xFF334155) // Dark slate track
                    )
                    
                    Spacer(modifier = Modifier.height(8.dp))

                    val statusMsg = when {
                        currentProgress < 0.35f -> "Initializing SIP core daemon..."
                        currentProgress < 0.70f -> "Loading SQLite secure state database..."
                        else -> "Checking secure DNS whitelists..."
                    }
                    Text(
                        text = statusMsg,
                        color = Color(0xFF64748B),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.5.sp
                    )
                }
            }
        }

        // Bottom Brand Security Badge
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
                .alpha(0.6f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(Color(0xFF10B981), shape = CircleShape) // Green live node dot
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "STANDALONE VOIP STANDARD ENVIRONMENT",
                color = Color(0xFF64748B),
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }
    }
}
