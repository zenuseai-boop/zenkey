package com.prismkey.app

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.app.Dialog
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.prismkey.app.ui.ClipPopupOverlay
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.prismkey.app.data.KeyboardSettings
import com.prismkey.app.data.KeyboardStyle
import com.prismkey.app.data.PrefsManager
import com.prismkey.app.data.QuickNote
import com.prismkey.app.data.SnippetItem
import com.prismkey.app.engine.AppContextMode
import com.prismkey.app.engine.AiClient
import com.prismkey.app.engine.AiConfig
import com.prismkey.app.engine.ClipImage
import com.prismkey.app.engine.ClipPopup
import com.prismkey.app.engine.EmojiData
import com.prismkey.app.engine.KeyboardFeatures
import com.prismkey.app.engine.Suggestion
import com.prismkey.app.engine.VoiceEngine
import com.prismkey.app.engine.VoiceUi
import java.io.File
import com.prismkey.app.engine.WordEngine
import com.prismkey.app.ui.PrismKeyUI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class PrismKeyService :
    InputMethodService(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    private lateinit var prefs: PrefsManager
    private lateinit var clipboardManager: ClipboardManager
    private lateinit var engine: WordEngine
    private lateinit var emojiData: EmojiData

    private val clipPopupState = mutableStateOf<ClipPopup?>(null)
    private val clipDialogActive = mutableStateOf(false)
    private var clipDialog: Dialog? = null
    private var lastClipPopupH = 0
    private val clipImagesState = mutableStateOf<List<ClipImage>>(emptyList())
    private val emojiSuggestionsState = mutableStateOf<List<String>>(emptyList())
    private var lastClipPopup: ClipPopup? = null
    private var lastClipTime = 0L
    private var clipSeq = 0L
    private val clipPopupHide = Runnable {
        clipPopupState.value = null
        dismissClipDialog()
        applyWindowBlur()
    }

    // --- voice (mic panel): dictation + voice-changer voice messages ---
    private val voiceUiState = mutableStateOf(VoiceUi())
    private val voiceResetKey = mutableStateOf(0)
    private lateinit var voiceEngine: VoiceEngine
    private var voicePanelOpen = false
    private var awaitingMicPermission = false
    /** top edge of the glass panel (window px): popups above it float over the app instead of pushing it */
    private var keysTop = 0

    /** chip text -> how to apply it (how many chars to replace, whether to add a space) */
    private val suggestionMap = HashMap<String, Suggestion>()

    private class AutoFix(val original: String, val fixed: String)
    private var lastAuto: AutoFix? = null
    private var lastVoiceCommit: String? = null

    private val previewTextState = mutableStateOf("")
    private val translatedPreviewState = mutableStateOf<String?>(null)
    private val isAiLoadingState = mutableStateOf(false)
    private val translateDirState = mutableIntStateOf(0)
    private val appContextState = mutableStateOf(AppContextMode.GENERAL)
    private val suggestionsState = mutableStateOf<List<String>>(emptyList())
    private val clipboardState = mutableStateOf<List<String>>(emptyList())
    private val notesState = mutableStateOf<List<QuickNote>>(emptyList())
    private val snippetsState = mutableStateOf<List<SnippetItem>>(emptyList())
    private val settingsState = mutableStateOf(KeyboardSettings())
    private var pendingVoice: String? = null
    private var composeView: ComposeView? = null
    private var panelBounds: Rect? = null

    // --- typing speed: keep the key-down path as short as possible ---------------------------
    private val uiHandler = Handler(Looper.getMainLooper())
    private val previewRunnable = Runnable { refreshPreviewNow() }
    private var cachedVibrator: Vibrator? = null
    private var cachedAudio: AudioManager? = null

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        settingsState.value = prefs.loadKeyboardSettings()
        applyWindowBlur()
    }

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { onClipChanged() }

    // --- screenshots: watch MediaStore so new screenshots land in the clipboard panel -----------
    private val screenshotObserver = object : android.database.ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { loadRecentScreenshots(announce = true) }
    }

    private fun hasMediaPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= 33)
            android.Manifest.permission.READ_MEDIA_IMAGES else android.Manifest.permission.READ_EXTERNAL_STORAGE
        return checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    private fun decodeThumb(uri: Uri): android.graphics.Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        val side = maxOf(bounds.outWidth, bounds.outHeight)
        while (side / sample > 480) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (e: Exception) { null }

    /** Newest screenshots (MediaStore) -> clipboard panel; the very newest one also pops up if it is fresh. */
    private fun loadRecentScreenshots(announce: Boolean) {
        if (!hasMediaPermission()) return
        Thread {
            val found = ArrayList<Triple<ClipImage, Long, Boolean>>()
            try {
                val base = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val proj = arrayOf(
                    android.provider.MediaStore.Images.Media._ID,
                    android.provider.MediaStore.Images.Media.MIME_TYPE,
                    android.provider.MediaStore.Images.Media.DATE_ADDED
                )
                val sel = "(${android.provider.MediaStore.Images.Media.DISPLAY_NAME} LIKE ? OR " +
                    "${android.provider.MediaStore.Images.Media.DATA} LIKE ?)"
                val args = arrayOf("%screenshot%", "%/Screenshots/%")
                contentResolver.query(base, proj, sel, args, "${android.provider.MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
                    var n = 0
                    while (c.moveToNext() && n < 8) {
                        val uri = android.content.ContentUris.withAppendedId(base, c.getLong(0))
                        val known = clipImagesState.value.any { it.uri == uri }
                        if (!known) {
                            val bmp = decodeThumb(uri)
                            if (bmp != null) found.add(Triple(ClipImage(uri, c.getString(1) ?: "image/png", bmp), c.getLong(2), true))
                        }
                        n++
                    }
                }
            } catch (e: Exception) { /* no access / provider hiccup: just skip */ }
            if (found.isEmpty()) return@Thread
            uiHandler.post {
                val merged = (found.map { it.first } + clipImagesState.value)
                    .distinctBy { it.uri }.take(12)
                clipImagesState.value = merged
                val newest = found.first()
                val fresh = System.currentTimeMillis() / 1000 - newest.second < 20
                if (announce && fresh) showClipPopup(ClipPopup(++clipSeq, null, newest.first))
            }
        }.start()
    }

    private fun onClipChanged() {
        val clip = try { clipboardManager.primaryClip } catch (e: Exception) { null }
        if (clip == null || clip.itemCount == 0) return
        val item = clip.getItemAt(0)
        val desc = clip.description
        val uri = item.uri
        var imageMime: String? = null
        if (uri != null) {
            for (i in 0 until desc.mimeTypeCount) {
                val m = desc.getMimeType(i)
                if (m.startsWith("image/")) {
                    imageMime = m
                    break
                }
            }
        }
        if (uri != null && imageMime != null) {
            captureImageClip(uri, imageMime)
        } else {
            val text = item.coerceToText(this)?.toString()
            if (!text.isNullOrBlank()) {
                prefs.addClipboardItem(text)
                clipboardState.value = prefs.getClipboardHistory()
                showClipPopup(ClipPopup(++clipSeq, text, null))
            }
        }
    }

    /** Photos / screenshots: decode a small thumbnail off the main thread, then show the popup. */
    private fun captureImageClip(uri: Uri, mime: String) {
        Thread {
            val bmp = try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                val side = maxOf(bounds.outWidth, bounds.outHeight)
                while (side / sample > 480) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            } catch (e: Exception) {
                null
            }
            if (bmp != null) {
                uiHandler.post {
                    val img = ClipImage(uri, mime, bmp)
                    clipImagesState.value = (listOf(img) + clipImagesState.value.filter { it.uri != uri }).take(8)
                    showClipPopup(ClipPopup(++clipSeq, null, img))
                }
            }
        }.start()
    }

    private fun showClipPopup(p: ClipPopup) {
        lastClipPopup = p
        lastClipTime = android.os.SystemClock.uptimeMillis()
        clipPopupState.value = p
        uiHandler.removeCallbacks(clipPopupHide)
        uiHandler.postDelayed(clipPopupHide, 20000L)
        uiHandler.post {
            showClipDialogIfPossible()
            applyWindowBlur()
        }
    }

    private fun dismissClipPopup() {
        uiHandler.removeCallbacks(clipPopupHide)
        clipPopupState.value = null
        lastClipPopup = null
        dismissClipDialog()
        applyWindowBlur()
    }

    /**
     * Render the clipboard popup inside its own attached TYPE_APPLICATION_PANEL window with real Android 12+
     * hardware blur (setBackgroundBlurRadius). Because it does NOT expand the main IME window height,
     * the main keyboard keeps its full frosted glass blur continuously without flickering or disappearing!
     */
    private fun showClipDialogIfPossible() {
        val cv = composeView ?: return
        val token = cv.windowToken ?: return
        if (!isInputViewShown || clipPopupState.value == null) {
            dismissClipDialog()
            return
        }
        val density = resources.displayMetrics.density
        val crossBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.isCrossWindowBlurEnabled == true
        val st = settingsState.value
        val blurPx = if (crossBlur && st.blurRadius > 0) {
            (st.blurRadius.coerceAtLeast(36) * 0.68f * density).toInt()
        } else 0

        try {
            val dlg = clipDialog ?: Dialog(this, android.R.style.Theme_Translucent_NoTitleBar).apply {
                requestWindowFeature(Window.FEATURE_NO_TITLE)
                setCancelable(false)
                setCanceledOnTouchOutside(false)
                window?.let { w ->
                    w.decorView.setViewTreeLifecycleOwner(this@PrismKeyService)
                    w.decorView.setViewTreeViewModelStoreOwner(this@PrismKeyService)
                    w.decorView.setViewTreeSavedStateRegistryOwner(this@PrismKeyService)
                    w.setType(WindowManager.LayoutParams.TYPE_APPLICATION_PANEL)
                    w.addFlags(
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                    )
                    w.clearFlags(
                        WindowManager.LayoutParams.FLAG_DIM_BEHIND or
                            WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                    )
                    w.setDimAmount(0f)
                }
                setContentView(ComposeView(this@PrismKeyService).apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                    setViewTreeLifecycleOwner(this@PrismKeyService)
                    setViewTreeViewModelStoreOwner(this@PrismKeyService)
                    setViewTreeSavedStateRegistryOwner(this@PrismKeyService)
                    setContent {
                        val cur = clipPopupState.value
                        if (cur != null) {
                            val stNow = settingsState.value
                            val crossNow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.isCrossWindowBlurEnabled == true
                            val blurActive = crossNow && stNow.blurRadius > 0
                            val maxW = (resources.displayMetrics.widthPixels / density * 0.56f).coerceAtMost(240f).dp
                            Box(
                                modifier = Modifier.onSizeChanged { sz ->
                                    if (sz.height > 0 && sz.height != lastClipPopupH) {
                                        lastClipPopupH = sz.height
                                        repositionClipDialog()
                                    }
                                }
                            ) {
                                ClipPopupOverlay(
                                    popup = cur,
                                    settings = stNow,
                                    maxCardW = maxW,
                                    blurActive = blurActive,
                                    onPaste = { pasteClipPopup() },
                                    onDismiss = { dismissClipPopup() }
                                )
                            }
                        }
                    }
                })
                clipDialog = this
            }

            dlg.window?.let { w ->
                val lp = w.attributes
                lp.token = token
                lp.width = WindowManager.LayoutParams.WRAP_CONTENT
                lp.height = WindowManager.LayoutParams.WRAP_CONTENT
                lp.gravity = Gravity.TOP or Gravity.START
                w.attributes = lp
                w.setBackgroundDrawable(GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    cornerRadius = 22f * density
                })
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    w.setBackgroundBlurRadius(blurPx)
                }
            }
            repositionClipDialog()
            if (!dlg.isShowing) dlg.show()
            clipDialogActive.value = true
        } catch (e: Exception) {
            // Safe fallback: if OEM blocks attached panel window, render inline inside ComposeView
            clipDialogActive.value = false
        }
    }

    private fun repositionClipDialog() {
        val dlg = clipDialog ?: return
        val w = dlg.window ?: return
        val winDecor = window?.window?.decorView ?: return
        val density = resources.displayMetrics.density
        val winLoc = IntArray(2)
        winDecor.getLocationOnScreen(winLoc)
        val b = panelBounds
        val panelLeftScreen = winLoc[0] + (b?.left ?: 0)
        val panelTopScreen = winLoc[1] + (if (keysTop > 0) keysTop else (b?.top ?: 0))
        val estH = if (lastClipPopupH > 0) lastClipPopupH else (52f * density).toInt()

        val lp = w.attributes
        lp.x = (panelLeftScreen + 8f * density).toInt().coerceAtLeast((8f * density).toInt())
        lp.y = (panelTopScreen - estH - 8f * density).toInt().coerceAtLeast((24f * density).toInt())
        w.attributes = lp
        if (dlg.isShowing) {
            try { w.windowManager.updateViewLayout(w.decorView, lp) } catch (_: Exception) {}
        }
    }

    private fun dismissClipDialog() {
        clipDialogActive.value = false
        clipDialog?.let { d ->
            try { if (d.isShowing) d.dismiss() } catch (_: Exception) {}
        }
        clipDialog = null
    }

    private fun pasteClipPopup() {
        val p = clipPopupState.value ?: return
        vibrateLight()
        val img = p.image
        val txt = p.text
        if (img != null) pasteImage(img)
        else if (txt != null) {
            currentInputConnection?.commitText(txt, 1)
            updatePreviewAndSuggestions()
        }
        dismissClipPopup()
    }

    private fun pasteImage(img: ClipImage) {
        val ic = currentInputConnection ?: return
        val ei = currentInputEditorInfo ?: return
        val accepted = EditorInfoCompat.getContentMimeTypes(ei)
        val ok = accepted.any { ClipDescription.compareMimeTypes(img.mime, it) }
        if (!ok) {
            Toast.makeText(this, "ဒီနေရာက ဓာတ်ပုံ paste မလက်ခံပါ", Toast.LENGTH_SHORT).show()
            return
        }
        val info = InputContentInfoCompat(img.uri, ClipDescription("image", arrayOf(img.mime)), null)
        val flags = if (Build.VERSION.SDK_INT >= 25) InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION else 0
        val done = InputConnectionCompat.commitContent(ic, ei, info, flags, null)
        if (!done) Toast.makeText(this, "ဓာတ်ပုံ paste မရပါ", Toast.LENGTH_SHORT).show()
    }

    private fun pickEmoji(e: String) {
        mmPrefix = false
        vibrateLight()
        val ic = currentInputConnection ?: return
        lastAuto = null
        lastVoiceCommit = null
        val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
        ic.commitText(if (before.isNotEmpty() && !before.last().isWhitespace()) " $e" else e, 1)
        updatePreviewAndSuggestions()
    }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)

        prefs = PrefsManager(this)
        engine = WordEngine(this)
        emojiData = EmojiData(this)
        voiceEngine = VoiceEngine(
            ctx = this,
            onState = { voiceUiState.value = it },
            onPartial = { t -> currentInputConnection?.setComposingText(t, 1) },
            onFinal = { t, mm ->
                commitVoiceText(t, mm)
            },
            onFinishComposing = { currentInputConnection?.finishComposingText() },
            onNeedPermission = { requestMicPermission() },
            onMessageReady = { f, mime -> deliverVoiceMessage(f, mime) }
        )
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboardManager.addPrimaryClipChangedListener(clipListener)
        try {
            contentResolver.registerContentObserver(
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, screenshotObserver
            )
        } catch (e: Exception) { }
        instance = this
        prefs.registerChangeListener(prefListener)
        refreshLocalData()
    }

    private fun refreshLocalData() {
        clipboardState.value = prefs.getClipboardHistory()
        notesState.value = prefs.getQuickNotes()
        snippetsState.value = prefs.getSnippets()
        settingsState.value = prefs.loadKeyboardSettings()
    }

    override fun onCreateInputView(): View {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        window?.window?.let { win ->
            win.decorView.setViewTreeLifecycleOwner(this)
            win.decorView.setViewTreeViewModelStoreOwner(this)
            win.decorView.setViewTreeSavedStateRegistryOwner(this)
        }

        applyWindowBlur()

        return ComposeView(this).apply {
            composeView = this
            setBackgroundColor(Color.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(this@PrismKeyService)
            setViewTreeViewModelStoreOwner(this@PrismKeyService)
            setViewTreeSavedStateRegistryOwner(this@PrismKeyService)

            setContent {
                PrismKeyUI(
                    settings = settingsState.value,
                    previewText = previewTextState.value,
                    translatedPreview = translatedPreviewState.value,
                    isAiLoading = isAiLoadingState.value,
                    translateDir = translateDirState.intValue,
                    suggestions = suggestionsState.value,
                    clipboardHistory = clipboardState.value,
                    quickNotes = notesState.value,
                    snippets = snippetsState.value,
                    onKeyPress = { handleKeyInput(it) },
                    onBackspace = { handleBackspace() },
                    onDeleteWord = { handleDeleteWord() },
                    onEnter = { handleEnter() },
                    onSpace = { handleSpace() },
                    onMoveCursor = { delta -> handleMoveCursor(delta) },
                    onToggleTranslateDir = { translateDirState.intValue = (translateDirState.intValue + 1) % com.prismkey.app.engine.AiClient.DIR_COUNT },
                    onTranslateTrigger = { triggerInlineTranslate() },
                    onApplyTranslated = { applyReplacementText(it) },
                    onAiRewrite = { style -> triggerAiRewrite(style) },
                    onPasteText = { text ->
                        vibrateLight()
                        currentInputConnection?.commitText(text, 1)
                        updatePreviewAndSuggestions()
                    },
                    onClearClipboard = {
                        prefs.clearClipboardHistory()
                        clipboardState.value = emptyList()
                    },
                    onAddQuickNote = { text ->
                        prefs.addQuickNote(text)
                        notesState.value = prefs.getQuickNotes()
                    },
                    onDeleteQuickNote = { id ->
                        prefs.deleteQuickNote(id)
                        notesState.value = prefs.getQuickNotes()
                    },
                    onVoice = { },
                    voice = voiceUiState.value,
                    voiceResetKey = voiceResetKey.value,
                    onVoiceOpen = { isMyanmar ->
                        voicePanelOpen = true
                        voiceEngine.open(if (isMyanmar) "my-MM" else "en-US")
                    },
                    onVoiceClose = {
                        voicePanelOpen = false
                        voiceEngine.close()
                    },
                    onVoiceToggle = { voiceEngine.toggle() },
                    onVoiceEffect = { voiceEngine.setEffect(it) },
                    onVoiceSend = { voiceEngine.send() },
                    onVoiceLang = { voiceEngine.setLanguage(it) },
                    onVoiceToText = { voiceEngine.toggleVoiceToText() },
                    onVoiceEnter = { handleEnter() },
                    onVoiceUndo = { undoLastVoice() },
                    onKeysTop = { t ->
                        if (keysTop != t) {
                            keysTop = t
                            composeView?.post {
                                composeView?.requestLayout()
                                if (clipDialogActive.value) repositionClipDialog()
                            }
                        }
                    },
                    onPositionChange = { px, py ->
                        val updated = settingsState.value.copy(posX = px, posY = py)
                        settingsState.value = updated
                        prefs.saveKeyboardSettings(updated)
                        applyWindowBlur()
                    },
                    onHideKeyboard = {
                        requestHideSelf(0)
                    },
                    onOpenSettings = {
                        val intent = Intent(this@PrismKeyService, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(intent)
                    },
                    clipPopup = if (clipDialogActive.value) null else clipPopupState.value,
                    clipImages = clipImagesState.value,
                    emojiData = emojiData,
                    emojiSuggestions = emojiSuggestionsState.value,
                    onPasteClipPopup = { pasteClipPopup() },
                    onDismissClipPopup = { dismissClipPopup() },
                    onPasteImage = { pasteImage(it) },
                    onEmojiPick = { pickEmoji(it) },
                    appContext = appContextState.value,
                    onSuggestionPick = { text -> pickSuggestion(text) },
                    onPanelBounds = { r ->
                        if (panelBounds != r) {
                            panelBounds = r
                            // make the system re-read the touchable region and keep floating clip popup aligned
                            composeView?.post {
                                composeView?.requestLayout()
                                if (clipDialogActive.value) repositionClipDialog()
                            }
                        }
                    }
                )
            }
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (lifecycleRegistry.currentState == Lifecycle.State.STARTED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        mmPrefix = false
        lastVoiceCommit = null
        awaitingMicPermission = false
        refreshLocalData()
        loadRecentScreenshots(announce = false)
        applyWindowBlur()
        makeWindowTransparent()
        pendingVoice?.let { text ->
            currentInputConnection?.commitText("$text ", 1)
            pendingVoice = null
        }
        appContextState.value = KeyboardFeatures.detectAppContext(info?.packageName)
        val lp = lastClipPopup
        if (lp != null && android.os.SystemClock.uptimeMillis() - lastClipTime < 90000L) showClipPopup(lp)
        translatedPreviewState.value = null
        flushPreview()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        dismissClipDialog()
        engine.flush()
        if (!awaitingMicPermission && voicePanelOpen) {
            voicePanelOpen = false
            voiceEngine.close()
            voiceResetKey.value = voiceResetKey.value + 1
        }
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
    }

    override fun onDestroy() {
        dismissClipDialog()
        uiHandler.removeCallbacks(previewRunnable)
        engine.flush()
        voiceEngine.close()
        clipboardManager.removePrimaryClipChangedListener(clipListener)
        try { contentResolver.unregisterContentObserver(screenshotObserver) } catch (e: Exception) { }
        prefs.unregisterChangeListener(prefListener)
        if (instance === this) instance = null
        serviceScope.cancel()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        super.onDestroy()
    }

    // --- Myanmar typing: E-vowel (ေ) can be typed first, like Gboard -------------------------
    private fun isMyConsonant(c: Char) =
        c in '\u1000'..'\u1021' || c == '\u1025' || c == '\u1027' || c == '\u103F'

    private fun isMyMedial(c: Char) = c in '\u103B'..'\u103E'

    // Signs typed in "visual order" that are still waiting for their consonant: ေ (always typed first, like
    // Gboard) and the medials / vowels typed before a consonant. We remember EXACTLY what was committed for
    // them instead of re-scanning the text, so the signs of the previous syllable (် ့ ု ...) are never
    // dragged along when the next consonant arrives.
    private var pendingPrefix: String = ""
    private var mmPrefix: Boolean
        get() = pendingPrefix.isNotEmpty()
        set(v) { if (!v) pendingPrefix = "" }

    /** consonant typed while a prefix is waiting -> consonant first, then the waiting signs in Unicode order */
    private fun reorderPrefixRun(ic: InputConnection, key: String): Boolean {
        val pend = pendingPrefix
        if (pend.isEmpty() || key.length != 1 || !isMyConsonant(key[0])) return false
        pendingPrefix = ""
        // make sure the waiting signs really are what sits in front of the cursor
        val before = ic.getTextBeforeCursor(pend.length, 0)?.toString() ?: return false
        if (before != pend) return false
        val sorted = String(pend.toCharArray().sortedBy { myRank(it) }.toCharArray())
        ic.beginBatchEdit()
        ic.deleteSurroundingText(pend.length, 0)
        ic.commitText(key + sorted, 1)
        ic.endBatchEdit()
        return true
    }

    /** Canonical Unicode order inside one syllable: medials, ေ, upper vowels, lower vowels, ာ, ံ, ်, ့, း */
    private fun myRank(c: Char): Int = when (c) {
        '\u103B' -> 10
        '\u103C' -> 11
        '\u103D' -> 12
        '\u103E' -> 13
        '\u1031' -> 20
        '\u102D', '\u102E', '\u1032' -> 30
        '\u102F', '\u1030' -> 40
        '\u102B', '\u102C' -> 50
        '\u1036' -> 60
        '\u103A' -> 70
        '\u1037' -> 80
        '\u1038' -> 90
        else -> -1
    }

    /** Whatever order the signs were typed in, store them in the correct Unicode order (ှ, ွ, ု, ိ ...). */
    private fun normalizeMyanmarTail(ic: InputConnection, key: String) {
        val first = key.firstOrNull() ?: return
        if (first == '\u1031' || myRank(first) < 0) return
        val before = ic.getTextBeforeCursor(12, 0)?.toString() ?: return
        var start = before.length
        while (start > 0 && myRank(before[start - 1]) >= 0) start--
        // a consonant must stand in front of the run, otherwise it is not a finished syllable yet
        if (start == 0 || !isMyConsonant(before[start - 1])) return
        val run = before.substring(start)
        if (run.length < 2) return
        val sorted = String(run.toCharArray().sortedBy { myRank(it) }.toCharArray())
        if (sorted != run) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(run.length, 0)
            ic.commitText(sorted, 1)
            ic.endBatchEdit()
        }
    }

    private fun handleKeyInput(key: String) {
        val ic = currentInputConnection ?: return
        lastAuto = null
        lastVoiceCommit = null
        val k0 = key.singleOrNull()
        val isSign = k0 != null && myRank(k0) >= 0
        if (reorderPrefixRun(ic, key)) {
            // consonant picked up the waiting ေ / medials: nothing else to do
        } else if (isSign) {
            val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
            val prev = before.lastOrNull()
            val hasBase = prev != null && (isMyConsonant(prev) || myRank(prev) >= 0)
            ic.commitText(key, 1)
            when {
                // ေ is always typed first (visual order): it waits for the NEXT consonant
                k0 == '\u1031' -> pendingPrefix = (if (pendingPrefix.isNotEmpty()) pendingPrefix else "") + key
                // ေ + ြ ... : medials / vowels typed while a prefix is waiting join the prefix
                pendingPrefix.isNotEmpty() -> pendingPrefix += key
                // a sign with nothing to attach to: also waits for a consonant
                !hasBase -> pendingPrefix = key
                else -> {
                    pendingPrefix = ""
                    normalizeMyanmarTail(ic, key)
                }
            }
        } else {
            ic.commitText(key, 1)
            pendingPrefix = ""
        }
        vibrateLight()
        if (translatedPreviewState.value != null) translatedPreviewState.value = null
        if (key == "\u104B" || key == "\u104A") {
            ic.getTextBeforeCursor(60, 0)?.toString()?.dropLast(1)?.let { learnMyanmarBeforeCursor(it) }
        }

        // Inline calculator ("15000*3=") is the only case that needs to read the text back immediately.
        if (key == "=") {
            val before = ic.getTextBeforeCursor(80, 0)?.toString() ?: ""
            val mathResult = KeyboardFeatures.evaluateInlineMath(before)
            if (mathResult != null) {
                ic.deleteSurroundingText(mathResult.first, 0)
                ic.commitText(mathResult.second, 1)
            }
        }

        updatePreviewAndSuggestions()
    }

    private fun previousWordOf(before: String): String? {
        val trimmed = before.trimEnd()
        if (trimmed.isEmpty()) return null
        val w = trimmed.substringAfterLast(' ').substringAfterLast('\n')
        // Myanmar: the last run of Myanmar letters (without ။ ၊ and digits)
        val my = w.trimEnd('\u104A', '\u104B').takeLastWhile { it in '\u1000'..'\u103F' || it in '\u1050'..'\u109F' }
        if (my.length >= 2) return my
        return w.takeLastWhile { it.isLetter() || it == '\'' }.ifEmpty { null }
    }

    /** Remember the Myanmar phrase just before the cursor so the next time a letter or two brings it up. */
    private fun learnMyanmarBeforeCursor(before: String) {
        val tok = before.substringAfterLast(' ').substringAfterLast('\n')
            .trimEnd('\u104A', '\u104B')
        val run = tok.takeLastWhile { it in '\u1000'..'\u103F' || it in '\u1050'..'\u109F' }
        if (run.length < 2) return
        engine.learn(previousWordOf(before.dropLast(tok.length)), run)
    }

    private fun handleSpace() {
        mmPrefix = false
        vibrateLight()
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(60, 0)?.toString() ?: ""
        val lastToken = before.substringAfterLast(' ').substringAfterLast('\n')
        lastAuto = null
        lastVoiceCommit = null

        val matchedSnippet = if (lastToken.isEmpty()) null else snippetsState.value.firstOrNull {
            it.trigger.trim().isNotEmpty() && it.trigger.trim().equals(lastToken.trim(), ignoreCase = true)
        }
        if (matchedSnippet != null) {
            ic.deleteSurroundingText(lastToken.length, 0)
            ic.commitText(matchedSnippet.content + " ", 1)
        } else {
            val word = lastToken.takeLastWhile { it.isLetter() || it == '\'' }
            val prevBefore = before.dropLast(lastToken.length)
            val prevWord = previousWordOf(prevBefore)
            var done = false
            if (settingsState.value.autoCorrect && word.isNotEmpty() && word.length == lastToken.length) {
                val fixed = engine.correct(word)
                if (fixed != null) {
                    val cased = if (word.all { it.isUpperCase() }) fixed.uppercase() else fixed
                    ic.deleteSurroundingText(word.length, 0)
                    ic.commitText("$cased ", 1)
                    lastAuto = AutoFix(word, cased)
                    engine.learn(prevWord, cased)
                    done = true
                }
            }
            if (!done) {
                ic.commitText(" ", 1)
                if (word.isNotEmpty() && word.none { it in '\u1000'..'\u109F' }) engine.learn(prevWord, word)
                learnMyanmarBeforeCursor(before)
            }
        }
        updatePreviewAndSuggestions()
    }

    private fun pickSuggestion(text: String) {
        vibrateLight()
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(60, 0)?.toString() ?: ""
        val token = before.substringAfterLast(' ').substringAfterLast('\n')
        val sg = suggestionMap[text]
        val replaceLen = sg?.replaceLen ?: token.length
        val addSpace = sg?.appendSpace ?: true
        if (replaceLen > 0) ic.deleteSurroundingText(replaceLen.coerceAtMost(before.length), 0)
        ic.commitText(if (addSpace) "$text " else text, 1)
        lastAuto = null
        lastVoiceCommit = null
        val prevWord = previousWordOf(before.dropLast(token.length))
        engine.learn(prevWord, text)
        translatedPreviewState.value = null
        updatePreviewAndSuggestions()
    }

    private fun handleBackspace() {
        pendingPrefix = pendingPrefix.dropLast(1)
        vibrateLight()
        val ic = currentInputConnection ?: return
        val auto = lastAuto
        lastAuto = null
        if (auto != null) {
            val before = ic.getTextBeforeCursor(auto.fixed.length + 1, 0)?.toString() ?: ""
            if (before == auto.fixed + " ") {
                // undo the auto-correction: restore exactly what was typed and never "fix" it again
                ic.deleteSurroundingText(auto.fixed.length + 1, 0)
                ic.commitText(auto.original, 1)
                engine.keepAsIs(auto.original)
                updatePreviewAndSuggestions()
                return
            }
        }
        val vc = lastVoiceCommit
        lastVoiceCommit = null
        if (vc != null && vc.isNotEmpty()) {
            val beforeVoice = ic.getTextBeforeCursor(vc.length, 0)?.toString() ?: ""
            if (beforeVoice == vc) {
                ic.deleteSurroundingText(vc.length, 0)
                voiceEngine.clearLastText()
                updatePreviewAndSuggestions()
                return
            }
        }
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
        updatePreviewAndSuggestions()
    }

    private fun handleDeleteWord() {
        mmPrefix = false
        lastVoiceCommit = null
        vibrateLight()
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(60, 0)?.toString() ?: return
        if (before.isEmpty()) return
        val trimmed = before.trimEnd()
        val lastSpace = trimmed.lastIndexOf(' ')
        val deleteCount = if (lastSpace == -1) before.length else before.length - lastSpace - 1
        ic.deleteSurroundingText(deleteCount.coerceAtLeast(1), 0)
        updatePreviewAndSuggestions()
    }

    private fun handleEnter() {
        mmPrefix = false
        lastVoiceCommit = null
        vibrateLight()
        currentInputConnection?.getTextBeforeCursor(60, 0)?.toString()?.let { learnMyanmarBeforeCursor(it) }
        sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        updatePreviewAndSuggestions()
    }

    private fun handleMoveCursor(direction: Int) {
        mmPrefix = false
        lastVoiceCommit = null
        val keyCode = if (direction > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        sendDownUpKeyEvents(keyCode)
    }

    /** Debounced: many quick keystrokes cause a single read-back + UI refresh instead of one each. */
    private fun updatePreviewAndSuggestions() {
        uiHandler.removeCallbacks(previewRunnable)
        uiHandler.postDelayed(previewRunnable, 90L)
    }

    /** Run the pending refresh right now (used before translate / rewrite so the text is current). */
    private fun flushPreview() {
        uiHandler.removeCallbacks(previewRunnable)
        refreshPreviewNow()
    }

    private fun refreshPreviewNow() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(120, 0)?.toString() ?: ""
        val line = before.substringAfterLast("\n")
        if (previewTextState.value != line) previewTextState.value = line

        val currentWord = before.substringAfterLast(" ").substringAfterLast("\n")
        val beforeCurr = before.dropLast(currentWord.length)
        val prevWord = previousWordOf(beforeCurr)
        val prev2Word = if (prevWord != null) {
            val trimmedPrev = beforeCurr.trimEnd()
            if (trimmedPrev.length > prevWord.length) {
                previousWordOf(trimmedPrev.dropLast(prevWord.length))
            } else null
        } else null
        val list = engine.suggest(currentWord, prevWord, snippetsState.value, prev2Word)
        suggestionMap.clear()
        list.forEach { suggestionMap[it.text] = it }
        val sugg = list.map { it.text }
        val lastTok = before.trimEnd().substringAfterLast(' ').substringAfterLast('\n')
        val emo = emojiData.suggestFor(currentWord, lastTok)
        if (emojiSuggestionsState.value != emo) emojiSuggestionsState.value = emo
        if (suggestionsState.value != sugg) suggestionsState.value = sugg
    }

    private fun triggerInlineTranslate() {
        flushPreview()
        val text = previewTextState.value.trim()
        if (text.isEmpty() || isAiLoadingState.value) return
        isAiLoadingState.value = true
        serviceScope.launch {
            val res = AiClient.translate(text, translateDirState.intValue, AiConfig(prefs.aiBaseUrl, prefs.aiModel, prefs.geminiApiKey))
            isAiLoadingState.value = false
            translatedPreviewState.value = res.getOrElse { it.message ?: "Error" }
        }
    }

    private fun triggerAiRewrite(style: String) {
        flushPreview()
        val text = previewTextState.value.trim()
        if (text.isEmpty() || isAiLoadingState.value) return
        isAiLoadingState.value = true
        serviceScope.launch {
            val res = AiClient.rewrite(text, style, AiConfig(prefs.aiBaseUrl, prefs.aiModel, prefs.geminiApiKey))
            isAiLoadingState.value = false
            res.onSuccess { rewritten ->
                applyReplacementText(rewritten)
            }.onFailure { err ->
                translatedPreviewState.value = err.message ?: "Error"
            }
        }
    }

    private fun applyReplacementText(newText: String) {
        val ic = currentInputConnection ?: return
        flushPreview()
        val currentLine = previewTextState.value
        if (currentLine.isNotEmpty()) {
            ic.deleteSurroundingText(currentLine.length, 0)
        }
        ic.commitText(newText, 1)
        translatedPreviewState.value = null
        updatePreviewAndSuggestions()
    }

    /**
     * The IME window itself is always full-width; the "floating" glass panel is only drawn inside it.
     * So the window must be completely see-through (no background, no dim, no blur, no nav scrim),
     * otherwise the empty strips around the panel show up as a grey frame.
     */
    private fun isLandscapeNow(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    override fun onWindowShown() {
        super.onWindowShown()
        makeWindowTransparent()
        if (clipPopupState.value != null) uiHandler.post { showClipDialogIfPossible() }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        makeWindowTransparent()
        composeView?.post { composeView?.requestLayout() }
    }

    private fun applyWindowBlur() = makeWindowTransparent()

    private fun makeWindowTransparent() {
        val win = window?.window ?: return
        val st = settingsState.value
        val density = resources.displayMetrics.density
        val landscape = isLandscapeNow()

        // Android's cross-window blur blurs the full-width IME window rectangle.
        // Keep full hardware glass blur ON for both Glass & Mochi in portrait docked mode even while a
        // clipboard popup is showing (because the popup renders in its own hardware-blurred sub-window!).
        // Disable window blur in landscape/games, floating lifted mode (posY > 0), or narrow width (< 100%).
        val allowWindowBlur = !landscape &&
            st.widthPct >= 100 &&
            st.posY < 1f &&
            (clipPopupState.value == null || clipDialogActive.value)

        val blurPx = if (allowWindowBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && st.blurRadius > 0) {
            (st.blurRadius * 0.6f * density).toInt()
        } else 0

        val blurOn = blurPx > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.isCrossWindowBlurEnabled == true

        if (blurOn) {
            // the blur follows the rounded corners of the window background
            val corner = if (st.floatingMode) 28f * density else 0f
            win.setBackgroundDrawable(GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = corner
            })
        } else {
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        win.clearFlags(
            WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        )
        win.setDimAmount(0f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            win.setBackgroundBlurRadius(if (blurOn) blurPx else 0)
            val lp = win.attributes
            if (lp.blurBehindRadius != 0 || lp.dimAmount != 0f) {
                lp.blurBehindRadius = 0
                lp.dimAmount = 0f
                win.attributes = lp
            }
        }
        win.navigationBarColor = Color.TRANSPARENT
        win.statusBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            win.isNavigationBarContrastEnforced = false
            win.isStatusBarContrastEnforced = false
        }
        if (!blurOn) win.decorView.background = null
        win.decorView.elevation = 0f
        // clear any background painted by the IME frame layouts around our view
        // (never the decor view itself while blur is on: it carries the blur layer)
        var v: android.view.ViewParent? = composeView?.parent
        while (v is View) {
            val cur: View = v
            if (!(blurOn && cur === win.decorView)) {
                cur.setBackgroundColor(Color.TRANSPARENT)
            }
            cur.elevation = 0f
            v = cur.getParent()
        }
        if (clipDialogActive.value && clipDialog?.isShowing == true) {
            val crossBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.isCrossWindowBlurEnabled == true
            val popupBlur = if (crossBlur && st.blurRadius > 0) (st.blurRadius.coerceAtLeast(36) * 0.68f * density).toInt() else 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                clipDialog?.window?.setBackgroundBlurRadius(popupBlur)
            }
            repositionClipDialog()
        }
    }

    /** Games / landscape: never switch to Android's full-screen typing mode (it squashes the keyboard). */
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onComputeInsets(outInsets: InputMethodService.Insets) {
        super.onComputeInsets(outInsets)
        val b = panelBounds ?: return
        if (!isInputViewShown || b.isEmpty) return

        val landscape = isLandscapeNow()
        val lifted = settingsState.value.posY > 1f
        val winHeight = window?.window?.decorView?.height ?: b.bottom

        if (landscape || lifted) {
            // Pure floating overlay over games: do not push/resize the game canvas,
            // and let every touch outside the floating keyboard pass directly to the game.
            outInsets.contentTopInsets = winHeight
            outInsets.visibleTopInsets = winHeight
        } else {
            // Normal portrait docked mode: only the main panel resizes the app; popups float above it
            val top = keysTop
            if (top > 0 && top < b.bottom) {
                outInsets.contentTopInsets = top
                outInsets.visibleTopInsets = top
            }
        }
        // Only the drawn keyboard + drag bar (+ active popups) receive touches; everything else clicks through
        outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(b)
    }

    private fun requestMicPermission() {
        awaitingMicPermission = true
        val intent = Intent(this, VoiceInputActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    private fun micPermissionResult(granted: Boolean) {
        awaitingMicPermission = false
        if (granted) {
            if (voicePanelOpen) voiceEngine.retry()
        } else {
            Toast.makeText(this, "Microphone ခွင့်ပြုချက်မပေးထားပါ - Settings > Apps > PrismKey > Permissions", Toast.LENGTH_LONG).show()
            voicePanelOpen = false
            voiceEngine.close()
            voiceResetKey.value = voiceResetKey.value + 1
        }
    }

    /**
     * Commit recognised speech with smart spacing between Latin and Myanmar text,
     * and record it for one-tap Undo (both in VoicePanel and via Backspace).
     */
    private fun commitVoiceText(raw: String, isMyanmar: Boolean) {
        val clean = raw.trim()
        if (clean.isEmpty()) return
        val ic = currentInputConnection ?: return
        mmPrefix = false
        lastAuto = null
        val charBefore = ic.getTextBeforeCursor(1, 0)?.toString()?.lastOrNull()
        val charAfter = ic.getTextAfterCursor(1, 0)?.toString()?.firstOrNull()
        val needsLeadSpace = charBefore != null && !charBefore.isWhitespace() &&
            ((isMyanmar && (charBefore in 'a'..'z' || charBefore in 'A'..'Z' || charBefore in '0'..'9')) ||
                (!isMyanmar && charBefore !in "([{\"'“‘"))
        val needsTrailSpace = if (isMyanmar) {
            charAfter != null && (charAfter in 'a'..'z' || charAfter in 'A'..'Z' || charAfter in '0'..'9')
        } else {
            true
        }
        val textToCommit = buildString {
            if (needsLeadSpace) append(' ')
            append(clean)
            if (needsTrailSpace) append(' ')
        }
        ic.commitText(textToCommit, 1)
        lastVoiceCommit = textToCommit
        if (isMyanmar) {
            learnMyanmarBeforeCursor(clean)
        }
        updatePreviewAndSuggestions()
    }

    /** One-tap Undo for the most recently voice-typed phrase. */
    private fun undoLastVoice() {
        val vc = lastVoiceCommit ?: return
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(vc.length, 0)?.toString() ?: ""
        if (before == vc) {
            vibrateLight()
            ic.deleteSurroundingText(vc.length, 0)
            lastVoiceCommit = null
            voiceEngine.clearLastText()
            updatePreviewAndSuggestions()
        } else {
            lastVoiceCommit = null
            voiceEngine.clearLastText()
        }
    }

    /** Finished voice message: straight into the chat if the app accepts audio, otherwise through the share sheet. */
    private fun deliverVoiceMessage(file: File, mime: String) {
        val uri = try {
            FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        } catch (e: Exception) {
            Toast.makeText(this, "Voice message ဖိုင်ဖွင့်မရပါ", Toast.LENGTH_SHORT).show()
            return
        }
        val ic = currentInputConnection
        val ei = currentInputEditorInfo
        if (ic != null && ei != null) {
            val accepted = EditorInfoCompat.getContentMimeTypes(ei)
            if (accepted.any { ClipDescription.compareMimeTypes(mime, it) }) {
                val info = InputContentInfoCompat(uri, ClipDescription("voice", arrayOf(mime)), null)
                val flags = if (Build.VERSION.SDK_INT >= 25) InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION else 0
                if (InputConnectionCompat.commitContent(ic, ei, info, flags, null)) return
            }
        }
        try {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("voice", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, "Voice message ပို့ရန်").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(chooser)
        } catch (e: Exception) {
            Toast.makeText(this, "Voice message မပို့နိုင်ပါ", Toast.LENGTH_SHORT).show()
        }
    }

    private fun deliverVoiceText(text: String) {
        pendingVoice = text
    }

    @Suppress("DEPRECATION")
    private fun vibrateLight() {
        val st = settingsState.value
        if (st.soundEnabled) {
            val audio = cachedAudio ?: (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.also { cachedAudio = it }
            audio?.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.6f)
        }
        if (!st.hapticEnabled) return
        val vibrator = cachedVibrator ?: (getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.also { cachedVibrator = it } ?: return
        val ms = st.hapticMs.toLong()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            vibrator.vibrate(ms)
        }
    }

    companion object {
        @Volatile
        private var instance: PrismKeyService? = null

        /** Called by VoiceInputActivity; the text is inserted as soon as the keyboard is shown again. */
        fun deliverVoice(text: String) {
            instance?.deliverVoiceText(text)
        }

        /** Called by VoiceInputActivity once the microphone permission dialog is answered. */
        fun onMicPermission(granted: Boolean) {
            instance?.micPermissionResult(granted)
        }
    }
}
