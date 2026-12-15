package com.prismkey.app.ui

import androidx.compose.animation.AnimatedVisibility
import android.os.Build
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material.icons.outlined.Mic
import com.prismkey.app.engine.VoiceUi
import kotlin.math.roundToInt
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.prismkey.app.engine.ClipImage
import com.prismkey.app.engine.ClipPopup
import com.prismkey.app.engine.EmojiData
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalView
import com.prismkey.app.data.KeyboardStyle
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Gif
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import android.os.SystemClock
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prismkey.app.data.KeyTheme
import com.prismkey.app.R
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import com.prismkey.app.engine.AppContextMode
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.TextSnippet
import com.prismkey.app.data.KeyboardSettings
import com.prismkey.app.data.QuickNote
import com.prismkey.app.data.SnippetItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class KeyboardLang { EN, MM }
enum class KeyboardPage { LETTERS, SYMBOLS, SYMBOLS2, MM_SYMBOLS }
enum class OverlayPanel { NONE, CLIPBOARD, NOTES, SNIPPETS, AI_REWRITE, EMOJI, STICKERS }

// ---------------------------------------------------------------------------------------------
// Palette (3 glass themes). SMOKE = the exact look of the design mockup.
// ---------------------------------------------------------------------------------------------

@Immutable
private class GlassPalette(
    val panelTop: Color,
    val panelBottom: Color,
    val panelBorderTop: Color,
    val panelBorderBottom: Color,
    val topTint: Color,
    val keyTop: Color,
    val keyBottom: Color,
    val keyBorderTop: Color,
    val keyBorderBottom: Color,
    val text: Color,
    val subText: Color,
    val pill: Color,
    val divider: Color,
    val chipFill: Color,
    val accent: Color,
    /** darker glass used by function keys (123, emoji, backspace) like the mockup */
    val fnTop: Color,
    val fnBottom: Color,
    val sheen: Color,
    val shiftIcon: Color,
    val isMochi: Boolean = false,
    val topIcon: Color = text
)

private fun paletteFor(style: KeyboardStyle, theme: KeyTheme, opacity: Float): GlassPalette {
    if (style == KeyboardStyle.MOCHI) {
        val mo = (0.76f + opacity.coerceIn(0.25f, 1f) * 0.20f).coerceIn(0.78f, 0.95f)
        return GlassPalette(
            panelTop = Color(0xFFB5A0F6).copy(alpha = mo),
            panelBottom = Color(0xFFE2D7FD).copy(alpha = mo),
            panelBorderTop = Color.White.copy(alpha = 0.96f),
            panelBorderBottom = Color(0xFFEBDFFF).copy(alpha = 0.84f),
            topTint = Color(0xFFF3F5FF).copy(alpha = 0.76f),
            // Translucent frosted glass keycaps so the pastel lavender/pink/sky backdrop softly tints each key
            keyTop = Color.White.copy(alpha = 0.58f),
            keyBottom = Color(0xFFF4EEFF).copy(alpha = 0.44f),
            keyBorderTop = Color.White.copy(alpha = 0.98f),
            keyBorderBottom = Color(0xFFEDE4FF).copy(alpha = 0.86f),
            text = Color(0xFF1D1347),
            subText = Color(0xFF52467E),
            pill = Color(0xFFFAF9FF).copy(alpha = 0.78f),
            divider = Color.White.copy(alpha = 0.72f),
            chipFill = Color.White.copy(alpha = 0.56f),
            accent = Color(0xFF6A58C8),
            fnTop = Color(0xFFD7CEFD).copy(alpha = 0.78f),
            fnBottom = Color(0xFFF4C0EC).copy(alpha = 0.76f),
            sheen = Color.White.copy(alpha = 0.36f),
            shiftIcon = Color(0xFF2B2266),
            isMochi = true,
            topIcon = Color(0xFF5D50B8)
        )
    }
    val o = opacity.coerceIn(0.25f, 1f)
    return when (theme) {
        KeyTheme.SMOKE -> GlassPalette(
            panelTop = Color(0xFFB4ABA4).copy(alpha = o),
            panelBottom = Color(0xFF93897F).copy(alpha = o),
            panelBorderTop = Color.White.copy(alpha = 0.62f),
            panelBorderBottom = Color.White.copy(alpha = 0.30f),
            topTint = Color(0xFFFFF3E0).copy(alpha = 0.06f),
            keyTop = Color.White.copy(alpha = 0.30f),
            keyBottom = Color.White.copy(alpha = 0.24f),
            keyBorderTop = Color.White.copy(alpha = 0.52f),
            keyBorderBottom = Color.White.copy(alpha = 0.30f),
            text = Color.White,
            subText = Color.White.copy(alpha = 0.82f),
            pill = Color(0xFF3A2A1C).copy(alpha = 0.26f),
            divider = Color.White.copy(alpha = 0.28f),
            chipFill = Color.White.copy(alpha = 0.22f),
            accent = Color(0xFFE9D5FF),
            fnTop = Color(0xFF3A2A1C).copy(alpha = 0.20f),
            fnBottom = Color(0xFF3A2A1C).copy(alpha = 0.26f),
            sheen = Color.White.copy(alpha = 0.18f),
            shiftIcon = Color(0xFF3F414E)
        )
        KeyTheme.LIGHT -> GlassPalette(
            panelTop = Color(0xFFF4F1FA).copy(alpha = o),
            panelBottom = Color(0xFFDCD7EA).copy(alpha = o),
            panelBorderTop = Color.White.copy(alpha = 0.95f),
            panelBorderBottom = Color.White.copy(alpha = 0.40f),
            topTint = Color.White.copy(alpha = 0.30f),
            keyTop = Color.White.copy(alpha = 0.85f),
            keyBottom = Color.White.copy(alpha = 0.55f),
            keyBorderTop = Color.White,
            keyBorderBottom = Color(0xFFB9B3CC).copy(alpha = 0.55f),
            text = Color(0xFF1E1B2E),
            subText = Color(0xFF55516B),
            pill = Color.Black.copy(alpha = 0.06f),
            divider = Color.Black.copy(alpha = 0.12f),
            chipFill = Color.White.copy(alpha = 0.65f),
            accent = Color(0xFF6D4AE0),
            fnTop = Color(0xFF7A6FA0).copy(alpha = 0.16f),
            fnBottom = Color(0xFF7A6FA0).copy(alpha = 0.22f),
            sheen = Color.White.copy(alpha = 0.40f),
            shiftIcon = Color(0xFF2B3252)
        )
        KeyTheme.NIGHT -> GlassPalette(
            panelTop = Color(0xFF2B2931).copy(alpha = o),
            panelBottom = Color(0xFF18171C).copy(alpha = o),
            panelBorderTop = Color.White.copy(alpha = 0.32f),
            panelBorderBottom = Color.White.copy(alpha = 0.08f),
            topTint = Color.White.copy(alpha = 0.04f),
            keyTop = Color.White.copy(alpha = 0.18f),
            keyBottom = Color.White.copy(alpha = 0.08f),
            keyBorderTop = Color.White.copy(alpha = 0.34f),
            keyBorderBottom = Color.White.copy(alpha = 0.08f),
            text = Color.White,
            subText = Color.White.copy(alpha = 0.66f),
            pill = Color.Black.copy(alpha = 0.30f),
            divider = Color.White.copy(alpha = 0.12f),
            chipFill = Color.White.copy(alpha = 0.12f),
            accent = Color(0xFFA78BFA),
            fnTop = Color.Black.copy(alpha = 0.22f),
            fnBottom = Color.Black.copy(alpha = 0.30f),
            sheen = Color.White.copy(alpha = 0.08f),
            shiftIcon = Color(0xFF1B2038)
        )
    }
}

private enum class MochiKeyKind { LETTER, SHIFT, BACKSPACE, NUMBERS, GLOBE, RETURN, SPACE }

/** Clean, crisp, shadowless 4-point pastel sparkle star matching the Mochi reference screenshot. */
private fun DrawScope.drawMochiSparkle(cx: Float, cy: Float, r: Float, color: Color) {
    val ctrl = r * 0.16f
    val path = Path().apply {
        moveTo(cx, cy - r)
        quadraticBezierTo(cx + ctrl, cy - ctrl, cx + r, cy)
        quadraticBezierTo(cx + ctrl, cy + ctrl, cx, cy + r)
        quadraticBezierTo(cx - ctrl, cy + ctrl, cx - r, cy)
        quadraticBezierTo(cx - ctrl, cy - ctrl, cx, cy - r)
        close()
    }
    drawPath(path, color)
}

/**
 * Pixel-faithful Mochi pastel glass backdrop:
 * soft lavender-periwinkle upper wash, orchid-pink left/center, cool icy sky-aqua right edge,
 * luminous white glass top sheen, and clean shadowless 4-point pastel stars.
 * Bottom-left Peach Mochi & bottom-right Mint-Lemon Winking Mochi render via crisp nodpi drawables.
 */
private fun DrawScope.drawMochiPanelBackground() {
    val w = size.width
    val h = size.height
    val d = density

    // 1. Base dreamy pastel lavender-periwinkle-lilac gradient
    drawRect(
        Brush.linearGradient(
            0f to Color(0xFFAB95F2).copy(alpha = 0.88f),
            0.34f to Color(0xFFC2A7FA).copy(alpha = 0.86f),
            0.68f to Color(0xFFE3C2FA).copy(alpha = 0.88f),
            1f to Color(0xFFEDE0FE).copy(alpha = 0.90f),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        )
    )
    // 2. Soft pastel cloud washes matching the reference color map
    drawRect(
        Brush.radialGradient(
            listOf(Color(0xFF9EA4F0).copy(alpha = 0.62f), Color.Transparent),
            center = Offset(w * 0.86f, h * 0.22f),
            radius = w * 0.56f
        )
    )
    drawRect(
        Brush.radialGradient(
            listOf(Color(0xFFA0E6FB).copy(alpha = 0.88f), Color.Transparent),
            center = Offset(w * 0.97f, h * 0.52f),
            radius = w * 0.48f
        )
    )
    drawRect(
        Brush.radialGradient(
            listOf(Color(0xFFF6B7F2).copy(alpha = 0.78f), Color.Transparent),
            center = Offset(w * 0.05f, h * 0.54f),
            radius = w * 0.48f
        )
    )
    drawRect(
        Brush.radialGradient(
            listOf(Color(0xFFD9ECFE).copy(alpha = 0.82f), Color.Transparent),
            center = Offset(w * 0.93f, h * 0.78f),
            radius = w * 0.46f
        )
    )
    drawRect(
        Brush.radialGradient(
            listOf(Color(0xFFFCEEFB).copy(alpha = 0.90f), Color.Transparent),
            center = Offset(w * 0.50f, h * 0.95f),
            radius = w * 0.64f
        )
    )
    // Subtle frosted glass sheen across top edge
    drawRect(
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.26f), Color.Transparent),
            endY = 30f * d
        )
    )

    // 3. Clean, crisp, shadowless 4-point pastel sparkles (exact positions from reference)
    drawMochiSparkle(w * 0.248f, h * 0.268f, 6.0f * d, Color(0xFFFFB5E4))
    drawMochiSparkle(w * 0.703f, h * 0.270f, 4.2f * d, Color(0xFFDDF5FF))
    drawMochiSparkle(w * 0.025f, h * 0.515f, 5.2f * d, Color(0xFFEDF6FF))
    drawMochiSparkle(w * 0.965f, h * 0.495f, 6.8f * d, Color(0xFFD8F7FF))
}

/** Subtle frosted iridescent glass wash for the Mochi spacebar (behind the crisp Cloud Mochi drawable). */
private fun DrawScope.drawMochiSpacebarGlassWash() {
    drawRect(
        Brush.horizontalGradient(
            0f to Color(0xFFEEE4FE).copy(alpha = 0.46f),
            0.52f to Color(0xFFF5F1FF).copy(alpha = 0.56f),
            0.85f to Color(0xFFFAF3ED).copy(alpha = 0.62f),
            1f to Color(0xFFFDF8E6).copy(alpha = 0.66f)
        )
    )
}

@Immutable
private class KeyStyle(
    val pal: GlassPalette,
    val shape: RoundedCornerShape,
    val height: Dp,
    val fontSp: Float,
    val gap: Dp
)

// ---------------------------------------------------------------------------------------------
// Main keyboard composable
// ---------------------------------------------------------------------------------------------

@Composable
fun PrismKeyUI(
    settings: KeyboardSettings,
    previewText: String,
    translatedPreview: String?,
    isAiLoading: Boolean,
    translateDir: Int,
    suggestions: List<String>,
    clipboardHistory: List<String>,
    quickNotes: List<QuickNote>,
    snippets: List<SnippetItem>,
    onKeyPress: (String) -> Unit,
    onBackspace: () -> Unit,
    onDeleteWord: () -> Unit,
    onEnter: () -> Unit,
    onSpace: () -> Unit,
    onMoveCursor: (Int) -> Unit,
    onToggleTranslateDir: () -> Unit,
    onTranslateTrigger: () -> Unit,
    onApplyTranslated: (String) -> Unit,
    onAiRewrite: (String) -> Unit,
    onPasteText: (String) -> Unit,
    onClearClipboard: () -> Unit,
    onAddQuickNote: (String) -> Unit,
    onDeleteQuickNote: (Long) -> Unit,
    onVoice: (Boolean) -> Unit,
    onPositionChange: (Float, Float) -> Unit,
    onOpenSettings: () -> Unit,
    onHideKeyboard: () -> Unit = {},
    onPanelBounds: (android.graphics.Rect) -> Unit = {},
    appContext: AppContextMode = AppContextMode.GENERAL,
    onSuggestionPick: (String) -> Unit = {},
    clipPopup: ClipPopup? = null,
    clipImages: List<ClipImage> = emptyList(),
    emojiData: EmojiData? = null,
    emojiSuggestions: List<String> = emptyList(),
    onPasteClipPopup: () -> Unit = {},
    onDismissClipPopup: () -> Unit = {},
    onPasteImage: (ClipImage) -> Unit = {},
    onEmojiPick: (String) -> Unit = {},
    voice: VoiceUi = VoiceUi(),
    voiceResetKey: Int = 0,
    onVoiceOpen: (Boolean) -> Unit = {},
    onVoiceClose: () -> Unit = {},
    onVoiceToggle: () -> Unit = {},
    onVoiceEffect: (String) -> Unit = {},
    onVoiceSend: () -> Unit = {},
    onVoiceLang: (String) -> Unit = {},
    onVoiceToText: () -> Unit = {},
    onVoiceEnter: () -> Unit = {},
    onVoiceUndo: () -> Unit = {},
    onKeysTop: (Int) -> Unit = {}
) {
    var lang by remember { mutableStateOf(KeyboardLang.EN) }
    var page by remember { mutableStateOf(KeyboardPage.LETTERS) }
    // 0 = off, 1 = one-shot (single tap), 2 = caps lock (double tap)
    var shiftMode by remember { mutableIntStateOf(0) }
    var lastShiftTap by remember { mutableLongStateOf(0L) }
    val isShifted = shiftMode != 0
    var activePanel by remember { mutableStateOf(OverlayPanel.NONE) }
    // null = normal typing, otherwise the keys type into the emoji search box
    var emojiSearch by remember { mutableStateOf<String?>(null) }
    var shownPopup by remember { mutableStateOf<ClipPopup?>(null) }
    // emoji box = floating glass popup over the keyboard (no separate page)
    var emojiOpen by remember { mutableStateOf(false) }
    // voice panel (mic icon): replaces the keys while open
    var voiceOpen by remember { mutableStateOf(false) }
    // where the keys/body sit inside the glass panel (px) - used to draw the blurred copy behind the emoji popup
    var panelRoot by remember { mutableStateOf(Offset.Zero) }
    var bodyOff by remember { mutableStateOf(IntOffset.Zero) }
    var bodySize by remember { mutableStateOf(IntSize.Zero) }
    val recentEmoji = remember { mutableStateListOf<String>() }
    if (clipPopup != null) shownPopup = clipPopup
    var posX by remember(settings.posX) { mutableFloatStateOf(settings.posX) }
    var posY by remember(settings.posY) { mutableFloatStateOf(settings.posY) }
    val hostView = LocalView.current

    val s = settings
    val pal = remember(s.style, s.theme, s.glassOpacityPct) { paletteFor(s.style, s.theme, s.glassOpacityPct / 100f) }
    val floating = s.floatingMode
    val density = LocalDensity.current.density

    // Stable forwarding callbacks: they never change identity, so the key grid is skipped
    // (not redrawn) when only the preview text / suggestions change after each keystroke.
    val kpState = rememberUpdatedState(onKeyPress)
    val onEmojiPickState = rememberUpdatedState(onEmojiPick)
    val bsState = rememberUpdatedState(onBackspace)
    val dwState = rememberUpdatedState(onDeleteWord)
    val enterState = rememberUpdatedState(onEnter)
    val spaceState = rememberUpdatedState(onSpace)
    val moveState = rememberUpdatedState(onMoveCursor)
    val stableBackspace = remember<() -> Unit> { { bsState.value.invoke() } }
    val stableDeleteWord = remember<() -> Unit> { { dwState.value.invoke() } }
    val stableEnter = remember<() -> Unit> { { enterState.value.invoke() } }
    val stableSpace = remember<() -> Unit> { { spaceState.value.invoke() } }
    val stableMove = remember<(Int) -> Unit> { { d -> moveState.value.invoke(d) } }
    val keysKeyPress = remember<(String) -> Unit> {
        { key ->
            val q = emojiSearch
            if (q != null) { emojiSearch = q + key.lowercase() } else { kpState.value.invoke(key) }
            // one-shot shift: go back to normal after one character
            if (shiftMode == 1 && page == KeyboardPage.LETTERS) shiftMode = 0
        }
    }
    val uiBackspace = remember<() -> Unit> {
        {
            val q = emojiSearch
            if (q != null) { emojiSearch = q.dropLast(1) } else { stableBackspace() }
            Unit
        }
    }
    val uiDeleteWord = remember<() -> Unit> {
        {
            val q = emojiSearch
            if (q != null) { emojiSearch = "" } else { stableDeleteWord() }
            Unit
        }
    }
    val uiSpace = remember<() -> Unit> {
        {
            val q = emojiSearch
            if (q != null) { emojiSearch = q + " " } else { stableSpace() }
            Unit
        }
    }
    val uiEnter = remember<() -> Unit> {
        {
            if (emojiSearch != null) { emojiSearch = null } else { stableEnter() }
            Unit
        }
    }
    val keysToggleShift = remember<() -> Unit> {
        {
            when (page) {
                KeyboardPage.LETTERS -> {
                    val now = SystemClock.uptimeMillis()
                    shiftMode = when {
                        shiftMode == 2 -> 0                                  // locked -> off
                        shiftMode == 1 && now - lastShiftTap < 400 -> 2      // double tap -> caps lock
                        shiftMode == 1 -> 0                                  // tap again -> off
                        else -> 1                                            // single tap -> one-shot
                    }
                    lastShiftTap = now
                }
                // symbol pages (both languages): SYMBOLS <-> SYMBOLS2
                KeyboardPage.MM_SYMBOLS -> page = KeyboardPage.SYMBOLS
                KeyboardPage.SYMBOLS -> page = KeyboardPage.SYMBOLS2
                KeyboardPage.SYMBOLS2 -> page = KeyboardPage.SYMBOLS
            }
        }
    }
    val keysTogglePage = remember<() -> Unit> {
        {
            // Myanmar letters already carry the digits / extra letters, so "?၁၂၃" and "123" share the symbols pages
            page = if (page == KeyboardPage.LETTERS) KeyboardPage.SYMBOLS else KeyboardPage.LETTERS
        }
    }
    val keysToggleEmoji = remember<() -> Unit> {
        {
            emojiOpen = !emojiOpen
            if (emojiOpen) {
                voiceOpen = false
                activePanel = OverlayPanel.NONE
            } else {
                emojiSearch = null
            }
        }
    }
    LaunchedEffect(activePanel) { if (activePanel != OverlayPanel.NONE) { emojiOpen = false; emojiSearch = null; voiceOpen = false } }
    LaunchedEffect(voiceOpen) {
        if (voiceOpen) {
            activePanel = OverlayPanel.NONE
            emojiOpen = false
            emojiSearch = null
            onVoiceOpen(lang == KeyboardLang.MM)
        } else {
            onVoiceClose()
        }
    }
    LaunchedEffect(voiceResetKey) { voiceOpen = false }
    DisposableEffect(Unit) { onDispose { onVoiceClose() } }
    val pickEmojiAndRemember = remember<(String) -> Unit> {
        { e ->
            recentEmoji.remove(e)
            recentEmoji.add(0, e)
            while (recentEmoji.size > 10) recentEmoji.removeAt(recentEmoji.size - 1)
            onEmojiPickState.value.invoke(e)
        }
    }
    val keysToggleLang = remember<() -> Unit> {
        {
            lang = if (lang == KeyboardLang.EN) KeyboardLang.MM else KeyboardLang.EN
            page = KeyboardPage.LETTERS
            shiftMode = 0
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val screenW = maxWidth
        // Landscape (games) and tablets: a compact floating keyboard, not a full-width slab
        val cfg = LocalConfiguration.current
        val landscape = cfg.screenWidthDp > cfg.screenHeightDp
        val maxLiftDp = (cfg.screenHeightDp * (if (landscape) 0.42f else 0.36f)).coerceIn(80f, 260f)
        val liftDp = posY.coerceIn(0f, maxLiftDp)
        // Enable full-width IME window blur in portrait docked mode for both Glass and Mochi (never in landscape/games or floating)
        val blurOn = s.blurRadius > 0 && !landscape && s.widthPct >= 100 && liftDp < 1f
        val outerPad = if (floating && !blurOn) 10.dp else 0.dp
        val fullW = screenW - outerPad * 2
        val maxPanelW = if (landscape) (screenW * 0.56f).coerceIn(340.dp, 460.dp) else 640.dp
        val panelW = (fullW * (s.widthPct / 100f)).coerceAtMost(maxPanelW)
        val innerPadH = 10.dp
        val keysW = panelW - innerPadH * 2
        val gap = s.keyGapDp.dp
        val keyW = (keysW - gap * 9) / 10
        // never let the keyboard grow taller than ~half (landscape: ~60%) of the screen height
        val rowsNow = 5   // fixed: the keyboard is always as tall as the 5-row Myanmar layout
        val overhead = 112.dp + (if (s.showShortcuts && !landscape) 40.dp else 0.dp)
        val budget = cfg.screenHeightDp.dp * (if (landscape) 0.62f else 0.52f)
        val keyHMax = ((budget - overhead - gap * (rowsNow - 1)) / rowsNow).coerceAtLeast(30.dp)
        val keyH = (keyW * (s.keyHeightPct / 100f)).coerceAtMost(keyHMax)
        val hf = keyH / keyW
        val fontScale = s.fontScalePct / 100f
        // Corner radius follows the key WIDTH and shrinks a little as keys get taller,
        // so tall keys stay rounded rectangles instead of turning into long capsules.
        val radiusDp = keyW * 0.5f * (s.roundnessPct / 100f).coerceIn(0f, 1f) * (1.2f / hf.coerceAtLeast(1.2f))
        // Labels grow with the key height too.
        val fontSpVal = (keyW.value * 0.5f * fontScale * (1f + 0.4f * (hf - 1f).coerceAtLeast(0f))).coerceIn(12f, 34f)
        val style = remember(pal, radiusDp, keyH, fontSpVal, gap) {
            KeyStyle(
                pal = pal,
                shape = RoundedCornerShape(radiusDp),
                height = keyH,
                fontSp = fontSpVal,
                gap = gap
            )
        }
        val panelShape = RoundedCornerShape(if (floating) 28.dp else 0.dp)
        val freeHalf = (fullW - panelW) / 2
        val offsetX = freeHalf * posX
        val canDrag = freeHalf > 2.dp
        val narrow = keysW < 340.dp
        val keyRows = 5
        val drawerHeight = (keyH * keyRows + gap * (keyRows - 1)).coerceAtLeast(150.dp)
        val bodyContent: @Composable (Modifier) -> Unit = { extra ->
                    Column(
                        modifier = extra
                            .fillMaxWidth()
                            .padding(horizontal = innerPadH)
                            .padding(top = 8.dp, bottom = if (pal.isMochi && !landscape) 42.dp else 10.dp)
                    ) {
                        // ---------- 2. SUGGESTION CHIPS + EMOJI ----------
                        if (s.showSuggestions && !voiceOpen) {
                            val defaults = if (lang == KeyboardLang.MM) listOf("မင်္ဂလာပါ", "ဟုတ်ကဲ့", "ကျေးဇူးပါ")
                            else listOf("Hello!", "How are you?", "Perfect")
                            val picked = suggestions.take(3)
                            val chips = if (picked.isNotEmpty()) picked else defaults
                            val emojiChips = emojiSuggestions.take(2)
                            val shownEmoji = emojiChips + listOf("👍", "🥰").take(2 - emojiChips.size)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                chips.forEach { chip ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(30.dp)
                                            .then(
                                                if (pal.isMochi) Modifier.shadow(
                                                    4.dp, RoundedCornerShape(percent = 50), clip = false,
                                                    ambientColor = Color(0xFF6B5BC7).copy(alpha = 0.20f),
                                                    spotColor = Color(0xFF6B5BC7).copy(alpha = 0.22f)
                                                ) else Modifier
                                            )
                                            .clip(RoundedCornerShape(percent = 50))
                                            .background(Brush.verticalGradient(listOf(pal.keyTop, pal.keyBottom)))
                                            .border(
                                                0.8.dp,
                                                Brush.verticalGradient(listOf(pal.keyBorderTop, pal.keyBorderBottom)),
                                                RoundedCornerShape(percent = 50)
                                            )
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) {
                                                if (chip in picked) onSuggestionPick(chip) else onPasteText("$chip ")
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = chip,
                                            color = pal.text,
                                            fontSize = if (narrow) 11.sp else 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 6.dp)
                                        )
                                    }
                                }
                                repeat(3 - chips.size) { Spacer(modifier = Modifier.weight(1f)) }
                                // two circles follow the word being typed (monkey -> 🐒), the last one opens the emoji box
                                EmojiPairPill(shownEmoji, pal) { pickEmojiAndRemember(it) }
                                EmojiCircle("", pal, R.drawable.ic_emoji_box) { keysToggleEmoji() }
                            }
                        }

                        // ---------- 3. SHORTCUT ROW ----------
                        if (s.showShortcuts && !landscape && !voiceOpen) {
                            val fs = if (narrow) 9.sp else 10.5.sp
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val clip = Triple(painterResource(R.drawable.ic_clipboard), "Clipboard history", OverlayPanel.CLIPBOARD)
                                val notes = Triple(painterResource(R.drawable.ic_quick_note), "Quick Notes", OverlayPanel.NOTES)
                                val ai = Triple(rememberVectorPainter(Icons.Outlined.AutoFixHigh), "AI Rewrite", OverlayPanel.AI_REWRITE)
                                val gif = Triple(rememberVectorPainter(Icons.Outlined.Gif), "GIF/Sticker search", OverlayPanel.STICKERS)
                                val emo = Triple(painterResource(R.drawable.ic_emoji_box), "Emoji", OverlayPanel.EMOJI)
                                val snip = Triple(rememberVectorPainter(Icons.Outlined.TextSnippet), "Snippets", OverlayPanel.SNIPPETS)
                                // App-aware: chat apps -> GIF/Emoji first, mail/notes apps -> AI Rewrite/Snippets first
                                val items = when (appContext) {
                                    AppContextMode.CHAT -> listOf(gif, emo, clip, notes)
                                    AppContextMode.PRODUCTIVITY -> listOf(ai, snip, clip, notes)
                                    AppContextMode.GENERAL -> listOf(clip, notes, ai, gif)
                                }
                                items.forEach { (icon, label, target) ->
                                    ShortcutItem(icon, label, pal, fs, if (target == OverlayPanel.EMOJI) emojiOpen else activePanel == target) {
                                        if (target == OverlayPanel.EMOJI) keysToggleEmoji()
                                        else activePanel = togglePanel(activePanel, target)
                                    }
                                }
                            }
                        }

                        // ---------- 4. OVERLAY OR KEYS ----------
                        if (voiceOpen) {
                            VoicePanel(
                                height = drawerHeight + 78.dp,
                                voice = voice,
                                text = pal.text,
                                sub = pal.subText,
                                accent = pal.accent,
                                onAbc = { voiceOpen = false },
                                onToggle = onVoiceToggle,
                                onEffect = onVoiceEffect,
                                onSend = onVoiceSend,
                                onLang = onVoiceLang,
                                isMochi = pal.isMochi,
                                onVoiceToText = onVoiceToText,
                                onVoiceEnter = onVoiceEnter,
                                onVoiceUndo = onVoiceUndo
                            )
                        } else if (activePanel != OverlayPanel.NONE) {
                            OverlayDrawer(
                                height = drawerHeight,
                                pal = pal,
                                panel = activePanel,
                                clipboardHistory = clipboardHistory,
                                quickNotes = quickNotes,
                                snippets = snippets,
                                previewText = previewText,
                                onClose = { activePanel = OverlayPanel.NONE },
                                onSwitch = { activePanel = it },
                                onPaste = {
                                    onPasteText(it)
                                    activePanel = OverlayPanel.NONE
                                },
                                onClearClipboard = onClearClipboard,
                                onAddNote = onAddQuickNote,
                                onDeleteNote = onDeleteQuickNote,
                                onAiRewrite = { styleName ->
                                    onAiRewrite(styleName)
                                    activePanel = OverlayPanel.NONE
                                },
                                clipImages = clipImages,
                                onPasteImage = {
                                    onPasteImage(it)
                                    activePanel = OverlayPanel.NONE
                                },
                                emojiData = emojiData,
                                onEmojiPick = onEmojiPick,
                                onEmojiSearch = {
                                    emojiSearch = ""
                                    activePanel = OverlayPanel.NONE
                                }
                            )
                        } else {
                            MainKeyboardKeys(
                                style = style,
                                keyW = keyW,
                                lang = lang,
                                page = page,
                                isShifted = isShifted,
                                shiftMode = shiftMode,
                                onKeyPress = keysKeyPress,
                                onToggleShift = keysToggleShift,
                                onBackspace = uiBackspace,
                                onDeleteWord = uiDeleteWord,
                                onTogglePage = keysTogglePage,
                                onToggleEmoji = keysToggleEmoji,
                                onSpace = uiSpace,
                                onMoveCursor = stableMove,
                                onEnter = uiEnter,
                                onToggleLang = keysToggleLang
                            )
                        }
                    }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = outerPad)
                .padding(top = if (floating && !blurOn) 10.dp else 0.dp, bottom = (s.bottomMarginDp + liftDp).dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .offset(x = offsetX)
                    .onGloballyPositioned { c ->
                        val b = c.boundsInWindow()
                        onPanelBounds(
                            android.graphics.Rect(
                                b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()
                            )
                        )
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Copy popup: small floating glass card over the chat box (the window insets ignore it, so the app never moves)
                AnimatedVisibility(
                    visible = clipPopup != null,
                    enter = fadeIn(tween(180)) +
                        scaleIn(tween(280, easing = FastOutSlowInEasing), initialScale = 0.86f, transformOrigin = TransformOrigin(0.1f, 1f)),
                    exit = fadeOut(tween(120)) +
                        scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 0.9f, transformOrigin = TransformOrigin(0.1f, 1f))
                ) {
                    Box(Modifier.width(panelW).padding(start = 8.dp, bottom = 6.dp), contentAlignment = Alignment.CenterStart) {
                        shownPopup?.let { pp ->
                            ClipPopupCard(pp, pal, maxCardW = panelW * 0.46f, onPaste = onPasteClipPopup, onDismiss = onDismissClipPopup)
                        }
                    }
                }
                // Emoji search: while typing a search the results float above the keyboard so every key stays reachable
                AnimatedVisibility(
                    visible = emojiOpen && emojiSearch != null,
                    enter = fadeIn(tween(180)) + slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 2 } +
                        expandVertically(tween(260, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(120)) + slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it / 2 } +
                        shrinkVertically(tween(180, easing = FastOutSlowInEasing))
                ) {
                    val q = emojiSearch ?: ""
                    val found = remember(q, emojiData) { emojiData?.search(q) ?: emptyList() }
                    EmojiSearchCard(
                        query = q, results = found, pal = pal, width = panelW,
                        onPick = pickEmojiAndRemember,
                        onClose = { emojiSearch = null }
                    )
                }
                Box(Modifier.onGloballyPositioned { c -> onKeysTop(c.boundsInWindow().top.toInt()) }) {
                Column(
                    modifier = Modifier
                        .width(panelW)
                        .onGloballyPositioned { c -> panelRoot = c.positionInRoot() }
                        .then(
                            if (floating) Modifier.shadow(
                                18.dp, panelShape, clip = false,
                                ambientColor = Color.Black.copy(alpha = 0.30f),
                                spotColor = Color.Black.copy(alpha = 0.38f)
                            ) else Modifier
                        )
                        .clip(panelShape)
                        .background(Brush.verticalGradient(listOf(pal.panelTop, pal.panelBottom)))
                        .drawBehind {
                            if (pal.isMochi) {
                                drawMochiPanelBackground()
                            } else {
                                // soft diagonal sheen like light sliding across glass
                                drawRect(
                                    Brush.linearGradient(
                                        0f to pal.sheen,
                                        0.45f to Color.Transparent,
                                        1f to pal.sheen.copy(alpha = pal.sheen.alpha * 0.4f),
                                        start = Offset.Zero,
                                        end = Offset(size.width, size.height)
                                    )
                                )
                                // top edge light
                                drawRect(
                                    Brush.verticalGradient(
                                        listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                                        endY = 26.dp.toPx()
                                    )
                                )
                            }
                        }
                        .border(
                            1.2.dp,
                            Brush.linearGradient(
                                0f to pal.panelBorderTop,
                                0.5f to pal.panelBorderBottom.copy(alpha = pal.panelBorderBottom.alpha * 0.8f),
                                1f to pal.panelBorderTop.copy(alpha = pal.panelBorderTop.alpha * 0.75f)
                            ),
                            panelShape
                        )
                        .drawBehind {
                            // faint inner rim = glass thickness
                            val inset = 2.4.dp.toPx()
                            val rad = (if (floating) 28.dp.toPx() else 0f) - inset
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.10f),
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - inset * 2, size.height - inset * 2),
                                cornerRadius = CornerRadius(rad.coerceAtLeast(0f)),
                                style = Stroke(width = 0.8.dp.toPx())
                            )
                        }
                ) {
                    // ---------- 1. TOP BAR ----------
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(pal.topTint)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        AiBadge(isMochi = pal.isMochi, onClick = { activePanel = togglePanel(activePanel, OverlayPanel.AI_REWRITE) })

                        TopIcon(painterResource(R.drawable.ic_quick_note), "Quick notes", pal.topIcon) {
                            activePanel = togglePanel(activePanel, OverlayPanel.NOTES)
                        }
                        TopIcon(painterResource(R.drawable.ic_clipboard), "Clipboard", pal.topIcon) {
                            activePanel = togglePanel(activePanel, OverlayPanel.CLIPBOARD)
                        }

                        // Text Preview pill
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .weight(1f)
                                .height(38.dp)
                                .then(
                                    if (pal.isMochi) Modifier.shadow(
                                        5.dp, RoundedCornerShape(percent = 50), clip = false,
                                        ambientColor = Color(0xFF6B5BC7).copy(alpha = 0.22f),
                                        spotColor = Color(0xFF6B5BC7).copy(alpha = 0.24f)
                                    ) else Modifier
                                )
                                .clip(RoundedCornerShape(percent = 50))
                                .background(pal.pill)
                                .aiFlowGlow(isAiLoading)
                                .border(0.7.dp, pal.keyBorderBottom, RoundedCornerShape(percent = 50))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (!translatedPreview.isNullOrBlank()) onApplyTranslated(translatedPreview)
                                    else onTranslateTrigger()
                                }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val hasTranslated = !translatedPreview.isNullOrBlank()
                            val title = when {
                                isAiLoading -> "AI Processing..."
                                hasTranslated -> "↳ $translatedPreview"
                                previewText.isNotBlank() -> previewText.takeLast(24)
                                else -> "Text Preview"
                            }
                            val subtitle = when {
                                isAiLoading -> "Please wait"
                                hasTranslated -> "Tap to apply"
                                previewText.isNotBlank() -> "Tap to translate"
                                else -> "Inline live translator / Smart suggestion"
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = title,
                                    color = if (hasTranslated) (if (pal.isMochi) Color(0xFF0E7A5F) else Color(0xFFA7F3D0)) else pal.text,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = subtitle,
                                    color = pal.subText,
                                    fontSize = 7.sp,
                                    lineHeight = 9.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Spacer(Modifier.width(2.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(percent = 50))
                                    .background(
                                        if (pal.isMochi) Color(0xFFCFD6FA).copy(alpha = 0.86f)
                                        else Color.Black.copy(alpha = 0.18f)
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { onToggleTranslateDir() }
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = com.prismkey.app.engine.AiClient.dirLabel(translateDir),
                                    color = if (pal.isMochi) pal.text else Color.White,
                                    fontSize = 7.sp,
                                    softWrap = false,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }

                        TopIcon(rememberVectorPainter(Icons.Outlined.AutoAwesome), "Translate", pal.topIcon) { onTranslateTrigger() }
                        TopIcon(painterResource(R.drawable.ic_audio), "Voice", if (voiceOpen) pal.accent else pal.topIcon) {
                            voiceOpen = !voiceOpen
                        }
                        TopIcon(painterResource(R.drawable.ic_setting), "Settings", pal.topIcon) { onOpenSettings() }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(pal.divider)
                    )

                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (pal.isMochi) {
                            val mascotW = if (landscape) (panelW * 0.22f) else (panelW * 0.275f)
                            val mascotAlpha = if (landscape) 0.72f else 1f
                            Image(
                                painter = painterResource(R.drawable.mochi_mascot_left),
                                contentDescription = null,
                                contentScale = ContentScale.FillWidth,
                                alpha = mascotAlpha,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .width(mascotW)
                            )
                            Image(
                                painter = painterResource(R.drawable.mochi_mascot_right),
                                contentDescription = null,
                                contentScale = ContentScale.FillWidth,
                                alpha = mascotAlpha,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .width(mascotW * 1.04f)
                            )
                        }
                        bodyContent(
                            Modifier.onGloballyPositioned { c ->
                                val p = c.positionInRoot()
                                val off = IntOffset((p.x - panelRoot.x).roundToInt(), (p.y - panelRoot.y).roundToInt())
                                if (off != bodyOff) bodyOff = off
                                if (c.size != bodySize) bodySize = c.size
                            }
                        )
                    }
                }
                    // ---------- EMOJI POPUP (floating glass, revealed over the keys) ----------
                    Box(Modifier.matchParentSize()) {
                        PopupReveal(
                            visible = emojiOpen && emojiSearch == null,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 58.dp, end = panelW * 0.10f, bottom = 8.dp)
                                .width(panelW * 0.48f),
                            enter = fadeIn(tween(220)) +
                                scaleIn(tween(340, easing = FastOutSlowInEasing), initialScale = 0.78f, transformOrigin = TransformOrigin(0.92f, 0f)) +
                                slideInVertically(tween(340, easing = FastOutSlowInEasing)) { -it / 14 },
                            exit = fadeOut(tween(140)) +
                                scaleOut(tween(220, easing = FastOutSlowInEasing), targetScale = 0.86f, transformOrigin = TransformOrigin(0.92f, 0f))
                        ) {
                            // real glass blur: a blurred copy of the keys is drawn behind the popup (Android 12+)
                            val popupBackdrop: (@Composable () -> Unit)? =
                                if (Build.VERSION.SDK_INT >= 31 && bodySize.width > 0) {
                                    {
                                        val dns = LocalDensity.current
                                        val bw = with(dns) { bodySize.width.toDp() }
                                        val bh = with(dns) { bodySize.height.toDp() }
                                        val popLeft = ((panelW * 0.42f).value * density).roundToInt()
                                        val popTop = (58f * density).roundToInt()
                                        Box(
                                            Modifier
                                                .wrapContentSize(Alignment.TopStart, unbounded = true)
                                                .offset { IntOffset(bodyOff.x - popLeft, bodyOff.y - popTop) }
                                                .blur(14.dp)
                                        ) {
                                            bodyContent(Modifier.requiredSize(bw, bh))
                                        }
                                    }
                                } else null
                            EmojiGlassPopup(
                                data = emojiData,
                                pal = pal,
                                recents = recentEmoji,
                                onPick = pickEmojiAndRemember,
                                onSearch = { emojiSearch = "" },
                                onClose = { emojiOpen = false; emojiSearch = null },
                                backdrop = popupBackdrop
                            )
                        }
                    }
                }

                // ---------- 5. 2D FLOATING DRAG HANDLE + HIDE BUTTON ----------
                if ((floating && s.showHandle) || landscape) {
                    val handleBg = if (pal.isMochi) {
                        Brush.horizontalGradient(listOf(Color(0xF0FFFFFF), Color(0xF0F4E8FF)))
                    } else {
                        Brush.horizontalGradient(listOf(Color(0xB826211D), Color(0xB8181512)))
                    }
                    val handleBorder = if (pal.isMochi) Color.White else Color.White.copy(alpha = 0.36f)
                    val handleInk = if (pal.isMochi) Color(0xFF28155B) else Color.White
                    var pillCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    var lastHandleTap by remember { mutableLongStateOf(0L) }
                    val latestHide by rememberUpdatedState(onHideKeyboard)
                    val latestPosCb by rememberUpdatedState(onPositionChange)

                    Row(
                        modifier = Modifier.padding(top = 7.dp, bottom = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // 2D floating drag bar: uses screen coordinates so moving X & Y never jitters.
                        // Double-tap resets position to bottom-center; quick swipe down at bottom hides keyboard.
                        Row(
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(percent = 50))
                                .background(handleBg)
                                .border(0.9.dp, handleBorder, RoundedCornerShape(percent = 50))
                                .onGloballyPositioned { pillCoords = it }
                                .pointerInput(canDrag, freeHalf, maxLiftDp) {
                                    val loc = IntArray(2)
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        hostView.getLocationOnScreen(loc)
                                        val sc = pillCoords
                                        val startRoot = if (sc != null && sc.isAttached) sc.localToRoot(down.position) else down.position
                                        val startScreenX = loc[0] + startRoot.x
                                        val startScreenY = loc[1] + startRoot.y
                                        val startPosX = posX
                                        val startPosY = posY
                                        var moved = false
                                        var maxDownDy = 0f

                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!ch.pressed) {
                                                ch.consume()
                                                break
                                            }
                                            hostView.getLocationOnScreen(loc)
                                            val cc = pillCoords
                                            val curRoot = if (cc != null && cc.isAttached) cc.localToRoot(ch.position) else ch.position
                                            val dx = (loc[0] + curRoot.x) - startScreenX
                                            val dy = (loc[1] + curRoot.y) - startScreenY
                                            if (kotlin.math.hypot(dx, dy) > 5f * density) {
                                                moved = true
                                                ch.consume()
                                                if (canDrag) {
                                                    val halfPx = freeHalf.value * density
                                                    if (halfPx > 1f) {
                                                        posX = (startPosX + dx / halfPx).coerceIn(-1f, 1f)
                                                    }
                                                }
                                                posY = (startPosY - dy / density).coerceIn(0f, maxLiftDp)
                                                if (startPosY <= 2f && dy > maxDownDy) maxDownDy = dy
                                            }
                                        }

                                        if (!moved) {
                                            val now = SystemClock.uptimeMillis()
                                            if (now - lastHandleTap < 360L) {
                                                posX = 0f
                                                posY = 0f
                                                latestPosCb(0f, 0f)
                                                lastHandleTap = 0L
                                            } else {
                                                lastHandleTap = now
                                            }
                                        } else if (startPosY <= 2f && maxDownDy > 56f * density && posY <= 2f) {
                                            latestHide()
                                        } else {
                                            latestPosCb(posX, posY)
                                        }
                                    }
                                }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(handleInk.copy(alpha = 0.65f))
                            )
                            Box(
                                modifier = Modifier
                                    .width(54.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(handleInk.copy(alpha = 0.85f))
                            )
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(handleInk.copy(alpha = 0.65f))
                            )
                        }

                        // Dedicated Hide Keyboard button (essential in fullscreen games where nav bar is hidden)
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(handleBg)
                                .border(0.9.dp, handleBorder, CircleShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { latestHide() },
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(12.dp)) {
                                val p = Path().apply {
                                    moveTo(size.width * 0.14f, size.height * 0.30f)
                                    lineTo(size.width * 0.50f, size.height * 0.72f)
                                    lineTo(size.width * 0.86f, size.height * 0.30f)
                                }
                                drawPath(
                                    path = p,
                                    color = handleInk,
                                    style = Stroke(width = 2.0f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** AnimatedVisibility called where no layout scope is in reach (inside a Box that sits in a Column the call is ambiguous). */
@Composable
private fun PopupReveal(
    visible: Boolean,
    modifier: Modifier,
    enter: androidx.compose.animation.EnterTransition,
    exit: androidx.compose.animation.ExitTransition,
    content: @Composable androidx.compose.animation.AnimatedVisibilityScope.() -> Unit
) {
    AnimatedVisibility(visible = visible, modifier = modifier, enter = enter, exit = exit, content = content)
}

private fun togglePanel(current: OverlayPanel, target: OverlayPanel): OverlayPanel =
    if (current == target) OverlayPanel.NONE else target

// ---------------------------------------------------------------------------------------------
// Small pieces
// ---------------------------------------------------------------------------------------------

@Composable
private fun AiBadge(isMochi: Boolean = false, onClick: () -> Unit) {
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(
            if (isMochi) com.prismkey.app.R.drawable.mochi_ai_badge else com.prismkey.app.R.drawable.ai_badge
        ),
        contentDescription = "AI",
        modifier = Modifier
            .size(36.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
    )
}

@Composable
private fun TopIcon(icon: Painter, desc: String, tint: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(painter = icon, contentDescription = desc, tint = tint, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun ShortcutItem(
    icon: Painter,
    label: String,
    pal: GlassPalette,
    fontSize: androidx.compose.ui.unit.TextUnit,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(if (selected) pal.accent.copy(alpha = 0.28f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(horizontal = 5.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = pal.subText, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(3.dp))
        Text(
            text = label,
            color = if (selected) pal.text else pal.subText,
            fontSize = fontSize,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun ShiftIcon(color: Color, dp: Dp, filled: Boolean) {
    Canvas(modifier = Modifier.size(dp)) {
        val w = this.size.width
        val h = this.size.height
        val p = Path().apply {
            moveTo(w * 0.50f, h * 0.10f)
            lineTo(w * 0.90f, h * 0.50f)
            lineTo(w * 0.66f, h * 0.50f)
            lineTo(w * 0.66f, h * 0.88f)
            lineTo(w * 0.34f, h * 0.88f)
            lineTo(w * 0.34f, h * 0.50f)
            lineTo(w * 0.10f, h * 0.50f)
            close()
        }
        val round = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (filled) {
            drawPath(p, color)
            drawPath(p, color, style = round)
        } else {
            drawPath(p, color, style = round)
        }
    }
}

@Composable
private fun SmileyIcon(dp: Dp) {
    Canvas(modifier = Modifier.size(dp)) {
        val w = this.size.width
        val dark = Color(0xFF3A2A1C)
        drawCircle(Color.White)
        drawCircle(dark, radius = w * 0.07f, center = Offset(w * 0.35f, w * 0.40f))
        drawCircle(dark, radius = w * 0.07f, center = Offset(w * 0.65f, w * 0.40f))
        drawArc(
            color = dark,
            startAngle = 20f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(w * 0.25f, w * 0.30f),
            size = Size(w * 0.5f, w * 0.45f),
            style = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
        )
    }
}

private val NEVER: () -> Boolean = { false }

/**
 * One glass key, drawn to match the reference render:
 *  - frosted translucent disc, flat fill
 *  - rim light: crisp 1px edge + feathered inner light, brightest on the top-left and bottom-right
 *    arcs and fading across the middle (NOT a uniform white outline)
 *  - prism = the iridescent shift / return key (violet -> periwinkle -> mint) with a soft aura
 *  - onPress fires on finger DOWN; onClick fires on release (space bar only)
 *  - pressed = soft white veil, no glow, text colour never changes; read only in the draw phase
 */
@Composable
private fun GlassKey(
    modifier: Modifier,
    style: KeyStyle,
    onPress: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    extraInput: Modifier = Modifier,
    isForced: () -> Boolean = NEVER,
    prism: Boolean = false,
    prismActive: Boolean = false,
    dark: Boolean = false,
    mochiKind: MochiKeyKind = MochiKeyKind.LETTER,
    content: @Composable BoxScope.() -> Unit
) {
    val pal = style.pal
    // 0..1 = how strongly the soft light is showing; only ever read while drawing, so a key press never recomposes
    val press = remember { Animatable(0f) }
    val pressScope = rememberCoroutineScope()
    val currentPress by rememberUpdatedState(onPress)
    val interaction = remember { MutableInteractionSource() }
    if (onClick != null) {
        LaunchedEffect(interaction) {
            interaction.interactions.collect { i ->
                when (i) {
                    is PressInteraction.Press -> launch { press.animateTo(1f, tween(45)) }
                    is PressInteraction.Release, is PressInteraction.Cancel ->
                        launch { press.animateTo(0f, tween(260, easing = FastOutSlowInEasing)) }
                    else -> Unit
                }
            }
        }
    }

    Box(
        modifier = modifier
            .then(
                when {
                    prism -> Modifier
                    pal.isMochi -> Modifier
                        .shadow(
                            elevation = 4.dp,
                            shape = style.shape,
                            clip = false,
                            ambientColor = Color(0xFF6B5BC7).copy(alpha = 0.24f),
                            spotColor = Color(0xFF6B5BC7).copy(alpha = 0.26f)
                        )
                        .clip(style.shape)
                    else -> Modifier.clip(style.shape)
                }
            )
            .drawWithCache {
                val w = size.width
                val h = size.height
                val d = density
                val outline = style.shape.createOutline(size, layoutDirection, this)
                val radius = style.shape.topStart.toPx(Size(w, h), this)

                // ---- fill
                val fillBrush: Brush = when {
                    pal.isMochi && mochiKind == MochiKeyKind.SHIFT -> Brush.linearGradient(
                        0f to Color(0xFF96ECEF).copy(alpha = 0.80f),
                        0.50f to Color(0xFFB3B4FB).copy(alpha = 0.78f),
                        1f to Color(0xFFC69BFF).copy(alpha = 0.80f),
                        start = Offset(0f, 0f), end = Offset(w, h)
                    )
                    pal.isMochi && mochiKind == MochiKeyKind.BACKSPACE -> Brush.linearGradient(
                        0f to Color(0xFFD5CCFC).copy(alpha = 0.76f),
                        0.52f to Color(0xFFE1B2F4).copy(alpha = 0.76f),
                        1f to Color(0xFFF4C0EB).copy(alpha = 0.80f),
                        start = Offset(0f, 0f), end = Offset(w, h)
                    )
                    pal.isMochi && mochiKind == MochiKeyKind.NUMBERS -> Brush.linearGradient(
                        0f to Color(0xFFF7A9DE).copy(alpha = 0.80f),
                        0.52f to Color(0xFFDFB0F4).copy(alpha = 0.78f),
                        1f to Color(0xFFC8AFF9).copy(alpha = 0.78f),
                        start = Offset(0f, 0f), end = Offset(w, h)
                    )
                    pal.isMochi && mochiKind == MochiKeyKind.GLOBE -> Brush.linearGradient(
                        0f to Color(0xFF98ECEE).copy(alpha = 0.80f),
                        0.50f to Color(0xFFA8C9FA).copy(alpha = 0.78f),
                        1f to Color(0xFFC39DFC).copy(alpha = 0.80f),
                        start = Offset(0f, 0f), end = Offset(w, h)
                    )
                    pal.isMochi && mochiKind == MochiKeyKind.RETURN -> Brush.linearGradient(
                        0f to Color(0xFF84C4FE).copy(alpha = 0.80f),
                        0.50f to Color(0xFFA3AEFD).copy(alpha = 0.78f),
                        1f to Color(0xFFC493FD).copy(alpha = 0.82f),
                        start = Offset(0f, 0f), end = Offset(w, h)
                    )
                    pal.isMochi -> Brush.verticalGradient(
                        listOf(pal.keyTop, pal.keyBottom)
                    )
                    prism -> Brush.linearGradient(
                        listOf(
                            Color(if (prismActive) 0xFFC8A2F3 else 0xFFD6BCF4),
                            Color(0xFFE6DEF8),
                            Color(if (prismActive) 0xFFA3EEE6 else 0xFFB8EEE9)
                        ),
                        start = Offset(w * 0.80f, 0f), end = Offset(w * 0.20f, h)
                    )
                    else -> Brush.linearGradient(
                        if (dark) listOf(pal.fnTop, pal.fnBottom) else listOf(pal.keyTop, pal.keyBottom),
                        start = Offset(0f, 0f), end = Offset(w, h)
                    )
                }
                val highlight = Brush.radialGradient(
                    listOf(Color.White.copy(alpha = if (prism) 0.38f else if (pal.isMochi) 0.34f else 0.10f), Color.Transparent),
                    center = Offset(w * 0.28f, h * 0.20f), radius = w * 0.80f
                )
                val mochiTopGlassSheen = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.42f), Color.Transparent),
                    endY = h * 0.46f
                )

                // ---- rim light (diagonal: bright top-left + bottom-right, dim in between; luminous frosted glass rim in Mochi)
                val rimA = if (pal.isMochi) {
                    0.96f
                } else {
                    pal.keyBorderTop.alpha.coerceIn(0.2f, 0.9f) * (if (dark) 0.78f else 1f) * (if (prism) 1.15f else 1f)
                }
                fun rim(scale: Float): Brush {
                    val a = (rimA * scale).coerceAtMost(1f)
                    return Brush.linearGradient(
                        0f to Color.White.copy(alpha = a),
                        0.32f to Color.White.copy(alpha = a * 0.20f),
                        0.68f to Color.White.copy(alpha = a * 0.16f),
                        1f to Color.White.copy(alpha = a * 0.85f),
                        start = Offset(0f, 0f), end = Offset(w, h)
                    )
                }
                val feather3 = rim(0.16f)
                val feather2 = rim(0.26f)
                val feather1 = rim(0.42f)
                val crisp = rim(1.0f)

                // ---- soft aura around the prism key (lavender on top, mint at the bottom)
                val aura = Brush.verticalGradient(
                    listOf(Color(0xFFCBA6F6), Color(0xFF8BE8E1)), startY = 0f, endY = h
                )

                onDrawBehind {
                    if (prism) {
                        val steps = listOf(7f to 0.035f, 4.5f to 0.06f, 2.2f to 0.10f)
                        for ((e, a) in steps) {
                            val ex = e * d
                            drawRoundRect(
                                brush = aura,
                                topLeft = Offset(-ex, -ex),
                                size = Size(w + ex * 2, h + ex * 2),
                                cornerRadius = CornerRadius(radius + ex),
                                alpha = a
                            )
                        }
                    }
                    drawOutline(outline, fillBrush)
                    if (pal.isMochi && mochiKind == MochiKeyKind.SPACE) {
                        drawMochiSpacebarGlassWash()
                    }
                    drawOutline(outline, highlight)
                    if (pal.isMochi) {
                        drawOutline(outline, mochiTopGlassSheen)
                    }
                    if (isForced()) {
                        drawOutline(outline, Color.White.copy(alpha = 0.30f))
                    }
                    val pv = press.value
                    if (pv > 0.002f) {
                        // pressed: a soft white light that is brightest in the middle and fades out towards the
                        // edges. Drawn inside the key only (no glow outside it), the label colour never changes.
                        drawOutline(
                            outline,
                            Brush.radialGradient(
                                0f to Color.White.copy(alpha = 0.92f * pv),
                                0.55f to Color.White.copy(alpha = 0.42f * pv),
                                1f to Color.White.copy(alpha = 0.12f * pv),
                                center = Offset(w / 2f, h / 2f),
                                radius = kotlin.math.hypot(w, h) * 0.5f
                            )
                        )
                    }
                    drawOutline(outline, feather3, style = Stroke(width = 7f * d))
                    drawOutline(outline, feather2, style = Stroke(width = 4.5f * d))
                    drawOutline(outline, feather1, style = Stroke(width = 2.4f * d))
                    drawOutline(outline, crisp, style = Stroke(width = 1.1f * d))
                }
            }
            .then(extraInput)
            .then(
                if (onPress != null) Modifier.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitFirstDown(requireUnconsumed = false)
                            pressScope.launch { press.animateTo(1f, tween(45)) }
                            currentPress?.invoke()
                            waitForUpOrCancellation()
                            pressScope.launch { press.animateTo(0f, tween(260, easing = FastOutSlowInEasing)) }
                        }
                    }
                } else Modifier
            )
            .then(
                if (onClick != null) Modifier.clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onClick
                ) else Modifier
            ),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun KeyLabel(label: String, style: KeyStyle, hint: String? = null) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
        Text(
            text = label,
            color = style.pal.text,
            fontSize = style.fontSp.sp,
            fontWeight = if (style.pal.isMochi) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(fontSize = style.fontSp.sp)
        )
        if (hint != null) {
            Text(
                text = hint,
                color = style.pal.subText.copy(alpha = 0.75f),
                fontSize = (style.fontSp * 0.38f).coerceAtLeast(7f).sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 5.dp)
            )
        }
    }
}

/** Myanmar combining signs need a dotted circle in front so they are visible on a key. */
private fun mmLabel(key: String): String {
    val c = key.firstOrNull() ?: return key
    val combining = c.code in 0x102B..0x103E
    return if (combining) "◌$key" else key
}

@Composable
private fun KeyRow(
    keys: List<String>,
    style: KeyStyle,
    modifier: Modifier = Modifier,
    hints: List<String>? = null,
    mm: Boolean = false,
    fill: Boolean = false,   // true: take the height the parent gives (animated rows)
    onKey: (String) -> Unit
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(style.gap)
    ) {
        keys.forEachIndexed { i, key ->
            GlassKey(
                modifier = Modifier
                    .weight(1f)
                    .then(if (fill) Modifier.fillMaxHeight() else Modifier.height(style.height)),
                style = style,
                onPress = { onKey(key) }
            ) { KeyLabel(if (mm) mmLabel(key) else key, style, hints?.getOrNull(i)) }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Key grid
// ---------------------------------------------------------------------------------------------

// Myanmar Unicode layout, page 1: 3 rows (same shape as English)
private val MM_P1 = listOf(
    listOf("ဆ", "တ", "န", "မ", "အ", "ပ", "က", "င", "သ", "စ"),
    listOf("ေ", "ျ", "ိ", "်", "ါ", "့", "ြ", "ု", "ူ", "း"),
    listOf("ဖ", "ထ", "ခ", "လ", "ဘ", "ည", "ာ", "ယ")
)

// Extra first row of the 4-row Myanmar keyboard (letters page / shift page)
private val MM_TOP1 = listOf("ဈ", "ဝ", "ဋ", "ုံ", "ော", "ြော်", "ရ", "ဂ", "ဟ", "၏")
private val MM_TOP2 = listOf("၁", "၂", "၃", "၄", "၅", "၆", "၇", "၈", "၉", "၀")
private val NUM_HINTS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

// Myanmar Unicode layout, page 2 (shift): 3 rows
private val MM_P2 = listOf(
    listOf("ဉ", "ဋ္ဋ", "ဍ္ဍ", "၎င်း", "ဤ", "ဦ", "ဥ", "ဩ", "ဿ", "ဏ္ဍ"),
    listOf("ဗ", "ှ", "ီ", "္", "ွ", "ံ", "ဲ", "ဒ", "ဓ", "ဂ"),
    listOf("ဇ", "ဌ", "ဃ", "ဠ", "ဍ", "ဎ", "ဧ", "ဪ")
)

// Separate layout opened by the "?၁၂၃" key: Myanmar digits, the extra letters, punctuation
private val MM_SYM = listOf(
    listOf("၁", "၂", "၃", "၄", "၅", "၆", "၇", "၈", "၉", "၀"),
    listOf("ဈ", "ဝ", "ဋ", "ုံ", "ော", "ြော်", "ရ", "ဂ", "ဟ", "၏"),
    listOf("၊", "။", "?", "!", ".", ",", ":")
)

/**
 * Children: [extra Myanmar row, row1, row2, row3, row4]. Total height is constant; `morph` (0 = English,
 * 1 = Myanmar letters) is read only while measuring, so animating it never recomposes the keys.
 */
@Composable
private fun MorphRows(
    morph: androidx.compose.runtime.State<Float>,
    h5: Dp,
    gap: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    androidx.compose.ui.layout.Layout(content = content, modifier = modifier) { measurables, constraints ->
        val t = morph.value
        val g = gap.roundToPx()
        val full = h5.roundToPx()
        val h4 = (full * 5 + g) / 4f
        val rowH = (h4 + (full - h4) * t).toInt()
        val extraH = ((full + g) * t).toInt()
        val totalH = full * 5 + g * 4
        val w = constraints.maxWidth
        val placeables = measurables.mapIndexed { idx, m ->
            if (idx == 0) m.measure(androidx.compose.ui.unit.Constraints.fixed(w, extraH))
            else m.measure(androidx.compose.ui.unit.Constraints.fixed(w, rowH))
        }
        layout(w, totalH) {
            var y = 0
            placeables.forEachIndexed { idx, pl ->
                pl.place(0, y)
                y += if (idx == 0) extraH else rowH + g
            }
        }
    }
}

@Composable
private fun MainKeyboardKeys(
    style: KeyStyle,   // height = height of a key in the 5-row Myanmar layout
    keyW: Dp,
    lang: KeyboardLang,
    page: KeyboardPage,
    isShifted: Boolean,
    shiftMode: Int,
    onKeyPress: (String) -> Unit,
    onToggleShift: () -> Unit,
    onBackspace: () -> Unit,
    onDeleteWord: () -> Unit,
    onTogglePage: () -> Unit,
    onToggleEmoji: () -> Unit,
    onSpace: () -> Unit,
    onMoveCursor: (Int) -> Unit,
    onEnter: () -> Unit,
    onToggleLang: () -> Unit
) {
    val isLetters = page == KeyboardPage.LETTERS
    val mm4 = lang == KeyboardLang.MM && isLetters
    // The keyboard keeps ONE fixed total height. English (4 rows) and Myanmar letters (5 rows) share it:
    // the 5th row grows in while the other rows get shorter. The animated value is only read in the
    // layout / draw phase (MorphRows), so the switch never recomposes the keys frame by frame.
    val morph = animateFloatAsState(
        targetValue = if (mm4) 1f else 0f,
        animationSpec = tween(180, easing = FastOutSlowInEasing),
        label = "langMorph"
    )
    // labels swap under a quick fade so the new layout does not "pop"
    val labelAlpha = remember { androidx.compose.animation.core.Animatable(1f) }
    var shownLang by remember { mutableStateOf(lang) }
    LaunchedEffect(lang) {
        if (shownLang != lang) {
            shownLang = lang
            labelAlpha.snapTo(0.3f)
            labelAlpha.animateTo(1f, tween(190, easing = FastOutSlowInEasing))
        }
    }
    val h5 = style.height
    val pal = style.pal
    // dotted-circle labels for Myanmar combining signs (letters page + the ?၁၂၃ page)
    val mm = lang == KeyboardLang.MM && (isLetters || page == KeyboardPage.MM_SYMBOLS)

    // rows[0], rows[1], rows[2] = three full rows; rows[3] = keys between shift and backspace
    val rows: List<List<String>> = when {
        page == KeyboardPage.MM_SYMBOLS -> MM_SYM
        page == KeyboardPage.SYMBOLS -> listOf(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
            listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/"),
            listOf(".", ",", "။", "၊", "?", "!", ":")
        )
        page == KeyboardPage.SYMBOLS2 -> listOf(
            listOf("*", "=", "%", "~", "^", "|", "\\", "<", ">", ";"),
            listOf("[", "]", "{", "}", "¥", "£", "€", "•", "°", "©"),
            listOf("'", "\"", "…", "×", "÷", "±", "™")
        )
        lang == KeyboardLang.EN -> {
            val r1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
            val r2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
            val r3 = listOf("z", "x", "c", "v", "b", "n", "m")
            if (isShifted) listOf(r1.map { it.uppercase() }, r2.map { it.uppercase() }, r3.map { it.uppercase() })
            else listOf(r1, r2, r3)
        }
        else -> if (isShifted) MM_P2 else MM_P1
    }

    val scope = rememberCoroutineScope()
    val currentBackspace by rememberUpdatedState(onBackspace)
    val currentDeleteWord by rememberUpdatedState(onDeleteWord)

    // every page: 2 full rows + (side key, last keys, backspace) + bottom row
    val topRows = rows.take(2)
    val lastKeys = rows[2]
    val sideWeight = if (lastKeys.size >= 8) 1f else 1.5f

    // keep the row content while it animates out when switching back to English
    val extraRow = if (mm4 && isShifted) MM_TOP2 else MM_TOP1

    MorphRows(
        morph = morph,
        h5 = h5,
        gap = style.gap,
        modifier = Modifier.graphicsLayer { alpha = labelAlpha.value }
    ) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
            .graphicsLayer { alpha = morph.value }
    ) {
        Column(modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true)) {
            KeyRow(
                keys = extraRow,
                style = style,
                hints = NUM_HINTS,
                mm = true,
                onKey = onKeyPress
            )
            Spacer(Modifier.height(style.gap))
        }
    }
        topRows.forEachIndexed { idx, r ->
            KeyRow(
                keys = r,
                style = style,
                mm = mm,
                fill = true,
                hints = null,
                modifier = Modifier.padding(
                    horizontal = if (idx == 1 && r.size == 9) (keyW + style.gap) / 2 else 0.dp
                ),
                onKey = onKeyPress
            )
        }

        // Shift | keys | backspace
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(style.gap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val shiftActive = isLetters && isShifted
            val locked = isLetters && shiftMode == 2
            GlassKey(
                modifier = Modifier
                    .weight(sideWeight)
                    .fillMaxHeight(),
                style = style,
                dark = true,
                mochiKind = MochiKeyKind.SHIFT,
                isForced = { shiftActive },
                onPress = onToggleShift
            ) {
                if (isLetters) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ShiftIcon(
                            color = pal.text,
                            dp = (style.fontSp * 1.1f).dp,
                            filled = shiftActive
                        )
                        if (locked) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .width((style.fontSp * 0.9f).dp)
                                    .height(2.5.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(pal.text)
                            )
                        }
                    }
                } else {
                    Text(
                        text = when {
                            lang == KeyboardLang.MM -> if (page == KeyboardPage.SYMBOLS) "1/2" else "2/2"
                            page == KeyboardPage.SYMBOLS -> "=\\<"
                            else -> "123"
                        },
                        color = pal.text,
                        fontSize = (style.fontSp * 0.6f).sp,
                        fontWeight = FontWeight.Normal
                    )
                }
            }

            lastKeys.forEach { key ->
                GlassKey(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    style = style,
                    onPress = { onKeyPress(key) }
                ) { KeyLabel(if (mm) mmLabel(key) else key, style) }
            }

            // Backspace: tap, or hold to repeat (then deletes whole words).
            var bsPressed by remember { mutableStateOf(false) }
            GlassKey(
                modifier = Modifier
                    .weight(sideWeight)
                    .fillMaxHeight(),
                style = style,
                dark = true,
                mochiKind = MochiKeyKind.BACKSPACE,
                isForced = { bsPressed },
                extraInput = Modifier.pointerInput(Unit) {
                    // swipe left on backspace = delete whole words
                    var acc = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { acc = 0f },
                        onDragEnd = { acc = 0f },
                        onDragCancel = { acc = 0f },
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            acc += amount
                            if (acc < -48f) {
                                currentDeleteWord()
                                acc = 0f
                            }
                        }
                    )
                }.pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            bsPressed = true
                            currentBackspace()
                            val job = scope.launch {
                                delay(380)
                                var n = 0
                                while (true) {
                                    if (n < 14) currentBackspace() else currentDeleteWord()
                                    n++
                                    delay(if (n < 14) 55L else 140L)
                                }
                            }
                            tryAwaitRelease()
                            job.cancel()
                            bsPressed = false
                        }
                    )
                }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = "Backspace",
                    tint = pal.text,
                    modifier = Modifier.size((style.fontSp * 1.25f).dp)
                )
            }
        }

        // Bottom row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(style.gap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // symbols / numbers key
            GlassKey(
                modifier = Modifier
                    .weight(1.5f)
                    .fillMaxHeight(),
                style = style,
                dark = true,
                mochiKind = MochiKeyKind.NUMBERS,
                onPress = onTogglePage
            ) {
                Text(
                    text = if (!isLetters) "ABC" else if (lang == KeyboardLang.MM) "?၁၂၃" else "123",
                    color = pal.text,
                    fontSize = (style.fontSp * 0.78f).sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    softWrap = false
                )
            }

            // language switch key (EN <-> မြန်မာ)
            GlassKey(
                modifier = Modifier
                    .weight(1.5f)
                    .fillMaxHeight(),
                style = style,
                dark = true,
                mochiKind = MochiKeyKind.GLOBE,
                onPress = onToggleLang
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_language),
                    contentDescription = "Language",
                    tint = pal.text,
                    modifier = Modifier.size((style.fontSp * 1.2f).dp)
                )
            }

            var spaceDrag by remember { mutableFloatStateOf(0f) }
            GlassKey(
                modifier = Modifier
                    .weight(6.6f)
                    .fillMaxHeight(),
                style = style,
                mochiKind = MochiKeyKind.SPACE,
                extraInput = Modifier.pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = { spaceDrag = 0f },
                        onDragCancel = { spaceDrag = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            spaceDrag += dragAmount
                            if (spaceDrag > 22f) {
                                onMoveCursor(1)
                                spaceDrag = 0f
                            } else if (spaceDrag < -22f) {
                                onMoveCursor(-1)
                                spaceDrag = 0f
                            }
                        }
                    )
                },
                onClick = onSpace
            ) {
                if (pal.isMochi) {
                    Image(
                        painter = painterResource(R.drawable.mochi_spacebar_art),
                        contentDescription = "Space",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "space",
                            color = pal.text,
                            fontSize = (style.fontSp * 0.78f).sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(0.4f, 1f, 0.4f).forEach { a ->
                                Box(
                                    modifier = Modifier
                                        .size(3.5.dp)
                                        .clip(CircleShape)
                                        .background(pal.text.copy(alpha = a))
                                )
                            }
                        }
                    }
                }
            }

            // return: same dark glass style as the delete key (iridescent cyan-pink in Mochi)
            GlassKey(
                modifier = Modifier
                    .weight(3.4f)
                    .fillMaxHeight(),
                style = style,
                dark = true,
                mochiKind = MochiKeyKind.RETURN,
                onPress = onEnter
            ) {
                Text(
                    text = if (pal.isMochi) "return ↵" else "return",
                    color = pal.text,
                    fontSize = (style.fontSp * 0.78f).sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Overlay drawer (clipboard, notes, snippets, AI rewrite, emoji, stickers)
// ---------------------------------------------------------------------------------------------

private val EMOJIS = listOf(
    "😀", "😂", "🤣", "😊", "🥰", "😍", "😘", "😎", "🤩", "😭",
    "😅", "😴", "🤔", "😏", "🙄", "😢", "😡", "🥳", "🤗", "😇",
    "👍", "👎", "👏", "🙏", "🤝", "💪", "👌", "✌️", "🤞", "🫶",
    "❤️", "💔", "💯", "🔥", "✨", "⚡", "🎉", "🎁", "🎵", "☕",
    "🚀", "🌙", "☀️", "🌈", "🐱", "🐶", "🌸", "🍀", "🍕", "🍜"
)

private val STICKERS = listOf(
    "🎉🎉🎉", "❤️❤️❤️", "👍👍👍", "🔥🔥🔥",
    "(≧▽≦)", "(｡♥‿♥｡)", "ʕ•ᴥ•ʔ", "٩(◕‿◕｡)۶",
    "(づ｡◕‿‿◕｡)づ", "ヽ(´▽`)/", "＼(^o^)／", "( ͡° ͜ʖ ͡°)",
    "¯\\_(ツ)_/¯", "(╯°□°)╯︵ ┻━┻", "(T_T)", "(ง •̀_•́)ง"
)

@Composable
private fun OverlayDrawer(
    height: Dp,
    pal: GlassPalette,
    panel: OverlayPanel,
    clipboardHistory: List<String>,
    quickNotes: List<QuickNote>,
    snippets: List<SnippetItem>,
    previewText: String,
    onClose: () -> Unit,
    onSwitch: (OverlayPanel) -> Unit,
    onPaste: (String) -> Unit,
    onClearClipboard: () -> Unit,
    onAddNote: (String) -> Unit,
    onDeleteNote: (Long) -> Unit,
    onAiRewrite: (String) -> Unit,
    clipImages: List<ClipImage>,
    onPasteImage: (ClipImage) -> Unit,
    emojiData: EmojiData?,
    onEmojiPick: (String) -> Unit,
    onEmojiSearch: () -> Unit
) {
    val rowBg = pal.chipFill
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(18.dp))
            .background(pal.pill)
            .padding(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when (panel) {
                    OverlayPanel.CLIPBOARD -> "Clipboard History"
                    OverlayPanel.NOTES -> "Quick Notes"
                    OverlayPanel.SNIPPETS -> "Smart Snippets"
                    OverlayPanel.AI_REWRITE -> "AI Rewrite Tone"
                    OverlayPanel.EMOJI -> "Emojis"
                    OverlayPanel.STICKERS -> "Stickers"
                    OverlayPanel.NONE -> ""
                },
                color = pal.text,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (panel == OverlayPanel.CLIPBOARD) {
                    Text(
                        "Snippets ›", color = pal.accent, fontSize = 12.sp,
                        modifier = Modifier.clickable { onSwitch(OverlayPanel.SNIPPETS) }
                    )
                    if (clipboardHistory.isNotEmpty()) {
                        Text(
                            "Clear", color = Color(0xFFFCA5A5), fontSize = 12.sp,
                            modifier = Modifier.clickable { onClearClipboard() }
                        )
                    }
                }
                if (panel == OverlayPanel.SNIPPETS) {
                    Text(
                        "‹ Clipboard", color = pal.accent, fontSize = 12.sp,
                        modifier = Modifier.clickable { onSwitch(OverlayPanel.CLIPBOARD) }
                    )
                }
                if (panel == OverlayPanel.NOTES && previewText.isNotBlank()) {
                    Text(
                        "+ Save Current", color = pal.accent, fontSize = 12.sp,
                        modifier = Modifier.clickable { onAddNote(previewText) }
                    )
                }
                Text(
                    "✕", color = pal.text, fontSize = 15.sp,
                    modifier = Modifier.clickable { onClose() }
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        when (panel) {
            OverlayPanel.CLIPBOARD -> {
                if (clipboardHistory.isEmpty() && clipImages.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Copy ကူးထားသောစာများ ဤနေရာတွင် ပေါ်ပါမည်", color = pal.subText, fontSize = 12.sp)
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (clipImages.isNotEmpty()) {
                            item {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(clipImages) { img ->
                                        Image(
                                            bitmap = img.thumb.asImageBitmap(),
                                            contentDescription = "Copied image",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(78.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(rowBg)
                                                .clickable { onPasteImage(img) }
                                        )
                                    }
                                }
                            }
                        }
                        items(clipboardHistory) { clip ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(rowBg)
                                    .clickable { onPaste(clip) }
                                    .padding(8.dp)
                            ) {
                                Text(clip, color = pal.text, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            OverlayPanel.NOTES -> {
                if (quickNotes.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("စာရိုက်ပြီး '+ Save Current' နှိပ်၍ မှတ်ထားနိုင်သည်", color = pal.subText, fontSize = 12.sp)
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(quickNotes) { note ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(rowBg)
                                    .clickable { onPaste(note.text) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    note.text, color = pal.text, fontSize = 12.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "🗑", fontSize = 13.sp,
                                    modifier = Modifier
                                        .padding(start = 8.dp)
                                        .clickable { onDeleteNote(note.id) }
                                )
                            }
                        }
                    }
                }
            }

            OverlayPanel.SNIPPETS -> {
                LazyColumn(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(snippets) { sn ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(rowBg)
                                .clickable { onPaste(sn.content) }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(sn.trigger, color = pal.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(sn.content, color = pal.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            OverlayPanel.AI_REWRITE -> {
                val tones = listOf(
                    "Professional & Polite" to "Formal (ယဉ်ကျေး/ရုံးသုံး)",
                    "Friendly & Casual" to "Casual (ပေါ့ပေါ့ပါးပါး)",
                    "Grammatically Correct & Clear" to "Fix Grammar (သဒ္ဒါပြင်)",
                    "Short & Concise" to "Shorter (အတိုချုံး)"
                )
                LazyColumn(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(tones) { (styleName, label) ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(pal.accent.copy(alpha = 0.22f))
                                .border(0.7.dp, pal.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .clickable { onAiRewrite(styleName) }
                                .padding(10.dp)
                        ) {
                            Text(label, color = pal.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            OverlayPanel.EMOJI -> {
                EmojiPanel(
                    data = emojiData,
                    pal = pal,
                    gridHeight = (height - 130.dp).coerceAtLeast(60.dp),
                    onPick = onEmojiPick,
                    onSearch = onEmojiSearch
                )
            }

            OverlayPanel.STICKERS -> {
                LazyColumn(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(STICKERS.chunked(2)) { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { st ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(rowBg)
                                        .clickable { onPaste(st) }
                                        .padding(vertical = 9.dp, horizontal = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(st, color = pal.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            OverlayPanel.NONE -> {}
        }
    }
}


// ---------------------------------------------------------------------------------------------
// Emoji + clipboard popup pieces
// ---------------------------------------------------------------------------------------------

@Composable
private fun EmojiCircle(emoji: String, pal: GlassPalette, iconRes: Int? = null, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(pal.keyTop, pal.keyBottom)))
            .border(
                0.8.dp,
                Brush.verticalGradient(listOf(pal.keyBorderTop, pal.keyBorderBottom)),
                CircleShape
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = "Emoji",
                tint = pal.text,
                modifier = Modifier.size(18.dp)
            )
        } else {
            EmojiGlyph(emoji, 14.sp)
        }
    }
}

/** The two suggested emoji in ONE pill with a thin divider between them. */
@Composable
private fun EmojiPairPill(emojis: List<String>, pal: GlassPalette, onPick: (String) -> Unit) {
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier = Modifier
            .height(30.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(pal.keyTop, pal.keyBottom)))
            .border(0.8.dp, Brush.verticalGradient(listOf(pal.keyBorderTop, pal.keyBorderBottom)), shape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        emojis.forEachIndexed { i, e ->
            if (i > 0) {
                Box(
                    Modifier
                        .width(0.8.dp)
                        .height(16.dp)
                        .background(pal.keyBorderBottom)
                )
            }
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onPick(e) },
                contentAlignment = Alignment.Center
            ) { EmojiGlyph(e, 14.sp) }
        }
    }
}

/** Replaces the suggestion row while the emoji search is open: [query] [results ...] [x] */
@Composable
private fun EmojiSearchBar(
    query: String,
    results: List<String>,
    pal: GlassPalette,
    onPick: (String) -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(0.42f)
                .height(30.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(pal.pill)
                .border(0.8.dp, pal.accent.copy(alpha = 0.7f), RoundedCornerShape(percent = 50))
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = if (query.isEmpty()) "🔍 emoji ရှာရန်…" else "🔍 $query",
                color = if (query.isEmpty()) pal.subText else pal.text,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(modifier = Modifier.weight(0.58f).height(30.dp), contentAlignment = Alignment.CenterStart) {
            if (results.isEmpty()) {
                Text(
                    text = if (query.isEmpty()) "monkey / မျောက် / love" else "မတွေ့ပါ",
                    color = pal.subText,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(results) { e ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable { onPick(e) },
                            contentAlignment = Alignment.Center
                        ) { EmojiGlyph(e, 20.sp) }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(pal.keyTop, pal.keyBottom)))
                .clickable { onClose() },
            contentAlignment = Alignment.Center
        ) { Text("✕", color = pal.text, fontSize = 12.sp) }
    }
}

/** The emoji box: search pill, category tabs and a grid. */
@Composable
private fun EmojiPanel(
    data: EmojiData?,
    pal: GlassPalette,
    gridHeight: Dp,
    onPick: (String) -> Unit,
    onSearch: () -> Unit
) {
    if (data == null || data.categories.isEmpty()) {
        LazyColumn(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(EMOJIS.chunked(8)) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { e -> EmojiGlyph(e, 22.sp, modifier = Modifier.clickable { onPick(e) }) }
                }
            }
        }
        return
    }
    var cat by remember { mutableIntStateOf(0) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(pal.chipFill)
                .clickable { onSearch() }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text("🔍  Search emoji (ရှာရန်)", color = pal.subText, fontSize = 12.sp)
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(data.categories.indices.toList()) { i ->
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (i == cat) pal.accent.copy(alpha = 0.35f) else Color.Transparent)
                        .clickable { cat = i },
                    contentAlignment = Alignment.Center
                ) { Text(data.categories[i].icon, fontSize = 16.sp) }
            }
        }
        Spacer(Modifier.height(4.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(8),
            contentPadding = PaddingValues(bottom = 28.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(gridHeight)
                // soft fade at the bottom instead of a hard cut
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val fade = 34.dp.toPx().coerceAtMost(size.height)
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Black, Color.Transparent),
                            startY = size.height - fade,
                            endY = size.height
                        ),
                        topLeft = Offset(0f, size.height - fade),
                        size = Size(size.width, fade),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                    )
                }
        ) {
            gridItems(data.categories[cat.coerceIn(0, data.categories.size - 1)].emojis) { e ->
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clickable { onPick(e) },
                    contentAlignment = Alignment.Center
                ) { EmojiGlyph(e, 24.sp) }
            }
        }
    }
}

/**
 * Dedicated floating clipboard overlay rendered inside PrismKeyService's hardware-blurred sub-window
 * so BOTH the clipboard card AND the main keyboard keep full Android 12+ glass blur simultaneously.
 */
@Composable
internal fun ClipPopupOverlay(
    popup: ClipPopup,
    settings: KeyboardSettings,
    maxCardW: Dp,
    blurActive: Boolean,
    onPaste: () -> Unit,
    onDismiss: () -> Unit
) {
    val pal = remember(settings.style, settings.theme, settings.glassOpacityPct) {
        paletteFor(settings.style, settings.theme, settings.glassOpacityPct / 100f)
    }
    ClipPopupCard(
        popup = popup,
        pal = pal,
        maxCardW = maxCardW,
        blurActive = blurActive,
        onPaste = onPaste,
        onDismiss = onDismiss
    )
}

/** Small floating glass card over the chat box: the thing that was just copied. Tap = paste, x = dismiss. */
@Composable
private fun ClipPopupCard(
    popup: ClipPopup,
    pal: GlassPalette,
    maxCardW: Dp,
    blurActive: Boolean = false,
    onPaste: () -> Unit,
    onDismiss: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val glassBg = when {
        pal.isMochi -> Brush.verticalGradient(
            listOf(
                Color(0xFFF6ECFF).copy(alpha = if (blurActive) 0.66f else 0.92f),
                Color(0xFFE5ECFF).copy(alpha = if (blurActive) 0.74f else 0.95f)
            )
        )
        else -> Brush.verticalGradient(
            listOf(
                Color(0xFF524A43).copy(alpha = if (blurActive) 0.44f else 0.68f),
                Color(0xFF28231F).copy(alpha = if (blurActive) 0.54f else 0.78f)
            )
        )
    }
    Row(
        modifier = Modifier
            .widthIn(max = maxCardW)
            .then(
                if (blurActive) Modifier else Modifier.shadow(
                    12.dp, shape, clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.28f),
                    spotColor = Color.Black.copy(alpha = 0.38f)
                )
            )
            .clip(shape)
            .background(glassBg)
            .drawBehind {
                drawRect(
                    Brush.linearGradient(
                        0f to Color.White.copy(alpha = if (blurActive) 0.26f else 0.20f),
                        0.45f to Color.Transparent,
                        1f to Color.White.copy(alpha = 0.08f),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                )
            }
            .border(
                1.2.dp,
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = if (pal.isMochi) 0.92f else 0.64f),
                    0.5f to Color.White.copy(alpha = 0.20f),
                    1f to Color.White.copy(alpha = if (pal.isMochi) 0.72f else 0.45f)
                ),
                shape
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onPaste() }
            .padding(start = 10.dp, top = 7.dp, bottom = 7.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val img = popup.image
        if (img != null) {
            Image(
                bitmap = img.thumb.asImageBitmap(),
                contentDescription = "Copied image",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_clipboard),
                contentDescription = null,
                tint = if (pal.isMochi) pal.text else Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = if (img != null) "Photo copied" else (popup.text ?: ""),
            color = if (pal.isMochi) pal.text else Color.White,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.50f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "Dismiss",
                tint = Color.White,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

/** Dark smoky glass used by both emoji popups. */
private fun Modifier.emojiGlass(shape: RoundedCornerShape, pal: GlassPalette, solidBase: Boolean = false): Modifier = this
    .shadow(
        18.dp, shape, clip = false,
        ambientColor = Color.Black.copy(alpha = 0.35f),
        spotColor = Color.Black.copy(alpha = 0.45f)
    )
    .clip(shape)
    .background(
        when {
            pal.isMochi -> Brush.verticalGradient(listOf(Color(0xFFF1E0FF).copy(alpha = 0.94f), Color(0xFFE2EEFF).copy(alpha = 0.96f)))
            solidBase -> Brush.verticalGradient(listOf(pal.panelTop.copy(alpha = 1f), pal.panelBottom.copy(alpha = 1f)))
            else -> Brush.verticalGradient(listOf(Color(0xFF2B2622).copy(alpha = 0.78f), Color(0xFF1B1815).copy(alpha = 0.86f)))
        }
    )
    .drawBehind {
        drawRect(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.16f),
                0.45f to Color.Transparent,
                1f to Color.White.copy(alpha = 0.06f),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
        )
    }
    .border(
        1.2.dp,
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.55f),
            0.5f to Color.White.copy(alpha = 0.16f),
            1f to Color.White.copy(alpha = 0.40f)
        ),
        shape
    )

@Composable
private fun SearchPill(modifier: Modifier, label: String, dim: Boolean, isMochi: Boolean = false, onClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(percent = 50)
    val ink = if (isMochi) Color(0xFF261354) else Color.White
    Row(
        modifier = modifier
            .height(30.dp)
            .clip(shape)
            .background(if (isMochi) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.20f))
            .border(0.8.dp, if (isMochi) Color.White else Color.White.copy(alpha = 0.28f), shape)
            .then(
                if (onClick != null) Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onClick() } else Modifier
            )
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = ink.copy(alpha = 0.85f),
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            color = ink.copy(alpha = if (dim) 0.62f else 1f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WhiteCloseButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.94f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = "Close",
            tint = Color(0xFF2B2622),
            modifier = Modifier.size(15.dp)
        )
    }
}

/** One emoji cell: pops slightly while the finger is down. */
@Composable
private fun EmojiCell(e: String, onPick: (String) -> Unit) {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (down) 0.82f else 1f, tween(110), label = "emojiCell")
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .graphicsLayer { scaleX = sc; scaleY = sc }
            .clickable(interactionSource = src, indication = null) { onPick(e) },
        contentAlignment = Alignment.Center
    ) { EmojiGlyph(e, 25.sp) }
}

/**
 * The emoji box as a floating glass popup that sits on top of the keys (right side, under the top bar):
 * [search pill][x], a row block of recent emoji, a thin divider, then a 5-column grid of every emoji.
 */
@Composable
private fun EmojiGlassPopup(
    data: EmojiData?,
    pal: GlassPalette,
    recents: List<String>,
    onPick: (String) -> Unit,
    onSearch: () -> Unit,
    onClose: () -> Unit,
    backdrop: (@Composable () -> Unit)? = null
) {
    val shape = RoundedCornerShape(24.dp)
    val quick = remember(recents.toList()) {
        (recents.take(5) + EmojiArt.primary + recents.drop(5) + EMOJIS).distinct().take(20)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .emojiGlass(shape, pal, solidBase = backdrop != null)
            // swallow touches so nothing under the popup gets typed
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        if (backdrop != null) {
            // blurred copy of what is behind (the keys), not touchable
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clipToBounds()
                    .clearAndSetSemantics { }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                e.changes.forEach { it.consume() }
                            }
                        }
                    }
            ) { backdrop() }
            // smoky tint over the blur (pastel veil in Mochi theme)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        if (pal.isMochi) Brush.verticalGradient(listOf(Color(0xFFF5E6FF).copy(alpha = 0.70f), Color(0xFFE5F0FF).copy(alpha = 0.74f)))
                        else Brush.verticalGradient(listOf(Color(0xFF2B2622).copy(alpha = 0.52f), Color(0xFF1B1815).copy(alpha = 0.60f)))
                    )
                    .drawBehind {
                        drawRect(
                            Brush.linearGradient(
                                0f to Color.White.copy(alpha = 0.14f),
                                0.45f to Color.Transparent,
                                1f to Color.White.copy(alpha = 0.05f),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height)
                            )
                        )
                    }
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SearchPill(Modifier.weight(1f), "Search Emoji", dim = true, isMochi = pal.isMochi, onClick = onSearch)
                WhiteCloseButton(onClose)
            }
            Spacer(Modifier.height(8.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val fade = 30.dp.toPx().coerceAtMost(size.height)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startY = size.height - fade,
                                endY = size.height
                            ),
                            topLeft = Offset(0f, size.height - fade),
                            size = Size(size.width, fade),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                        )
                    },
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                gridItems(quick) { e -> EmojiCell(e, onPick) }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.28f))
                    )
                }
                if (data != null) {
                    data.categories.forEach { c -> gridItems(c.emojis) { e -> EmojiCell(e, onPick) } }
                }
            }
        }
    }
}

/** Compact search popup that floats above the keyboard while the search box is active. */
@Composable
private fun EmojiSearchCard(
    query: String,
    results: List<String>,
    pal: GlassPalette,
    width: Dp,
    onPick: (String) -> Unit,
    onClose: () -> Unit
) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = Modifier
            .padding(bottom = 8.dp)
            .width(width)
            .emojiGlass(shape, pal)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SearchPill(
                Modifier.weight(1f),
                if (query.isEmpty()) "Search Emoji" else query,
                dim = query.isEmpty(),
                isMochi = pal.isMochi,
                onClick = null
            )
            WhiteCloseButton(onClose)
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.CenterStart) {
            if (results.isEmpty()) {
                Text(
                    text = if (query.isEmpty()) "monkey / မျောက် / love" else "မတွေ့ပါ",
                    color = (if (pal.isMochi) pal.text else Color.White).copy(alpha = 0.62f),
                    fontSize = 13.sp,
                    maxLines = 1
                )
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(results) { e ->
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onPick(e) },
                            contentAlignment = Alignment.Center
                        ) { EmojiGlyph(e, 26.sp) }
                    }
                }
            }
        }
    }
}
