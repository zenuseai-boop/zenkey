package com.prismkey.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.runtime.State
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val FlowViolet = Color(0xFF7C3AED)
private val FlowPurple = Color(0xFFA855F7)
private val FlowBlue = Color(0xFF3B82F6)
private val FlowMagenta = Color(0xFFD946EF)
private val FlowDeep = Color(0xFF4C1D95)

/**
 * "AI is working" glow for the Text Preview pill: soft purple / blue light that drifts and flows
 * across the pill while [active], then fades out smoothly when it turns false.
 * Draw order: put it right after the pill's background so it is clipped to the pill shape.
 */
@Composable
fun Modifier.aiFlowGlow(active: Boolean): Modifier {
    val alpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(if (active) 320 else 750),
        label = "aiFlowAlpha"
    )
    // the clock only runs while the glow is visible (also during the fade-out)
    val clock: State<Float>? = if (active || alpha > 0.01f) {
        rememberInfiniteTransition(label = "aiFlow").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart),
            label = "aiFlowClock"
        )
    } else null
    if (clock == null) return this
    return this.drawBehind {
        val a = alpha
        if (a <= 0.01f) return@drawBehind
        val t = clock.value * (2.0 * PI).toFloat()
        val w = size.width
        val h = size.height

        // base: a colour band that slides along the pill
        val shift = clock.value * w * 2f
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(FlowDeep, FlowViolet, FlowBlue, FlowPurple, FlowDeep),
                start = Offset(-shift, 0f),
                end = Offset(w - shift, h * 0.6f),
                tileMode = TileMode.Mirror
            ),
            alpha = 0.78f * a
        )
        // light blobs that wander around, like the soft clouds in the glossy button
        val blobs = listOf(
            Triple(FlowMagenta, 0.0f, 1.0f),
            Triple(FlowBlue, 2.1f, 1.3f),
            Triple(FlowPurple, 4.2f, 0.8f)
        )
        blobs.forEach { (c, ph, sp) ->
            val cx = w * (0.5f + 0.46f * sin(t * sp + ph))
            val cy = h * (0.5f + 0.38f * cos(t * sp * 1.4f + ph))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(c.copy(alpha = 0.85f * a), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = h * 1.25f
                ),
                radius = h * 1.25f,
                center = Offset(cx, cy)
            )
        }
        // thin bright highlight on the upper edge for the glass feel
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.22f * a), Color.Transparent),
                endY = h * 0.5f
            )
        )
    }
}
