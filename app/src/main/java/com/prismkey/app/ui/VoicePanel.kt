package com.prismkey.app.ui

import android.os.Build
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.State
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prismkey.app.engine.VoiceFx
import com.prismkey.app.engine.VoicePhase
import com.prismkey.app.engine.VoiceUi
import kotlin.math.PI
import kotlin.math.sin

private val WaveCyan = Color(0xFF4DE3FF)
private val WavePurple = Color(0xFFB08CFF)
private val WaveBlue = Color(0xFF9FC4FF)

/**
 * Replaces the keys while the mic is on: "Listening...", live waveform, ABC (back to keys),
 * big mic button (pause / resume), and the Voice Changer pill with its send arrow.
 */
@Composable
internal fun VoicePanel(
    height: Dp,
    voice: VoiceUi,
    text: Color,
    sub: Color,
    accent: Color,
    onAbc: () -> Unit,
    onToggle: () -> Unit,
    onEffect: (String) -> Unit,
    onSend: () -> Unit,
    onLang: (String) -> Unit = {},
    isMochi: Boolean = false,
    onVoiceToText: () -> Unit = {},
    onVoiceEnter: () -> Unit = {},
    onVoiceUndo: () -> Unit = {}
) {
    var menuOpen by remember { mutableStateOf(false) }
    var waveSize by remember { mutableStateOf(IntSize.Zero) }
    var wavePos by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var menuSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val active = voice.phase == VoicePhase.LISTENING || voice.phase == VoicePhase.RECORDING
    val level by animateFloatAsState(voice.level, tween(110), label = "voiceLevel")
    val amp by animateFloatAsState(if (active) 0.16f + level * 0.84f else 0.06f, tween(160), label = "voiceAmp")
    val inf = rememberInfiniteTransition(label = "voiceWave")
    val phase: Float by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing)),
        label = "voicePhase"
    )

    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1700, easing = LinearEasing)),
        label = "micPulse"
    )

    val vttOn = voice.voiceToTextMode
    val title = voice.message ?: when (voice.phase) {
        VoicePhase.LISTENING -> when {
            vttOn -> "မြန်မာလို ပြောပါ (Offline Auto စာရိုက်နေသည်...)"
            voice.offlineBurmese -> "မြန်မာလို ပြောပါ (Offline)..."
            else -> "Listening..."
        }
        VoicePhase.IDLE -> if (vttOn || voice.offlineBurmese) "Mic နှိပ်ပြီး မြန်မာလိုပြောပါ" else "Tap the mic to speak"
        VoicePhase.RECORDING -> "Recording  " + clock(voice.seconds) + "  ·  tap ➤ to send"
        VoicePhase.PROCESSING -> "Preparing voice message..."
    }
    val recording = voice.phase == VoicePhase.RECORDING
    val fxOn = voice.effect != "Normal"
    val chipBg = if (isMochi) Color.White.copy(alpha = 0.72f) else Color.Black.copy(alpha = 0.22f)
    val chipBorder = if (isMochi) Color.White.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.28f)

    Box(modifier = Modifier.fillMaxWidth().height(height).onSizeChanged { boxSize = it }) {
        // TOP-LEFT: Hands-free Burmese Voice-to-Text toggle pill
        val vttPress = rememberPress(0.92f)
        val vttShape = RoundedCornerShape(percent = 50)
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 6.dp, start = 8.dp)
                .graphicsLayer { scaleX = vttPress.scale.value; scaleY = vttPress.scale.value }
                .clip(vttShape)
                .background(
                    if (vttOn) Brush.horizontalGradient(listOf(Color(0xFF4DE3FF), Color(0xFFA78BFA)))
                    else Brush.horizontalGradient(listOf(chipBg, chipBg))
                )
                .border(
                    1.dp,
                    if (vttOn) Color.White.copy(alpha = 0.88f) else chipBorder,
                    vttShape
                )
                .clickable(interactionSource = vttPress.src, indication = null) { onVoiceToText() }
                .padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (vttOn && active) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF10B981).copy(alpha = 0.6f + 0.4f * (1f - pulse)))
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.GraphicEq,
                    contentDescription = "Voice to Text",
                    tint = if (vttOn) Color(0xFF161233) else text,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = if (vttOn) "Voice→Text • ON" else "Voice to Text",
                color = if (vttOn) Color(0xFF161233) else text,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }

        // TOP-RIGHT: language chip (မြန်မာ <-> English dictation)
        val isMy = voice.lang.startsWith("my")
        Text(
            text = if (isMy) "မြန်မာ ⇄ EN" else "EN ⇄ မြန်မာ",
            color = text,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 8.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(chipBg)
                .border(0.8.dp, chipBorder, RoundedCornerShape(percent = 50))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onLang(if (isMy) "en-US" else "my-MM") }
                .padding(horizontal = 10.dp, vertical = 5.dp)
        )
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(34.dp))
            Text(
                text = title,
                color = text,
                fontSize = if (vttOn) 14.5.sp else 16.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                val shown = voice.partial.ifBlank { voice.lastText }
                if (shown.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = if (voice.partial.isNotBlank()) shown.takeLast(36) else "✓ " + shown.takeLast(28),
                            color = if (voice.partial.isNotBlank()) text else sub,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (voice.partial.isBlank() && voice.lastText.isNotBlank()) {
                            Text(
                                text = "↺ ဖျက်",
                                color = text,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(percent = 50))
                                    .background(chipBg)
                                    .border(0.6.dp, chipBorder, RoundedCornerShape(percent = 50))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { onVoiceUndo() }
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                            if (vttOn) {
                                Text(
                                    text = "ပို့ရန် ↵",
                                    color = if (isMochi) Color(0xFF1F1547) else Color.White,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(percent = 50))
                                        .background(accent.copy(alpha = if (isMochi) 0.25f else 0.38f))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) { onVoiceEnter() }
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                } else if (vttOn) {
                    Text(
                        text = "လက်မအားချိန် မြန်မာလိုပြောလိုက်ရုံနဲ့ စာအလိုအလျောက်ရိုက်ပေးပါမယ်",
                        color = sub,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            WaveCanvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onGloballyPositioned { c ->
                        val pos = c.positionInParent()
                        val sz = c.size
                        if (waveSize != sz) waveSize = sz
                        if (wavePos != pos) wavePos = pos
                    },
                phaseOf = { phase },
                ampOf = { amp }
            )
            Box(modifier = Modifier.fillMaxWidth().height(70.dp)) {
                val abcPress = rememberPress(0.88f)
                Text(
                    text = "ABC",
                    color = text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .graphicsLayer { scaleX = abcPress.scale.value; scaleY = abcPress.scale.value }
                        .glassKey(RoundedCornerShape(percent = 50), abcPress.down.value)
                        .clickable(interactionSource = abcPress.src, indication = null) { onAbc() }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                )

                // big glass mic button: rotating glow ring, breathing pulse while listening, springy press
                val micPress = rememberPress(0.88f)
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(66.dp)
                        .graphicsLayer {
                            val sc = (1f + level * 0.08f) * micPress.scale.value
                            scaleX = sc
                            scaleY = sc
                        }
                        .drawBehind {
                            if (active) {
                                val r = size.minDimension / 2f
                                drawCircle(
                                    color = WaveCyan.copy(alpha = (1f - pulse) * 0.42f),
                                    radius = r * (1f + pulse * 0.55f)
                                )
                            }
                            if (micPress.down.value) {
                                drawCircle(color = WavePurple.copy(alpha = 0.30f), radius = size.minDimension / 2f * 1.22f)
                            }
                        }
                        .clickable(interactionSource = micPress.src, indication = null) { onToggle() },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer { rotationZ = if (active) phase * 57.29578f else 0f }
                            .clip(CircleShape)
                            .background(Brush.sweepGradient(listOf(WaveCyan, WavePurple, WaveCyan)))
                    )
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .background(Color(0xFF1B1830).copy(alpha = 0.55f), CircleShape)
                            .glassKey(CircleShape, micPress.down.value, tint = Color(0xFF8FB4FF)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Mic,
                            contentDescription = "Mic",
                            tint = if (active) WaveCyan else Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // Voice Changer pill (glass keycap): tap the label = presets, tap the arrow = send as voice message
                val pillShape = RoundedCornerShape(percent = 50)
                val labelPress = rememberPress(0.92f)
                val sendPress = rememberPress(0.82f)
                val lit = fxOn || recording
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .height(44.dp)
                        .glassKey(pillShape, labelPress.down.value || sendPress.down.value, tint = if (lit) accent else Color.White)
                        .border(if (lit) 1.2.dp else 0.dp, if (lit) accent else Color.Transparent, pillShape),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .graphicsLayer { scaleX = labelPress.scale.value; scaleY = labelPress.scale.value }
                            .clickable(interactionSource = labelPress.src, indication = null) { menuOpen = !menuOpen }
                            .padding(start = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RecordVoiceOver,
                            contentDescription = null,
                            tint = if (fxOn) accent else text,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (fxOn) voice.effect else "Voice Changer",
                            color = text,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Box(
                        modifier = Modifier
                            .padding(end = 4.dp, start = 2.dp)
                            .size(34.dp)
                            .graphicsLayer { scaleX = sendPress.scale.value; scaleY = sendPress.scale.value }
                            .then(
                                if (recording) Modifier.clip(CircleShape).background(accent)
                                else Modifier.glassKey(CircleShape, sendPress.down.value, strong = true)
                            )
                            .clickable(interactionSource = sendPress.src, indication = null) {
                                menuOpen = false
                                onSend()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Send,
                            contentDescription = "Send voice message",
                            tint = if (recording) Color(0xFF2B2622) else if (isMochi) text else Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }

        // preset menu: glass card that springs out of the pill
        AnimatedVisibility(
            visible = menuOpen,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 78.dp),
            enter = fadeIn(tween(140)) + scaleIn(
                initialScale = 0.78f,
                transformOrigin = TransformOrigin(1f, 1f),
                animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f)
            ),
            exit = fadeOut(tween(110)) + scaleOut(
                targetScale = 0.85f,
                transformOrigin = TransformOrigin(1f, 1f),
                animationSpec = tween(110)
            )
        ) {
            val menuShape = RoundedCornerShape(20.dp)
            val blurOk = Build.VERSION.SDK_INT >= 31 && waveSize.width > 0 && boxSize.width > 0 && menuSize.width > 0
            Box(
                modifier = Modifier
                    .onSizeChanged { menuSize = it }
                    .clip(menuShape)
                    .border(
                        0.8.dp,
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.50f), Color.White.copy(alpha = 0.16f))),
                        menuShape
                    )
            ) {
                // real glass blur: a blurred copy of the waveform is drawn behind the card (Android 12+)
                if (blurOk) {
                    val menuLeft = boxSize.width - menuSize.width
                    val menuTop = boxSize.height - with(density) { 78.dp.roundToPx() } - menuSize.height
                    Box(Modifier.matchParentSize().clipToBounds()) {
                        Box(
                            Modifier
                                .wrapContentSize(Alignment.TopStart, unbounded = true)
                                .offset { IntOffset(wavePos.x.roundToInt() - menuLeft, wavePos.y.roundToInt() - menuTop) }
                                .blur(12.dp)
                        ) {
                            WaveCanvas(
                                modifier = Modifier.requiredSize(
                                    with(density) { waveSize.width.toDp() },
                                    with(density) { waveSize.height.toDp() }
                                ),
                                phaseOf = { phase },
                                ampOf = { amp }
                            )
                        }
                    }
                }
                // smoky glass tint over the blur (lighter when the blur is there so it shows through)
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            if (isMochi) {
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0xFFF3E6FF).copy(alpha = if (blurOk) 0.72f else 0.94f),
                                        Color(0xFFE3ECFF).copy(alpha = if (blurOk) 0.78f else 0.96f)
                                    )
                                )
                            } else {
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0xFF3B3531).copy(alpha = if (blurOk) 0.58f else 0.90f),
                                        Color(0xFF211D1A).copy(alpha = if (blurOk) 0.66f else 0.94f)
                                    )
                                )
                            }
                        )
                        .drawBehind {
                            drawRect(
                                Brush.verticalGradient(
                                    listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                                    endY = size.height * 0.45f
                                )
                            )
                        }
                )
                Column(
                    modifier = Modifier.padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    VoiceFx.ALL.forEach { name ->
                        val selected = voice.effect == name
                        val itemPress = rememberPress(0.93f)
                        val itemShape = RoundedCornerShape(percent = 50)
                        Box(
                            modifier = Modifier
                                .width(104.dp)
                                .graphicsLayer { scaleX = itemPress.scale.value; scaleY = itemPress.scale.value }
                                .then(
                                    if (selected || itemPress.down.value) Modifier.glassKey(itemShape, itemPress.down.value)
                                    else Modifier.clip(itemShape)
                                )
                                .clickable(interactionSource = itemPress.src, indication = null) {
                                    onEffect(name)
                                    menuOpen = false
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = name,
                                color = (if (isMochi) text else Color.White).copy(alpha = if (selected) 1f else 0.82f),
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
    }
}


/** The three flowing wave lines. Values are read inside the draw block so the panel itself never recomposes per frame. */
@Composable
private fun WaveCanvas(modifier: Modifier, phaseOf: () -> Float, ampOf: () -> Float) {
    Canvas(modifier = modifier) {
        val phase = phaseOf()
        val amp = ampOf()
        val w = size.width
        val h = size.height
        val mid = h / 2f
        val specs = listOf(
            Triple(WaveCyan, 1.0f, 2.0f),
            Triple(WavePurple, 0.7f, 3.0f),
            Triple(WaveBlue.copy(alpha = 0.6f), 0.5f, 1.4f)
        )
        specs.forEachIndexed { idx, (col, a, f) ->
            val path = Path()
            var x = 0f
            var first = true
            while (x <= w) {
                val t = x / w
                val env = sin(PI.toFloat() * t)
                val y: Float = mid + sin(t * 2f * PI.toFloat() * f + phase * (1f + idx * 0.5f) + idx) *
                    (h * 0.46f) * amp * a * env * env
                if (first) {
                    path.moveTo(x, y)
                    first = false
                } else {
                    path.lineTo(x, y)
                }
                x += 6f
            }
            drawPath(path, col, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** Press feedback shared by the glass buttons: a springy squash while the finger is down. */
private class PressState(
    val src: MutableInteractionSource,
    val down: State<Boolean>,
    val scale: State<Float>
)

@Composable
private fun rememberPress(pressedScale: Float): PressState {
    val src = remember { MutableInteractionSource() }
    val down = src.collectIsPressedAsState()
    val sc = animateFloatAsState(
        targetValue = if (down.value) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 520f),
        label = "voicePress"
    )
    return PressState(src, down, sc)
}

/** Same look as the keycaps: soft glass fill, bright top edge, light sheen on the upper half. */
private fun Modifier.glassKey(
    shape: Shape,
    down: Boolean = false,
    tint: Color = Color.White,
    strong: Boolean = false
): Modifier = this
    .clip(shape)
    .background(
        Brush.verticalGradient(
            listOf(
                tint.copy(alpha = (if (down) 0.46f else if (strong) 0.36f else 0.30f)),
                tint.copy(alpha = (if (down) 0.34f else if (strong) 0.26f else 0.20f))
            )
        )
    )
    .border(
        0.8.dp,
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.58f), Color.White.copy(alpha = 0.24f))),
        shape
    )
    .drawBehind {
        drawRect(
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = if (down) 0.10f else 0.20f), Color.Transparent),
                endY = size.height * 0.5f
            )
        )
    }

private fun clock(sec: Int): String = (sec / 60).toString() + ":" + (sec % 60).toString().padStart(2, '0')
