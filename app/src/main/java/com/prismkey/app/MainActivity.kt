package com.prismkey.app

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prismkey.app.data.KeyTheme
import com.prismkey.app.data.KeyboardStyle
import com.prismkey.app.data.KeyboardSettings
import com.prismkey.app.data.PrefsManager
import com.prismkey.app.ui.PrismKeyUI
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = PrefsManager(this)

        // one-time ask so the clipboard panel can list recent screenshots
        val mediaPerm = if (android.os.Build.VERSION.SDK_INT >= 33)
            android.Manifest.permission.READ_MEDIA_IMAGES else android.Manifest.permission.READ_EXTERNAL_STORAGE
        if (checkSelfPermission(mediaPerm) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
                .launch(mediaPerm)
        }

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF7F5AF0),
                    background = Color(0xFF131A28),
                    surface = Color(0xFF1E2230)
                )
            ) {
                SettingsScreen(
                    prefs = prefs,
                    onEnableKeyboard = {
                        startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                    },
                    onSelectKeyboard = {
                        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                        imm.showInputMethodPicker()
                    }
                )
            }
        }
    }
}

private val CardColor = Color(0x22FFFFFF)
private val GlassBorder = Brush.verticalGradient(listOf(Color(0x77FFFFFF), Color(0x1AFFFFFF)))
private val GlassFill = Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x14FFFFFF)))
private val AccentBrush = Brush.horizontalGradient(listOf(Color(0xFF67E8F9), Color(0xFFA78BFA)))
private val ScreenBrush = Brush.linearGradient(
    0f to Color(0xFF131A28),
    0.55f to Color(0xFF332F3A),
    1f to Color(0xFF4A3F3B)
)

@Composable
private fun SettingsScreen(
    prefs: PrefsManager,
    onEnableKeyboard: () -> Unit,
    onSelectKeyboard: () -> Unit
) {
    var apiKey by remember { mutableStateOf(prefs.geminiApiKey) }
    var aiPreset by remember { mutableStateOf(prefs.aiPreset) }
    var aiBaseUrl by remember { mutableStateOf(prefs.aiBaseUrl) }
    var aiModel by remember { mutableStateOf(prefs.aiModel) }
    var kb by remember { mutableStateOf(prefs.loadKeyboardSettings()) }
    var snippets by remember { mutableStateOf(prefs.getSnippets()) }
    var newTrigger by remember { mutableStateOf("") }
    var newContent by remember { mutableStateOf("") }
    var testText by remember { mutableStateOf("") }
    var savedBanner by remember { mutableStateOf(false) }

    // Every change is saved immediately and the real keyboard picks it up live.
    fun update(new: KeyboardSettings) {
        kb = new
        prefs.saveKeyboardSettings(new)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ScreenBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(
                    painter = painterResource(R.drawable.prismkey_logo),
                    contentDescription = "PrismKey",
                    modifier = Modifier.size(60.dp)
                )
                Column {
                    Text("PrismKey", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Floating Glassmorphism • AI • EN/မြန်မာ",
                        color = Color(0xFFA1A1AA),
                        fontSize = 13.sp
                    )
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton("1. Enable Keyboard", primary = true, onClick = onEnableKeyboard, modifier = Modifier.weight(1f))
                GlassButton("2. Select Keyboard", primary = false, onClick = onSelectKeyboard, modifier = Modifier.weight(1f))
            }
        }

        item {
            OutlinedTextField(
                colors = glassFieldColors(),
                value = testText,
                onValueChange = { testText = it },
                label = { Text("ဒီမှာ စမ်းရိုက်ကြည့်ပါ (ဥပမာ: 15000*3= သို့မဟုတ် /kpay )") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
        }

        // ---------------- LIVE PREVIEW ----------------
        item {
            SectionCard("Live Preview (ပြင်သမျှ ချက်ချင်းပြောင်းပါမည်)") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF3B3A4A), Color(0xFF8A7566), Color(0xFF2D3A45))
                            )
                        )
                        .padding(vertical = 12.dp)
                ) {
                    PrismKeyUI(
                        settings = kb,
                        previewText = "",
                        translatedPreview = null,
                        isAiLoading = false,
                        translateDir = 0,
                        suggestions = emptyList(),
                        clipboardHistory = prefs.getClipboardHistory(),
                        quickNotes = prefs.getQuickNotes(),
                        snippets = snippets,
                        onKeyPress = {},
                        onBackspace = {},
                        onDeleteWord = {},
                        onEnter = {},
                        onSpace = {},
                        onMoveCursor = {},
                        onToggleTranslateDir = {},
                        onTranslateTrigger = {},
                        onApplyTranslated = {},
                        onAiRewrite = {},
                        onPasteText = {},
                        onClearClipboard = {},
                        onAddQuickNote = {},
                        onDeleteQuickNote = {},
                        onVoice = {},
                        onPositionChange = { px, py -> update(kb.copy(posX = px, posY = py)) },
                        onHideKeyboard = {},
                        onOpenSettings = {}
                    )
                }
            }
        }

        // ---------------- SIZE ----------------
        item {
            SectionCard("Keyboard Size (အရွယ်အစား)") {
                ChipRow(
                    label = "Quick size",
                    options = listOf("Compact", "Default", "Large"),
                    selected = when {
                        kb.keyHeightPct <= 92 -> 0
                        kb.keyHeightPct >= 125 -> 2
                        else -> 1
                    },
                    onSelect = { i ->
                        update(
                            when (i) {
                                0 -> kb.copy(keyHeightPct = 90, keyGapDp = 4, fontScalePct = 95)
                                2 -> kb.copy(keyHeightPct = 135, keyGapDp = 6, fontScalePct = 115)
                                else -> kb.copy(keyHeightPct = 100, keyGapDp = 5, fontScalePct = 100)
                            }
                        )
                    }
                )
                SliderRow("Keyboard width (အကျယ်)", "${kb.widthPct}%", kb.widthPct, 70, 100) {
                    update(kb.copy(widthPct = it))
                }
                SliderRow("Key height (ခလုတ်အမြင့်)", "${kb.keyHeightPct}%", kb.keyHeightPct, 80, 170) {
                    update(kb.copy(keyHeightPct = it))
                }
                SliderRow("Key spacing (ခလုတ်ကြား)", "${kb.keyGapDp} dp", kb.keyGapDp, 2, 12) {
                    update(kb.copy(keyGapDp = it))
                }
                SliderRow("Key roundness (ဝိုင်းမှု)", "${kb.roundnessPct}%", kb.roundnessPct, 0, 100) {
                    update(kb.copy(roundnessPct = it))
                }
                SliderRow("Key text size (စာလုံးအရွယ်)", "${kb.fontScalePct}%", kb.fontScalePct, 80, 140) {
                    update(kb.copy(fontScalePct = it))
                }
            }
        }

        // ---------------- POSITION ----------------
        item {
            SectionCard("Position (နေရာ)") {
                ChipRow(
                    label = "One-handed mode",
                    options = listOf("Left", "Center", "Right"),
                    selected = when {
                        kb.posX <= -0.5f -> 0
                        kb.posX >= 0.5f -> 2
                        else -> 1
                    },
                    onSelect = { i ->
                        val narrow = if (i == 1) kb.widthPct else kb.widthPct.coerceAtMost(80)
                        update(kb.copy(posX = (i - 1).toFloat(), widthPct = narrow))
                    }
                )
                SliderRow(
                    "Horizontal position (ဘယ် ↔ ညာ)",
                    "${(kb.posX * 100).roundToInt()}",
                    (kb.posX * 100).roundToInt(), -100, 100
                ) { update(kb.copy(posX = it / 100f)) }
                SliderRow("Bottom margin (အောက်ခြေအကွာ)", "${kb.bottomMarginDp} dp", kb.bottomMarginDp, 0, 64) {
                    update(kb.copy(bottomMarginDp = it))
                }
                SliderRow("Floating height (အပေါ်မြှောက်ရန်)", "${kb.posY.roundToInt()} dp", kb.posY.roundToInt(), 0, 260) {
                    update(kb.copy(posY = it.toFloat()))
                }
                Text(
                    "Tip: keyboard အောက်က drag bar ကို ဘယ်/ညာ/အပေါ်/အောက် စိတ်ကြိုက်ဆွဲရွှေ့နိုင်ပါတယ် (double-tap = အလယ်ပြန်ချရန်၊ ⌄ ခလုတ် = keyboard ဖျောက်ရန်)။",
                    color = Color(0xFFA1A1AA),
                    fontSize = 11.sp
                )
            }
        }

        // ---------------- APPEARANCE ----------------
        item {
            SectionCard("Appearance (ပုံစံ)") {
                ChipRow(
                    label = "Theme (ဒီဇိုင်း)",
                    options = listOf("Glass", "Mochi"),
                    selected = kb.style.ordinal,
                    onSelect = { update(kb.copy(style = KeyboardStyle.values()[it])) }
                )
                if (kb.style == KeyboardStyle.GLASS) {
                    ChipRow(
                        label = "Glass tone",
                        options = listOf("Smoke", "Light", "Night"),
                        selected = kb.theme.ordinal,
                        onSelect = { update(kb.copy(theme = KeyTheme.values()[it])) }
                    )
                }
                SliderRow("Glass opacity (ဖန်အလင်းပိတ်မှု)", "${kb.glassOpacityPct}%", kb.glassOpacityPct, 30, 100) {
                    update(kb.copy(glassOpacityPct = it))
                }
                SliderRow("Glass blur (နောက်ခံ blur)", if (kb.blurRadius == 0) "Off" else "${kb.blurRadius}%", kb.blurRadius, 0, 100) {
                    update(kb.copy(blurRadius = it))
                }
                Text(
                    "Blur က Android 12+ portrait မှာ Glass နဲ့ Mochi နှစ်ခုလုံး (Clipboard popup အပါအဝင်) အလုပ်လုပ်ပါတယ်။ Game / Landscape နဲ့ Floating ရွှေ့ထားချိန်တွေမှာ ဂိမ်းကိုမကွယ်အောင် blur ကို အလိုအလျောက်ပိတ်ပေးပါတယ်။",
                    color = Color(0xFFA1A1AA),
                    fontSize = 11.sp
                )
                ToggleRow("Floating Glass Style", kb.floatingMode) { update(kb.copy(floatingMode = it)) }
                ToggleRow("Show suggestion chips row", kb.showSuggestions) { update(kb.copy(showSuggestions = it)) }
                ToggleRow("Auto-correct typos (backspace = undo)", kb.autoCorrect) { update(kb.copy(autoCorrect = it)) }
                ToggleRow("Show shortcut row (Clipboard / Notes / AI / GIF)", kb.showShortcuts) {
                    update(kb.copy(showShortcuts = it))
                }
                ToggleRow("Show drag handle & hide button", kb.showHandle) { update(kb.copy(showHandle = it)) }
            }
        }

        // ---------------- FEEDBACK ----------------
        item {
            SectionCard("Feedback & Typing") {
                ToggleRow("Haptic key vibration", kb.hapticEnabled) { update(kb.copy(hapticEnabled = it)) }
                if (kb.hapticEnabled) {
                    SliderRow("Vibration strength (ကြာချိန်)", "${kb.hapticMs} ms", kb.hapticMs, 5, 40) {
                        update(kb.copy(hapticMs = it))
                    }
                }
                ToggleRow("Key click sound", kb.soundEnabled) { update(kb.copy(soundEnabled = it)) }
                OutlinedButton(
                    onClick = {
                        val d = KeyboardSettings()
                        update(
                            kb.copy(
                                widthPct = d.widthPct, keyHeightPct = d.keyHeightPct, keyGapDp = d.keyGapDp,
                                roundnessPct = d.roundnessPct, fontScalePct = d.fontScalePct,
                                style = d.style, bottomMarginDp = d.bottomMarginDp, posX = d.posX, posY = d.posY, theme = d.theme,
                                glassOpacityPct = d.glassOpacityPct, blurRadius = d.blurRadius,
                                showSuggestions = d.showSuggestions, showShortcuts = d.showShortcuts,
                                showHandle = d.showHandle, floatingMode = d.floatingMode
                            )
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Reset layout & look to default", color = Color.White) }
            }
        }

        // ---------------- AI ----------------
        item {
            SectionCard("AI Features (API)") {
                Text(
                    "Inline Live Translator နဲ့ AI Rewrite သုံးဖို့ provider တစ်ခုရွေးပြီး API Key ထည့်ပါ။ OpenAI-compatible ဆိုရင် ဘယ် provider မဆို သုံးလို့ရပါတယ်။",
                    color = Color(0xFFA1A1AA),
                    fontSize = 12.sp
                )
                val presets = com.prismkey.app.engine.AiPresets.all
                Text("Provider", color = Color(0xFFE4E4E7), fontSize = 15.sp)
                Row(
                    modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEachIndexed { i, pr ->
                        val on = i == aiPreset
                        val shape = RoundedCornerShape(20.dp)
                        Box(
                            modifier = Modifier
                                .clip(shape)
                                .background(if (on) AccentBrush else GlassFill)
                                .border(1.dp, if (on) Brush.verticalGradient(listOf(Color(0xCCFFFFFF), Color(0x55FFFFFF))) else GlassBorder, shape)
                                .clickable {
                                    aiPreset = i
                                    if (pr.baseUrl.isNotEmpty()) {
                                        aiBaseUrl = pr.baseUrl
                                        aiModel = pr.model
                                    }
                                    savedBanner = false
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                pr.name,
                                color = if (on) Color(0xFF10182B) else Color.White,
                                fontSize = 14.sp,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
                OutlinedTextField(
                    colors = glassFieldColors(),
                    value = aiBaseUrl,
                    onValueChange = { aiBaseUrl = it; aiPreset = presets.lastIndex; savedBanner = false },
                    label = { Text("Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    colors = glassFieldColors(),
                    value = aiModel,
                    onValueChange = { aiModel = it; savedBanner = false },
                    label = { Text("Model") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    colors = glassFieldColors(),
                    value = apiKey,
                    onValueChange = { apiKey = it; savedBanner = false },
                    label = { Text("API Key") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Button(
                    onClick = {
                        prefs.geminiApiKey = apiKey
                        prefs.aiBaseUrl = aiBaseUrl
                        prefs.aiModel = aiModel
                        prefs.aiPreset = aiPreset
                        savedBanner = true
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(if (savedBanner) "Saved ✓" else "Save") }
            }
        }

        // ---------------- SNIPPETS ----------------
        item {
            SectionCard("Smart Snippets (Shortcuts)") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                colors = glassFieldColors(),
                        value = newTrigger,
                        onValueChange = { newTrigger = it },
                        placeholder = { Text("/kpay") },
                        singleLine = true,
                        modifier = Modifier.weight(0.38f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedTextField(
                colors = glassFieldColors(),
                        value = newContent,
                        onValueChange = { newContent = it },
                        placeholder = { Text("အစားထိုးမည့်စာ...") },
                        singleLine = true,
                        modifier = Modifier.weight(0.62f),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
                Button(
                    onClick = {
                        prefs.addSnippet(newTrigger, newContent)
                        snippets = prefs.getSnippets()
                        newTrigger = ""
                        newContent = ""
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("+ Add Snippet") }
            }
        }

        items(snippets) { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(GlassFill)
                    .border(0.8.dp, GlassBorder, RoundedCornerShape(18.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(item.trigger, color = Color(0xFFA78BFA), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.width(10.dp))
                Text(item.content, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(
                    "Delete",
                    color = Color(0xFFFCA5A5),
                    fontSize = 12.sp,
                    modifier = Modifier.clickable {
                        prefs.deleteSnippet(item.trigger)
                        snippets = prefs.getSnippets()
                    }
                )
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(GlassFill)
            .border(1.dp, GlassBorder, shape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
        content()
    }
}

@Composable
private fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedBorderColor = Color(0xCCFFFFFF),
    unfocusedBorderColor = Color(0x88FFFFFF),
    focusedLabelColor = Color(0xFFA78BFA),
    unfocusedLabelColor = Color(0xFFA78BFA),
    cursorColor = Color(0xFFA78BFA),
    focusedContainerColor = Color(0x14FFFFFF),
    unfocusedContainerColor = Color(0x0DFFFFFF)
)

@Composable
private fun GlassButton(text: String, primary: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(shape)
            .background(if (primary) AccentBrush else GlassFill)
            .border(1.dp, if (primary) Brush.verticalGradient(listOf(Color(0xCCFFFFFF), Color(0x55FFFFFF))) else GlassBorder, shape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (primary) Color(0xFF10182B) else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

/** Glass slider: frosted track, gradient fill and a glass bubble thumb (drag or tap). */
@Composable
private fun GlassSlider(fraction: Float, onFraction: (Float) -> Unit) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    val f = fraction.coerceIn(0f, 1f)
    val thumb = 28.dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { off -> onFraction((off.x / widthPx).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        onFraction((change.position.x / widthPx).coerceIn(0f, 1f))
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .clip(CircleShape)
                .background(Color(0x26FFFFFF))
                .border(0.8.dp, Color(0x40FFFFFF), CircleShape)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(f.coerceAtLeast(0.03f))
                .height(16.dp)
                .clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(Color(0xFFA78BFA), Color(0xFF67E8F9))))
        )
        Box(
            modifier = Modifier
                .offset { IntOffset(((widthPx - thumb.toPx()) * f).roundToInt(), 0) }
                .size(thumb)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Color(0xE6FFFFFF), Color(0x80B8C4D8))))
                .border(1.dp, Color(0xAAFFFFFF), CircleShape)
        )
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = Color(0xFFE4E4E7), fontSize = 15.sp)
            Text(valueText, color = Color(0xFFA78BFA), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        GlassSlider(
            fraction = (value - min).toFloat() / (max - min).coerceAtLeast(1),
            onFraction = { f -> onChange((min + f * (max - min)).roundToInt()) }
        )
    }
}

@Composable
private fun ChipRow(
    label: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = Color(0xFFE4E4E7), fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEachIndexed { index, text ->
                val on = index == selected
                val shape = RoundedCornerShape(20.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(if (on) AccentBrush else GlassFill)
                        .border(
                            1.dp,
                            if (on) Brush.verticalGradient(listOf(Color(0xCCFFFFFF), Color(0x55FFFFFF))) else GlassBorder,
                            shape
                        )
                        .clickable { onSelect(index) }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text,
                        color = if (on) Color(0xFF10182B) else Color.White,
                        fontSize = 15.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF8B7CF6),
                checkedBorderColor = Color(0x88FFFFFF),
                uncheckedThumbColor = Color(0xFFCBD5E1),
                uncheckedTrackColor = Color(0x33FFFFFF),
                uncheckedBorderColor = Color(0x55FFFFFF)
            )
        )
    }
}
