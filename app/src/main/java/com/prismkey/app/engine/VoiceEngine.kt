package com.prismkey.app.engine

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.prismkey.app.engine.speech.OfflineBurmeseListener
import com.prismkey.app.engine.speech.OfflineVoiceUpdate
import com.prismkey.app.engine.speech.Phrase
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

enum class VoicePhase { IDLE, LISTENING, RECORDING, PROCESSING }

/** Everything the voice panel needs to draw itself. */
data class VoiceUi(
    val phase: VoicePhase = VoicePhase.IDLE,
    /** 0..1 loudness, drives the waveform. */
    val level: Float = 0f,
    /** Words recognised so far (not committed yet). */
    val partial: String = "",
    /** Most recently auto-typed sentence in Voice-to-Text mode (for visual confirmation). */
    val lastText: String = "",
    /** "Normal", "Deep", "Robot", "Cute" or "Studio". */
    val effect: String = "Normal",
    /** Length of the voice message being recorded. */
    val seconds: Int = 0,
    /** Status / error line shown instead of the title. */
    val message: String? = null,
    /** Dictation language tag: "my-MM" or "en-US". */
    val lang: String = "en-US",
    /** Dedicated hands-free Burmese Voice-to-Text mode (top-left button in VoicePanel). */
    val voiceToTextMode: Boolean = false,
    /** True while using the built-in 100% offline Burmese MSpeech engine. */
    val offlineBurmese: Boolean = false
)

/**
 * Voice typing and voice messages:
 *  - Burmese ("my-MM") & hands-free Voice-to-Text: 100% offline on-device MSpeech Lite + Silero VAD
 *    (works with zero internet and no Google Burmese pack required).
 *  - English ("en-US"): system SpeechRecognizer live dictation.
 *  - Voice messages: own AudioRecord + pure Kotlin DSP voice changer + AAC/WAV file.
 * Must be created and used on the main thread.
 */
class VoiceEngine(
    private val ctx: Context,
    private val onState: (VoiceUi) -> Unit,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String, Boolean) -> Unit,
    private val onFinishComposing: () -> Unit,
    private val onNeedPermission: () -> Unit,
    private val onMessageReady: (File, String) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var ui = VoiceUi()
    private var lang = "en-US"
    private var recognizer: SpeechRecognizer? = null
    private var offlineListener: OfflineBurmeseListener? = null
    private var wantListening = false
    private var quietErrors = 0
    private var offlineStartRetries = 0
    private var recordingStartRetries = 0

    @Volatile private var recording = false
    private var recorder: AudioRecord? = null
    private var recThread: Thread? = null
    private var recRate = 16000
    private val chunks = ArrayList<ShortArray>()

    private fun update(f: (VoiceUi) -> VoiceUi) {
        ui = f(ui)
        onState(ui)
    }

    private fun hasMic(): Boolean =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun useOfflineBurmese(): Boolean = lang.startsWith("my")

    // ------------------------------------------------------------------ public API

    fun open(languageTag: String) {
        lang = languageTag
        update { it.copy(lang = languageTag, offlineBurmese = useOfflineBurmese()) }
        if (!hasMic()) {
            update { it.copy(phase = VoicePhase.IDLE, message = "Microphone ခွင့်ပြုချက် လိုအပ်ပါတယ်") }
            onNeedPermission()
            return
        }
        quietErrors = 0
        wantListening = true
        startDictation()
    }

    /** After the permission dialog was accepted. */
    fun retry() = open(lang)

    /** Clear the lastText badge after the user tapped Undo. */
    fun clearLastText() {
        if (ui.lastText.isNotEmpty()) update { it.copy(lastText = "") }
    }

    /** Switch the dictation language while the panel is open (မြန်မာ <-> English). */
    fun setLanguage(languageTag: String) {
        if (languageTag == lang && wantListening) return
        lang = languageTag
        val isMy = useOfflineBurmese()
        update {
            it.copy(
                lang = languageTag,
                offlineBurmese = isMy,
                voiceToTextMode = if (isMy) it.voiceToTextMode else false,
                message = null
            )
        }
        if (ui.phase == VoicePhase.RECORDING || ui.phase == VoicePhase.PROCESSING) return
        wantListening = true
        quietErrors = 0
        stopAllDictation(releaseModel = !isMy)
        handler.removeCallbacksAndMessages(null)
        if (hasMic()) startDictation()
    }

    /**
     * Top-left Voice-to-Text feature: one tap turns on hands-free continuous offline Burmese speech-to-text.
     * Speak in Myanmar while your hands are busy and every phrase is automatically typed as Burmese text.
     */
    fun toggleVoiceToText() {
        val nextOn = !ui.voiceToTextMode
        if (!nextOn) {
            update { it.copy(voiceToTextMode = false, message = null) }
            return
        }
        if (recording) cancelRecording(resume = false)
        lang = "my-MM"
        update {
            it.copy(
                voiceToTextMode = true,
                lang = "my-MM",
                offlineBurmese = true,
                lastText = "",
                message = null
            )
        }
        if (!hasMic()) {
            update { it.copy(phase = VoicePhase.IDLE, message = "Microphone ခွင့်ပြုချက် လိုအပ်ပါတယ်") }
            onNeedPermission()
            return
        }
        wantListening = true
        quietErrors = 0
        stopAllDictation(releaseModel = false)
        handler.removeCallbacksAndMessages(null)
        startDictation()
    }

    fun close() {
        wantListening = false
        handler.removeCallbacksAndMessages(null)
        stopAllDictation(releaseModel = true)
        if (recording) cancelRecording(resume = false)
        onFinishComposing()
        update { VoiceUi(effect = it.effect) }
    }

    /**
     * Big mic button:
     *  - Offline Burmese with speech already captured: finishes early & inserts immediately, then pauses.
     *  - Otherwise pauses / resumes dictation, or cancels a running voice message.
     */
    fun toggle() {
        when (ui.phase) {
            VoicePhase.LISTENING -> {
                val activeOffline = offlineListener
                if (activeOffline != null && ui.partial.isNotBlank()) {
                    wantListening = false
                    activeOffline.stop()
                    update { it.copy(message = "မြန်မာစာ ပြောင်းနေသည်...") }
                } else {
                    wantListening = false
                    stopAllDictation(releaseModel = false)
                    onFinishComposing()
                    update { it.copy(phase = VoicePhase.IDLE, partial = "", level = 0f, message = null) }
                }
            }
            VoicePhase.IDLE -> open(lang)
            VoicePhase.RECORDING -> cancelRecording(resume = true)
            VoicePhase.PROCESSING -> Unit
        }
    }

    fun setEffect(name: String) {
        update { it.copy(effect = if (it.effect == name) "Normal" else name) }
    }

    /** The arrow: first tap starts a voice message, second tap stops, applies the effect and sends it. */
    fun send() {
        when (ui.phase) {
            VoicePhase.RECORDING -> finishRecording()
            VoicePhase.PROCESSING -> Unit
            else -> {
                recordingStartRetries = 0
                startRecording()
            }
        }
    }

    // ------------------------------------------------------------------ dictation router

    private fun stopAllDictation(releaseModel: Boolean) {
        destroyRecognizer()
        val off = offlineListener
        offlineListener = null
        off?.cancel()
        if (releaseModel) OfflineBurmeseListener.releaseCachedModel()
    }

    private fun startDictation() {
        if (useOfflineBurmese()) {
            offlineStartRetries = 0
            startOfflineBurmese()
        } else {
            startSystemRecognizer()
        }
    }

    private fun restartSoon(delayMs: Long) {
        handler.postDelayed({
            if (wantListening && !recording) startDictation()
        }, delayMs)
    }

    // ------------------------------------------------------------------ offline Burmese ASR (MSpeech Lite)

    private fun startOfflineBurmese() {
        destroyRecognizer()
        offlineListener?.cancel()
        offlineListener = null

        if (OfflineBurmeseListener.isBusy()) {
            if (offlineStartRetries < 8) {
                offlineStartRetries++
                handler.postDelayed({
                    if (wantListening && !recording && useOfflineBurmese()) startOfflineBurmese()
                }, 80L)
                return
            }
        }
        offlineStartRetries = 0

        val limitSec = if (ui.voiceToTextMode) Phrase.SECONDS else Phrase.KEYBOARD_SECONDS
        lateinit var current: OfflineBurmeseListener
        current = OfflineBurmeseListener(ctx, limitSec) { ev ->
            if (offlineListener !== current) return@OfflineBurmeseListener
            when (ev) {
                is OfflineVoiceUpdate.Meter -> {
                    val lvl = (ev.level / 100f).coerceIn(0f, 1f)
                    if (ui.phase == VoicePhase.LISTENING && abs(lvl - ui.level) > 0.03f) {
                        update { it.copy(level = lvl, seconds = ev.seconds) }
                    }
                }
                is OfflineVoiceUpdate.Draft -> {
                    if (ev.text.isNotBlank()) {
                        quietErrors = 0
                        onPartial(ev.text)
                        update { it.copy(partial = ev.text, message = null) }
                    }
                }
                OfflineVoiceUpdate.Reading -> {
                    update { it.copy(level = 0f, message = "မြန်မာစာ ပြောင်းနေသည်...") }
                }
                is OfflineVoiceUpdate.Result -> {
                    offlineListener = null
                    quietErrors = 0
                    onFinal(ev.text, true)
                    update {
                        it.copy(
                            phase = if (wantListening) VoicePhase.LISTENING else VoicePhase.IDLE,
                            partial = "",
                            lastText = ev.text,
                            level = 0f,
                            seconds = 0,
                            message = null
                        )
                    }
                    if (wantListening) restartSoon(if (ui.voiceToTextMode) 140L else 200L)
                }
                is OfflineVoiceUpdate.Problem -> {
                    offlineListener = null
                    onFinishComposing()
                    update { it.copy(partial = "", level = 0f, seconds = 0) }
                    if (ev.isSilence && wantListening) {
                        quietErrors++
                        val maxQuiet = if (ui.voiceToTextMode) 30 else 4
                        if (quietErrors > maxQuiet) {
                            wantListening = false
                            update { it.copy(phase = VoicePhase.IDLE, message = null) }
                        } else {
                            restartSoon(160L)
                        }
                    } else {
                        wantListening = false
                        OfflineBurmeseListener.releaseCachedModel()
                        update { it.copy(phase = VoicePhase.IDLE, message = ev.description) }
                    }
                }
            }
        }
        offlineListener = current
        update { it.copy(phase = VoicePhase.LISTENING, offlineBurmese = true, message = null) }
        current.start()
    }

    // ------------------------------------------------------------------ English system SpeechRecognizer

    private fun destroyRecognizer() {
        val r = recognizer
        recognizer = null
        if (r != null) {
            try { r.cancel() } catch (_: Exception) { }
            try { r.destroy() } catch (_: Exception) { }
        }
    }

    private fun startSystemRecognizer() {
        offlineListener?.cancel()
        offlineListener = null
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            wantListening = false
            update { it.copy(phase = VoicePhase.IDLE, message = "ဒီဖုန်းမှာ English voice recognition မရှိပါ") }
            return
        }
        destroyRecognizer()
        val r = createRecognizer()
        if (r == null) {
            wantListening = false
            update { it.copy(phase = VoicePhase.IDLE, message = "Voice recognition စတင်မရပါ") }
            return
        }
        r.setRecognitionListener(listener)
        recognizer = r
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
            putExtra(RecognizerIntent.EXTRA_SUPPORTED_LANGUAGES, arrayListOf(lang))
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        }
        try {
            r.startListening(intent)
            update { it.copy(phase = VoicePhase.LISTENING, offlineBurmese = false, message = null) }
        } catch (_: Exception) {
            wantListening = false
            update { it.copy(phase = VoicePhase.IDLE, message = "Voice recognition စတင်မရပါ") }
        }
    }

    private fun createRecognizer(): SpeechRecognizer? {
        try {
            val svc = Intent(android.speech.RecognitionService.SERVICE_INTERFACE)
            val services = ctx.packageManager.queryIntentServices(svc, 0)
            val preferred = listOf(
                "com.google.android.tts",
                "com.google.android.as",
                "com.google.android.googlequicksearchbox"
            )
            for (pkg in preferred) {
                val match = services.firstOrNull { it.serviceInfo.packageName == pkg }
                if (match != null) {
                    val cn = android.content.ComponentName(match.serviceInfo.packageName, match.serviceInfo.name)
                    return SpeechRecognizer.createSpeechRecognizer(ctx, cn)
                }
            }
        } catch (_: Exception) { }
        return try { SpeechRecognizer.createSpeechRecognizer(ctx) } catch (_: Exception) { null }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onRmsChanged(rmsdB: Float) {
            val l = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            if (abs(l - ui.level) > 0.04f && ui.phase == VoicePhase.LISTENING) update { it.copy(level = l) }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!t.isNullOrBlank()) {
                quietErrors = 0
                onPartial(t)
                update { it.copy(partial = t) }
            }
        }

        override fun onResults(results: Bundle?) {
            val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!t.isNullOrBlank()) {
                quietErrors = 0
                onFinal(t, lang.startsWith("my"))
                update { it.copy(partial = "", lastText = t, level = 0f) }
            } else {
                onFinishComposing()
                update { it.copy(partial = "", level = 0f) }
            }
            if (wantListening) restartSoon(120L)
        }

        override fun onError(error: Int) {
            onFinishComposing()
            update { it.copy(partial = "", level = 0f) }
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    wantListening = false
                    update { it.copy(phase = VoicePhase.IDLE, message = "Microphone ခွင့်ပြုချက် လိုအပ်ပါတယ်") }
                    onNeedPermission()
                }
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    quietErrors++
                    if (quietErrors > 6) {
                        wantListening = false
                        update { it.copy(phase = VoicePhase.IDLE, message = null) }
                    } else if (wantListening) restartSoon(200L)
                }
                12, 13 -> {
                    wantListening = false
                    update { it.copy(phase = VoicePhase.IDLE, message = "ဒီဘာသာစကား voice မရပါ") }
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {
                    if (wantListening) restartSoon(600L)
                }
                else -> {
                    wantListening = false
                    update { it.copy(phase = VoicePhase.IDLE, message = "Voice error ($error) - internet စစ်ပြီး ထပ်ကြိုးစားပါ") }
                }
            }
        }
    }

    // ------------------------------------------------------------------ voice message recording

    @SuppressLint("MissingPermission")
    private fun newRecorder(): Pair<AudioRecord, Int>? {
        for (rate in intArrayOf(16000, 44100)) {
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuf <= 0) continue
            var rec: AudioRecord? = null
            try {
                rec = AudioRecord(
                    MediaRecorder.AudioSource.MIC, rate,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2
                )
            } catch (_: Exception) {
                rec = null
            }
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) return Pair(rec, rate)
            rec?.release()
        }
        return null
    }

    private fun startRecording() {
        if (!hasMic()) {
            update { it.copy(message = "Microphone ခွင့်ပြုချက် လိုအပ်ပါတယ်") }
            onNeedPermission()
            return
        }
        // typing and recording can't share the microphone
        wantListening = false
        handler.removeCallbacksAndMessages(null)
        stopAllDictation(releaseModel = false)
        onFinishComposing()

        // If offline Burmese ASR is still releasing AudioRecord, wait briefly before opening recorder
        if (OfflineBurmeseListener.isBusy() && recordingStartRetries < 8) {
            recordingStartRetries++
            handler.postDelayed({ startRecording() }, 70L)
            return
        }
        recordingStartRetries = 0

        val made = newRecorder()
        if (made == null) {
            update { it.copy(phase = VoicePhase.IDLE, message = "Microphone ကို သုံးမရပါ") }
            return
        }
        val rec = made.first
        val rate = made.second
        synchronized(chunks) { chunks.clear() }
        recRate = rate
        recorder = rec
        recording = true
        update { it.copy(phase = VoicePhase.RECORDING, partial = "", message = null, seconds = 0, level = 0f) }
        try {
            rec.startRecording()
        } catch (_: Exception) {
            recording = false
            recorder = null
            rec.release()
            update { it.copy(phase = VoicePhase.IDLE, message = "Microphone ကို သုံးမရပါ") }
            return
        }
        val t = Thread {
            val buf = ShortArray(rate / 10)
            var total = 0L
            while (recording) {
                val n = rec.read(buf, 0, buf.size)
                if (n > 0) {
                    synchronized(chunks) { chunks.add(buf.copyOf(n)) }
                    total += n
                    var sum = 0.0
                    for (i in 0 until n) sum += buf[i].toDouble() * buf[i].toDouble()
                    val rms = sqrt(sum / n) / 32768.0
                    val lvl = (rms * 7.0).coerceIn(0.0, 1.0).toFloat()
                    val sec = (total / rate).toInt()
                    handler.post { if (recording) update { it.copy(level = lvl, seconds = sec) } }
                    if (total > rate * 120L) {
                        handler.post { if (recording) finishRecording() }
                        break
                    }
                } else if (n < 0) {
                    break
                }
            }
        }
        recThread = t
        t.start()
    }

    private fun releaseRecorder(rec: AudioRecord?, th: Thread?) {
        try { th?.join(800) } catch (_: Exception) { }
        try { rec?.stop() } catch (_: Exception) { }
        try { rec?.release() } catch (_: Exception) { }
    }

    private fun cancelRecording(resume: Boolean) {
        recording = false
        val rec = recorder
        val th = recThread
        recorder = null
        recThread = null
        Thread { releaseRecorder(rec, th) }.start()
        synchronized(chunks) { chunks.clear() }
        update { it.copy(phase = VoicePhase.IDLE, level = 0f, seconds = 0, message = null) }
        if (resume) {
            wantListening = true
            quietErrors = 0
            restartSoon(120L)
        }
    }

    private fun finishRecording() {
        recording = false
        val rec = recorder
        val th = recThread
        recorder = null
        recThread = null
        val rate = recRate
        val fx = ui.effect
        update { it.copy(phase = VoicePhase.PROCESSING, level = 0f) }
        Thread {
            releaseRecorder(rec, th)
            val pcm: ShortArray = synchronized(chunks) {
                var len = 0
                for (c in chunks) len += c.size
                val all = ShortArray(len)
                var pos = 0
                for (c in chunks) {
                    System.arraycopy(c, 0, all, pos, c.size)
                    pos += c.size
                }
                chunks.clear()
                all
            }
            if (pcm.size < rate / 4) {
                handler.post { update { it.copy(phase = VoicePhase.IDLE, seconds = 0, message = "အသံတိုလွန်းပါတယ်") } }
                return@Thread
            }
            try {
                val dir = File(ctx.cacheDir, "voice")
                dir.mkdirs()
                val cutoff = System.currentTimeMillis() - 24L * 3600L * 1000L
                dir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
                val processed = VoiceFx.process(pcm, rate, fx)
                val result = VoiceFx.encode(processed, rate, dir)
                handler.post {
                    onMessageReady(result.first, result.second)
                    update { it.copy(phase = VoicePhase.IDLE, seconds = 0, message = null) }
                }
            } catch (_: Throwable) {
                handler.post { update { it.copy(phase = VoicePhase.IDLE, seconds = 0, message = "Voice message ပြုလုပ်မရပါ") } }
            }
        }.start()
    }
}

/** Voice changer presets + file encoding. Pure Kotlin DSP, no extra libraries. */
object VoiceFx {

    val ALL = listOf("Deep", "Robot", "Cute", "Studio")

    fun process(pcm: ShortArray, rate: Int, fx: String): ShortArray {
        var x = FloatArray(pcm.size) { pcm[it] / 32768f }
        x = when (fx) {
            "Deep" -> pitch(x, rate, 0.76f)
            "Cute" -> pitch(x, rate, 1.42f)
            "Robot" -> robot(x, rate)
            "Studio" -> studio(x, rate)
            else -> x
        }
        normalize(x, 0.92f)
        return ShortArray(x.size) { (x[it] * 32767f).coerceIn(-32768f, 32767f).toInt().toShort() }
    }

    private fun normalize(x: FloatArray, target: Float) {
        var peak = 0f
        for (v in x) {
            val a = abs(v)
            if (a > peak) peak = a
        }
        if (peak < 1e-4f) return
        val g = min(target / peak, 12f)
        for (i in x.indices) x[i] *= g
    }

    /** Pitch shift keeping the speed: time-stretch (WSOLA) then resample. */
    private fun pitch(x: FloatArray, rate: Int, p: Float): FloatArray {
        val stretched = wsola(x, p, rate)
        val out = FloatArray(x.size)
        for (i in out.indices) {
            val pos = i * p
            val i0 = pos.toInt()
            if (i0 + 1 >= stretched.size) break
            val fr = pos - i0
            out[i] = stretched[i0] * (1f - fr) + stretched[i0 + 1] * fr
        }
        return out
    }

    private fun wsola(x: FloatArray, s: Float, rate: Int): FloatArray {
        var win = (rate * 0.03f).toInt()
        if (win % 2 == 1) win++
        if (x.size < win * 4) return x
        val hop = win / 2
        val seek = win / 3
        val hopIn = hop / s
        val outLen = (x.size * s).toInt() + win
        val out = FloatArray(outLen)
        val norm = FloatArray(outLen)
        val hann = FloatArray(win) { (0.5 - 0.5 * cos(2.0 * PI * it / win)).toFloat() }
        var outPos = 0
        var inNom = 0f
        var prev = -1
        while (true) {
            val nom = inNom.toInt()
            var start = nom
            if (prev >= 0) {
                val target = prev + hop
                if (target + hop >= x.size) break
                var best = -1e30f
                var bestS = nom
                val lo = max(0, nom - seek)
                val hi = min(x.size - win - 1, nom + seek)
                var c = lo
                while (c <= hi) {
                    var acc = 0f
                    var k = 0
                    while (k < hop) {
                        acc += x[c + k] * x[target + k]
                        k += 4
                    }
                    if (acc > best) {
                        best = acc
                        bestS = c
                    }
                    c += 2
                }
                start = bestS
            }
            if (start + win > x.size || outPos + win > outLen) break
            for (i in 0 until win) {
                out[outPos + i] += x[start + i] * hann[i]
                norm[outPos + i] += hann[i]
            }
            prev = start
            outPos += hop
            inNom += hopIn
        }
        for (i in out.indices) if (norm[i] > 1e-3f) out[i] /= norm[i]
        return out.copyOf(min(outLen, outPos + win))
    }

    private fun robot(x: FloatArray, rate: Int): FloatArray {
        val y = FloatArray(x.size)
        val w = 2.0 * PI * 70.0 / rate
        for (i in x.indices) {
            val c = sin(w * i).toFloat()
            y[i] = x[i] * (0.25f + 0.75f * c)
        }
        val d = max(1, rate / 280)
        for (i in d until y.size) y[i] += 0.45f * y[i - d]
        return y
    }

    private fun studio(x: FloatArray, rate: Int): FloatArray {
        val n = x.size
        val y = FloatArray(n)
        var prev = 0f
        for (i in 0 until n) {
            y[i] = x[i] + 0.38f * (x[i] - prev)
            prev = x[i]
        }
        normalize(y, 0.8f)
        val k = 1.9f
        val t = tanh(k)
        for (i in 0 until n) y[i] = tanh(k * y[i]) / t
        val delays = intArrayOf(rate * 29 / 1000, rate * 53 / 1000, rate * 79 / 1000)
        val gains = floatArrayOf(0.20f, 0.13f, 0.08f)
        val out = y.copyOf()
        for (j in delays.indices) {
            for (i in delays[j] until n) out[i] += gains[j] * y[i - delays[j]]
        }
        return out
    }

    // ------------------------------------------------------------------ encoding

    /** AAC (.m4a) like every phone's voice recorder; plain WAV if the device has no AAC encoder. */
    fun encode(pcm: ShortArray, rate: Int, dir: File): Pair<File, String> {
        val stamp = System.currentTimeMillis()
        val m4a = File(dir, "voice_$stamp.m4a")
        return try {
            encodeAac(pcm, rate, m4a)
            Pair(m4a, "audio/mp4")
        } catch (_: Throwable) {
            m4a.delete()
            val wav = File(dir, "voice_$stamp.wav")
            writeWav(pcm, rate, wav)
            Pair(wav, "audio/wav")
        }
    }

    private fun encodeAac(pcm: ShortArray, rate: Int, out: File) {
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1)
        fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 64000)
        fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var muxerStarted = false
        val info = MediaCodec.BufferInfo()
        var inPos = 0
        var inputDone = false
        try {
            while (true) {
                if (!inputDone) {
                    val ib = codec.dequeueInputBuffer(10000)
                    if (ib >= 0) {
                        val buf = codec.getInputBuffer(ib)!!
                        buf.clear()
                        buf.order(ByteOrder.LITTLE_ENDIAN)
                        val n = min(pcm.size - inPos, buf.capacity() / 2)
                        val pts = inPos * 1_000_000L / rate
                        if (n <= 0) {
                            codec.queueInputBuffer(ib, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            for (i in 0 until n) buf.putShort(pcm[inPos + i])
                            codec.queueInputBuffer(ib, 0, n * 2, pts, 0)
                            inPos += n
                        }
                    }
                }
                val ob = codec.dequeueOutputBuffer(info, 10000)
                if (ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                } else if (ob >= 0) {
                    val data = codec.getOutputBuffer(ob)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && muxerStarted) {
                        data.position(info.offset)
                        data.limit(info.offset + info.size)
                        muxer.writeSampleData(track, data, info)
                    }
                    codec.releaseOutputBuffer(ob, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } finally {
            try { codec.stop() } catch (_: Exception) { }
            codec.release()
            try { if (muxerStarted) muxer.stop() } catch (_: Exception) { }
            muxer.release()
        }
    }

    private fun writeWav(pcm: ShortArray, rate: Int, f: File) {
        val data = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) data.putShort(s)
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray())
        h.putInt(36 + pcm.size * 2)
        h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray())
        h.putInt(16)
        h.putShort(1)
        h.putShort(1)
        h.putInt(rate)
        h.putInt(rate * 2)
        h.putShort(2)
        h.putShort(16)
        h.put("data".toByteArray())
        h.putInt(pcm.size * 2)
        f.outputStream().use { os ->
            os.write(h.array())
            os.write(data.array())
        }
    }
}
