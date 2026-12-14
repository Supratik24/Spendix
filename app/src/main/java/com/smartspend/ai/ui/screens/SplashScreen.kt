package com.smartspend.ai.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartspend.ai.R
import com.smartspend.ai.i18n.tr
import com.smartspend.ai.ui.theme.isAppDark
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Opening screen. It begins exactly like Android's launch screen (plain background, logo
 * centred at the same size) so the hand-off is invisible, then blooms into the app's look.
 */
@Composable
fun SplashScreen(onSplashFinished: () -> Unit) {
    val dark = isAppDark()
    val base = if (dark) Color(0xFF060709) else Color(0xFFECEBE8)
    val ink = if (dark) Color.White else Color(0xFF09090B)
    val muted = if (dark) Color(0xFFD4D4DB) else Color(0xFF4B4B55)
    val accent = Color(0xFFE0955A)   // the logo's orange
    val accent2 = Color(0xFF5B86B8)  // the logo's blue

    val glow = remember { Animatable(0f) }      // background bloom
    val lift = remember { Animatable(0f) }      // logo moves up and settles
    val text = remember { Animatable(0f) }      // wordmark reveal, 0..1 across letters
    val exit = remember { Animatable(0f) }      // fade into the app
    val spin = rememberInfiniteTransition(label = "spin")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "angle")
    val sweep by spin.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing)), label = "bar")

    LaunchedEffect(Unit) {
        launch { glow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
        delay(150)
        launch { lift.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 140f)) }
        delay(250)
        text.animateTo(1f, tween(650, easing = LinearOutSlowInEasing))
        delay(500)
        exit.animateTo(1f, tween(320, easing = FastOutLinearInEasing))
        onSplashFinished()
    }

    val name = "Spendix"
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = 1f - exit.value
                val s = 1f + 0.04f * exit.value
                scaleX = s; scaleY = s
            }
            .drawBehind {
                drawRect(base)
                val g = glow.value
                val w = size.width; val h = size.height
                fun bloom(c: Color, a: Float, cx: Float, cy: Float, r: Float) = drawRect(
                    Brush.radialGradient(listOf(c.copy(alpha = a * g), c.copy(alpha = 0f)), center = Offset(w * cx, h * cy), radius = w * r)
                )
                if (dark) {
                    bloom(Color(0xFF3A4D72), 0.8f, 0.05f, 0.02f, 1.15f)
                    bloom(Color(0xFF5B4030), 0.7f, 1.0f, 0.92f, 1.2f)
                } else {
                    bloom(Color(0xFFD5DEF3), 1f, 0.05f, 0.02f, 1.15f)
                    bloom(Color(0xFFF4DFD0), 1f, 1.0f, 0.95f, 1.2f)
                }
            }
            .semantics { contentDescription = tr("Spendix is opening") },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Logo with a soft halo and a light ring that sweeps around it
            Box(
                Modifier.size(180.dp).graphicsLayer {
                    translationY = -36.dp.toPx() * lift.value
                    val s = 1f - 0.12f * lift.value
                    scaleX = s; scaleY = s
                },
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val g = glow.value
                    drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.28f * g), accent2.copy(alpha = 0.10f * g), Color.Transparent)), radius = size.minDimension / 2)
                    val inset = 18.dp.toPx()
                    rotate(angle) {
                        drawArc(
                            Brush.sweepGradient(listOf(Color.Transparent, accent2.copy(alpha = 0.0f), accent2.copy(alpha = 0.7f * g), accent.copy(alpha = 0.9f * g), Color.Transparent)),
                            startAngle = 0f, sweepAngle = 300f, useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
                Image(
                    painter = painterResource(if (dark) R.drawable.spendix_mark_dark else R.drawable.spendix_mark),
                    contentDescription = null,
                    modifier = Modifier.size(100.dp)
                )
            }

            // Wordmark: letters rise in one after another
            Row(Modifier.graphicsLayer { translationY = -20.dp.toPx() }) {
                name.forEachIndexed { i, ch ->
                    val p = ((text.value * (name.length + 2)) - i).coerceIn(0f, 1f)
                    Text(
                        ch.toString(),
                        color = ink,
                        fontSize = 40.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.5).sp,
                        modifier = Modifier.graphicsLayer {
                            alpha = p
                            translationY = 14.dp.toPx() * (1f - p)
                        }
                    )
                }
            }
            Text(
                tr("Know where every rupee goes"),
                color = muted,
                fontSize = 14.sp,
                letterSpacing = 0.3.sp,
                modifier = Modifier.graphicsLayer {
                    translationY = -12.dp.toPx()
                    alpha = ((text.value - 0.55f) / 0.45f).coerceIn(0f, 1f)
                }
            )
        }

        // Slim loading bar near the bottom
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp)
                .size(width = 72.dp, height = 3.dp).clip(RoundedCornerShape(2.dp))
                .background(ink.copy(alpha = 0.12f * glow.value))
        ) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(0.4f)
                    .graphicsLayer { translationX = (sweep * 1.6f - 0.4f) * 72.dp.toPx(); alpha = glow.value }
                    .clip(RoundedCornerShape(2.dp))
                    .background(Brush.horizontalGradient(listOf(accent2, accent)))
            )
        }
    }
}
