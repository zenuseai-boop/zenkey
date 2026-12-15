package com.prismkey.app.engine.speech

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtLoggingLevel
import ai.onnxruntime.OrtSession
import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/** Score a complete 32 ms frame at the capture rate. Owned by the capture worker. */
internal fun interface VoiceDetector {
    fun probability(samples: ShortArray, offset: Int, stride: Int): Float
}

internal fun ShortArray.mono16k(i: Int, stride: Int): Float {
    val value = if (stride == 1) this[i].toFloat() else
        (this[i].toInt() + this[i + 1] + this[i + 2]) / 3f
    return value / 32768f
}

/**
 * Pure audio phrase accumulator with Silero VAD (or energy fallback) endpoint detection.
 * Automatically detects when the speaker pauses after speaking so Burmese text can be committed.
 */
internal class Phrase(
    private val rate: Int,
    val limit: Int = KEYBOARD_SECONDS,
    private var detector: VoiceDetector? = null
) : AutoCloseable {
    init {
        require(rate == HZ || rate == HZ * 3)
        require(limit in 5..SECONDS)
    }

    private val pcm = ShortArray(rate * limit)
    private var count = 0
    private var voiced = 0
    private var analyzed = 0
    private var lastVoice = 0
    private var run = 0
    private var noise = -1.0
    var level = 0
        private set
    val elapsed: Int get() = count / rate
    private var previewVoice = 0
    private var previewAt = 0
    private val hasSpeech: Boolean get() = voiced >= rate * 12 / 100
    val finished: Boolean
        get() = count == pcm.size ||
            (if (hasSpeech) run == 0 && analyzed - lastVoice >= rate * 17 / 10 else count >= rate * 6)
    val ready: Boolean get() = count >= rate * 45 / 100 && hasSpeech

    fun takePreview(): Boolean {
        if (finished || !ready || voiced == previewVoice || count - previewAt < rate * 7 / 10) return false
        previewAt = count
        previewVoice = voiced
        return true
    }

    fun push(chunk: ShortArray, size: Int) {
        require(size in 0..chunk.size)
        val n = minOf(size, pcm.size - count)
        if (n == 0) return
        chunk.copyInto(pcm, count, 0, n)
        count += n
        var power = 0.0
        for (i in 0 until n) power += (chunk[i].toInt() * chunk[i].toInt()).toDouble()
        val rms = sqrt(power / n)
        level = (sqrt(rms / 5000.0) * 100.0).toInt().coerceIn(0, 100)
        while (true) {
            val model = detector
            val frame = if (model == null) rate / 100 else VAD_SAMPLES * (rate / HZ)
            if (count - analyzed < frame) break
            val active = if (model == null) aboveBackground(frame) else {
                val score = try {
                    model.probability(pcm, analyzed, rate / HZ).also { check(it in 0f..1f) }
                } catch (_: Exception) {
                    detector = null
                    run = 0
                    continue
                }
                score >= if (run == 0) 0.5f else 0.35f
            }
            analyzed += frame
            run = if (active) run + frame else 0
            val confirm = if (model == null) rate / 25 else 2 * frame
            if (run >= confirm) {
                voiced += if (run == confirm) run else frame
                lastVoice = analyzed
            }
        }
    }

    private fun aboveBackground(frame: Int): Boolean {
        var power = 0.0
        for (i in analyzed until analyzed + frame) power += pcm[i].toDouble() * pcm[i]
        val rms = sqrt(power / frame)
        val floor = minOf(rms, 600.0)
        noise = if (noise < 0) floor else noise + (floor - noise) * 0.18
        return rms > maxOf(0.006 * 32768.0, noise * 2.0)
    }

    fun export(out: FloatBuffer) {
        check(ready)
        out.clear()
        val stride = rate / HZ
        var i = 0
        while (i < count - stride + 1) {
            out.put(pcm.mono16k(i, stride))
            i += stride
        }
        out.flip()
    }

    override fun close() {
        detector = null
        pcm.fill(0)
        count = 0
        voiced = 0
        previewVoice = 0
        previewAt = 0
        level = 0
        analyzed = 0
        lastVoice = 0
        run = 0
        noise = -1.0
    }

    companion object {
        const val VAD_SAMPLES = 512
        const val HZ = 16000
        const val KEYBOARD_SECONDS = 15
        const val SECONDS = 20
    }
}

/** CTC greedy collapse decoder for MSpeech Burmese syllable vocabulary. */
internal object Transcript {
    fun decode(frames: LongBuffer, vocabulary: List<String>): String {
        var previous = -1
        return buildString {
            while (frames.hasRemaining()) {
                val id = frames.get()
                require(id in 0L until vocabulary.size.toLong())
                val token = id.toInt()
                if (token != previous && token != 0) {
                    append(if (token == 1) "\uFFFD" else vocabulary[token])
                }
                previous = token
            }
        }.trim()
    }
}

internal class SpeechStop {
    @Volatile
    var cancelled = false
        private set
    private var request: OrtSession.RunOptions? = null

    fun checkActive() = check(!cancelled)

    @Synchronized
    fun attach(options: OrtSession.RunOptions) {
        checkActive()
        request = options
    }

    @Synchronized
    fun detach() {
        request = null
    }

    @Synchronized
    fun cancel() {
        cancelled = true
        runCatching { request?.setTerminate(true) }
    }
}

/** Silero VAD recurrent ONNX session (16 kHz, 32 ms frames). */
internal class Silero private constructor(
    private val environment: OrtEnvironment,
    private val session: OrtSession
) : VoiceDetector, AutoCloseable {
    private fun floats(size: Int) =
        ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private val input = floats(CONTEXT + Phrase.VAD_SAMPLES)
    private val state = floats(2 * 128)
    private val rate = LongBuffer.wrap(longArrayOf(Phrase.HZ.toLong()))

    override fun probability(samples: ShortArray, offset: Int, stride: Int): Float {
        input.position(CONTEXT)
        for (i in 0 until Phrase.VAD_SAMPLES) input.put(samples.mono16k(offset + i * stride, stride))
        input.rewind()
        OnnxTensor.createTensor(environment, input, longArrayOf(1, input.capacity().toLong())).use { audio ->
            OnnxTensor.createTensor(environment, state, longArrayOf(2, 1, 128)).use { history ->
                OnnxTensor.createTensor(environment, rate, longArrayOf()).use { hz ->
                    session.run(mapOf("input" to audio, "state" to history, "sr" to hz)).use { output ->
                        val probability = (output[0] as OnnxTensor).floatBuffer.get(0)
                        state.clear()
                        state.put((output[1] as OnnxTensor).floatBuffer)
                        state.rewind()
                        for (i in 0 until CONTEXT) input.put(i, input.get(Phrase.VAD_SAMPLES + i))
                        return probability
                    }
                }
            }
        }
    }

    override fun close() {
        for (buffer in listOf(input, state)) {
            buffer.clear()
            while (buffer.hasRemaining()) buffer.put(0f)
        }
        runCatching { session.close() }
    }

    companion object {
        private const val CONTEXT = 64

        fun open(context: Context): Silero? = try {
            val quiet = OrtLoggingLevel.ORT_LOGGING_LEVEL_FATAL
            val env = OrtEnvironment.getEnvironment(quiet, "PrismKeySpeech")
            val model = context.assets.open("speech/silero_vad_16k_op15.onnx").use { it.readBytes() }
            OrtSession.SessionOptions().use { options ->
                options.setSessionLogLevel(quiet)
                options.setInterOpNumThreads(1)
                options.setIntraOpNumThreads(1)
                options.setCPUArenaAllocator(false)
                options.addConfigEntry("session.intra_op.allow_spinning", "0")
                Silero(env, env.createSession(model, options))
            }
        } catch (_: Exception) {
            null
        }
    }
}

/** On-device Burmese ASR model (MSpeech Lite / Freococo ORT). */
internal class Freococo(context: Context) : AutoCloseable {
    private val vocabulary: List<String> = context.assets.open("speech/vocab.json").bufferedReader().use {
        val tokens = JSONObject(it.readText())
        val map = MutableList(tokens.length()) { "" }
        val keys = tokens.keys()
        while (keys.hasNext()) {
            val token = keys.next()
            map[tokens.getInt(token)] = token
        }
        check(map.none { syllable -> syllable.isEmpty() })
        map
    }

    private val quiet = OrtLoggingLevel.ORT_LOGGING_LEVEL_FATAL
    private val environment = OrtEnvironment.getEnvironment(quiet, "PrismKeySpeech")
    private val session: OrtSession = OrtSession.SessionOptions().use { settings ->
        settings.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT)
        settings.setSessionLogLevel(quiet)
        settings.setIntraOpNumThreads(2)
        settings.setInterOpNumThreads(1)
        settings.setCPUArenaAllocator(false)
        settings.setMemoryPatternOptimization(false)
        settings.addConfigEntry("session.load_model_format", "ORT")
        settings.addConfigEntry("session.intra_op.allow_spinning", "0")
        try {
            val graph = context.assets.openFd("speech/speech.ort").use { asset ->
                asset.createInputStream().use { stream ->
                    stream.channel.map(FileChannel.MapMode.READ_ONLY, asset.startOffset, asset.length)
                }
            }
            environment.createSession(graph, settings)
        } catch (_: Exception) {
            val bytes = context.assets.open("speech/speech.ort").use { it.readBytes() }
            environment.createSession(bytes, settings)
        }
    }

    fun decode(audio: FloatBuffer, stop: SpeechStop): String {
        require(audio.isDirect && audio.remaining() in 7200..(Phrase.HZ * Phrase.SECONDS))
        stop.checkActive()
        val shape = longArrayOf(1, audio.remaining().toLong())
        OnnxTensor.createTensor(environment, audio, shape).use { input ->
            OrtSession.RunOptions().use { request ->
                stop.attach(request)
                try {
                    session.run(mapOf("audio" to input), setOf("ids"), request).use { results ->
                        stop.checkActive()
                        return Transcript.decode((results[0] as OnnxTensor).longBuffer, vocabulary)
                    }
                } finally {
                    stop.detach()
                }
            }
        }
    }

    override fun close() {
        runCatching { session.close() }
    }
}

/**
 * Reference-counted warm model cache so continuous hands-free Burmese Voice-to-Text
 * starts the next sentence immediately without reloading the 17 MB ORT graph every turn,
 * while still releasing all RAM as soon as the voice panel is closed.
 */
internal object WarmBurmeseModel {
    private var model: Freococo? = null
    private var activeUsers = 0
    private var releasePending = false

    @Synchronized
    fun acquire(context: Context): Freococo {
        releasePending = false
        val current = model ?: Freococo(context.applicationContext).also { model = it }
        activeUsers++
        return current
    }

    @Synchronized
    fun releaseUser() {
        if (activeUsers > 0) activeUsers--
        if (activeUsers == 0 && releasePending) {
            releasePending = false
            val m = model
            model = null
            m?.close()
        }
    }

    @Synchronized
    fun releaseAll() {
        if (activeUsers == 0) {
            val m = model
            model = null
            releasePending = false
            m?.close()
        } else {
            releasePending = true
        }
    }
}

sealed interface OfflineVoiceUpdate {
    class Meter(val seconds: Int, val level: Int) : OfflineVoiceUpdate
    class Draft(val text: String) : OfflineVoiceUpdate
    data object Reading : OfflineVoiceUpdate
    class Result(val text: String) : OfflineVoiceUpdate
    class Problem(val description: String, val isSilence: Boolean = false) : OfflineVoiceUpdate
}

/**
 * Fully offline Burmese voice-to-text listener powered by MSpeech Lite (ONNX Runtime) + Silero VAD.
 * Works with zero internet connection and no Google Burmese pack required.
 */
class OfflineBurmeseListener(
    context: Context,
    private val limit: Int = Phrase.KEYBOARD_SECONDS,
    private val report: (OfflineVoiceUpdate) -> Unit
) {
    private val app = context.applicationContext
    private val stop = SpeechStop()
    @Volatile
    private var finish = false

    private fun canRecord(): Boolean =
        app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun start() {
        if (!canRecord()) {
            report(OfflineVoiceUpdate.Problem("Microphone ခွင့်ပြုချက် လိုအပ်ပါတယ်"))
            return
        }
        if (!occupied.compareAndSet(false, true)) {
            report(OfflineVoiceUpdate.Problem("Microphone အသုံးပြုနေပါသည်။ ခဏနေ ပြန်စမ်းပါ။"))
            return
        }
        worker.execute {
            val result = try {
                capture()
            } catch (_: SecurityException) {
                OfflineVoiceUpdate.Problem("Microphone ခွင့်ပြုချက် လိုအပ်ပါတယ်")
            } catch (_: Throwable) {
                OfflineVoiceUpdate.Problem("အသံကို မြန်မာစာအဖြစ် ပြောင်း၍ မရပါ။ ပြန်စမ်းပါ။")
            } finally {
                occupied.set(false)
            }
            update(result)
        }
    }

    /** Finish listening early and decode everything spoken so far. */
    fun stop() {
        finish = true
    }

    /** Abort immediately without committing text. */
    fun cancel() {
        stop.cancel()
    }

    private fun update(value: OfflineVoiceUpdate) {
        if (!stop.cancelled) main.post { if (!stop.cancelled) report(value) }
    }

    @SuppressLint("MissingPermission")
    private fun microphone(): AudioRecord {
        check(canRecord())
        val channel = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        for (rate in listOf(Phrase.HZ, 3 * Phrase.HZ)) {
            val minimum = AudioRecord.getMinBufferSize(rate, channel, encoding)
            if (minimum <= 0) continue
            val recorder = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    rate,
                    channel,
                    encoding,
                    maxOf(minimum * 2, rate / 4)
                )
            } catch (_: IllegalArgumentException) {
                continue
            }
            if (recorder.state == AudioRecord.STATE_INITIALIZED) return recorder
            recorder.release()
        }
        error("No supported audio input")
    }

    private fun lowMemory(): Boolean {
        val memory = ActivityManager.MemoryInfo()
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        am.getMemoryInfo(memory)
        return memory.lowMemory
    }

    private fun capture(): OfflineVoiceUpdate = SpeechPasses(app, stop).use { passes ->
        stop.checkActive()
        var owned: Phrase? = null
        try {
            val phrase = Silero.open(app).use { vad ->
                stop.checkActive()
                val mic = microphone()
                var scratch: ShortArray? = null
                val phrase: Phrase
                try {
                    val rate = mic.sampleRate
                    val data = ShortArray(rate / 40).also { scratch = it }
                    phrase = Phrase(rate, limit, vad).also { owned = it }
                    stop.checkActive()
                    mic.startRecording()
                    check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                    val start = SystemClock.elapsedRealtime()
                    var last = start - 100L
                    while (!finish && !stop.cancelled && !phrase.finished) {
                        val now = SystemClock.elapsedRealtime()
                        if (now - start > limit * 1000L) break
                        val read = mic.read(data, 0, data.size, AudioRecord.READ_NON_BLOCKING)
                        check(read >= 0)
                        if (read == 0) {
                            SystemClock.sleep(10)
                            continue
                        }
                        phrase.push(data, read)
                        if (!passes.busy && phrase.takePreview() && !lowMemory()) {
                            passes.preview(phrase) { text ->
                                if (!finish) update(OfflineVoiceUpdate.Draft(text))
                            }
                        }
                        if (now - last >= 80) {
                            last = now
                            update(OfflineVoiceUpdate.Meter(phrase.elapsed, phrase.level))
                        }
                    }
                } finally {
                    runCatching { mic.stop() }
                    try {
                        mic.release()
                    } finally {
                        scratch?.fill(0)
                    }
                }
                phrase
            }
            stop.checkActive()
            if (!phrase.ready) {
                return OfflineVoiceUpdate.Problem("စကားသံ မကြားရပါ။ ပြန်ပြောကြည့်ပါ။", isSilence = true)
            }
            if (lowMemory()) {
                return OfflineVoiceUpdate.Problem("မှတ်ဉာဏ် မလုံလောက်ပါ။ အခြား app များ ပိတ်ပြီး ပြန်စမ်းပါ။")
            }
            update(OfflineVoiceUpdate.Reading)
            val text = passes.finalText(phrase)
            return if (text.isBlank()) {
                OfflineVoiceUpdate.Problem("စကားသံ မကြားရပါ။ ပြန်ပြောကြည့်ပါ။", isSilence = true)
            } else {
                OfflineVoiceUpdate.Result(text)
            }
        } finally {
            owned?.close()
        }
    }

    companion object {
        private val main = Handler(Looper.getMainLooper())
        private val worker = Executors.newSingleThreadExecutor()
        private val occupied = AtomicBoolean(false)

        fun isBusy(): Boolean = occupied.get()

        fun releaseCachedModel() {
            WarmBurmeseModel.releaseAll()
        }
    }
}

private class SpeechPasses(private val app: Context, private val stop: SpeechStop) : AutoCloseable {
    private var model: Freococo? = null
    private val buffer = ByteBuffer.allocateDirect(Phrase.HZ * Phrase.SECONDS * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    private var current: Future<*>? = null
    val busy: Boolean get() = current?.isDone == false
    @Volatile
    private var ending = false

    private fun getModel(): Freococo {
        return model ?: WarmBurmeseModel.acquire(app).also { model = it }
    }

    fun preview(phrase: Phrase, show: (String) -> Unit) {
        check(!busy && !ending)
        phrase.export(buffer)
        current = previews.submit {
            try {
                if (ending || stop.cancelled) return@submit
                val text = getModel().decode(buffer, stop)
                if (!ending && !stop.cancelled && text.isNotBlank()) show(text)
            } catch (_: Exception) {
                // Final pass reports recognition errors if needed.
            }
        }
    }

    fun finalText(phrase: Phrase): String {
        ending = true
        runCatching { current?.get() }
        stop.checkActive()
        phrase.export(buffer)
        phrase.close()
        return getModel().decode(buffer, stop)
    }

    override fun close() {
        ending = true
        try {
            runCatching { current?.get() }
        } finally {
            buffer.clear()
            while (buffer.hasRemaining()) buffer.put(0f)
            if (model != null) {
                model = null
                WarmBurmeseModel.releaseUser()
            }
        }
    }

    companion object {
        private val previews = Executors.newSingleThreadExecutor()
    }
}
