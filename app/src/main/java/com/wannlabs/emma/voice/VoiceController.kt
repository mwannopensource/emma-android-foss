package com.wannlabs.emma.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import com.wannlabs.emma.api.EmmaVoiceClient
import com.wannlabs.emma.core.VoiceEnginePreference
import com.wannlabs.emma.core.VoicePhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.sqrt

/**
 * Dual-engine voice pipeline powering Live Voice Orb and quick mic input:
 * - Cloud engine: 16kHz PCM WAV capture -> Wannlabs Whisper STT (/voice/transcribe) & Kokoro TTS (/voice/speak)
 * - On-device engine: Android SpeechRecognizer (live partial text + auto end-of-speech) & Android TTS fallback
 * Emits real-time mic amplitude [0f..1f] for smooth orb animations and supports instant barge-in.
 */
class VoiceController(
    private val context: Context,
    private val voiceClient: EmmaVoiceClient,
    private val scope: CoroutineScope
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _phase = MutableStateFlow(VoicePhase.IDLE)
    val phase: StateFlow<VoicePhase> = _phase.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private var recordJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var androidTts: TextToSpeech? = null
    private var ttsReady = false

    @Volatile
    private var stopRecordingRequested = false

    init {
        androidTts = TextToSpeech(context.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
        }
    }

    fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun startListening(
        engine: VoiceEnginePreference,
        lang: String,
        onTranscript: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!hasAudioPermission()) {
            onError("Microphone permission is needed to talk to Olvie.")
            return
        }
        stopSpeaking()
        stopListening()
        _partialTranscript.value = ""

        if (engine == VoiceEnginePreference.ANDROID_ON_DEVICE && SpeechRecognizer.isRecognitionAvailable(context)) {
            startAndroidRecognizer(lang, onTranscript, onError)
        } else {
            startWhisperWavRecording(lang, onTranscript, onError)
        }
    }

    fun finishListening() {
        stopRecordingRequested = true
        mainHandler.post {
            runCatching { speechRecognizer?.stopListening() }
        }
    }

    fun stopListening() {
        stopRecordingRequested = true
        recordJob?.cancel()
        recordJob = null
        mainHandler.post {
            runCatching {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            }
            speechRecognizer = null
        }
        _amplitude.value = 0f
        if (_phase.value == VoicePhase.LISTENING || _phase.value == VoicePhase.TRANSCRIBING) {
            _phase.value = VoicePhase.IDLE
        }
    }

    fun speak(
        text: String,
        engine: VoiceEnginePreference,
        lang: String,
        onFinished: () -> Unit = {}
    ) {
        stopSpeaking()
        val clean = EmmaVoiceClient.stripMarkdownForSpeech(text)
        if (clean.isBlank()) {
            onFinished()
            return
        }
        _phase.value = VoicePhase.SPEAKING

        if (engine == VoiceEnginePreference.ANDROID_ON_DEVICE) {
            speakWithAndroidTts(clean, lang, onFinished)
            return
        }

        scope.launch(Dispatchers.IO) {
            val mp3Result = voiceClient.synthesizeSpeech(clean, lang)
            mp3Result.fold(
                onSuccess = { mp3Bytes ->
                    playMp3Bytes(mp3Bytes, onFinished)
                },
                onFailure = {
                    withContext(Dispatchers.Main) {
                        speakWithAndroidTts(clean, lang, onFinished)
                    }
                }
            )
        }
    }

    fun stopSpeaking() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        runCatching { androidTts?.stop() }
        if (_phase.value == VoicePhase.SPEAKING) {
            _phase.value = VoicePhase.IDLE
        }
    }

    fun setPhase(next: VoicePhase) {
        _phase.value = next
    }

    fun release() {
        stopListening()
        stopSpeaking()
        runCatching { androidTts?.shutdown() }
        androidTts = null
    }

    private fun startAndroidRecognizer(
        lang: String,
        onTranscript: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        mainHandler.post {
            _phase.value = VoicePhase.LISTENING
            val sr = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _phase.value = VoicePhase.LISTENING
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {
                    val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _amplitude.value = norm
                }

                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    _amplitude.value = 0f
                    _phase.value = VoicePhase.TRANSCRIBING
                }

                override fun onError(error: Int) {
                    _amplitude.value = 0f
                    _phase.value = VoicePhase.IDLE
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                            "Didn't catch that. Tap the orb to speak again."
                        else -> "Speech recognition error ($error)."
                    }
                    onError(msg)
                }

                override fun onResults(results: Bundle?) {
                    _amplitude.value = 0f
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    if (best.isNotBlank()) {
                        _partialTranscript.value = best
                        onTranscript(best)
                    } else {
                        _phase.value = VoicePhase.IDLE
                        onError("Didn't hear anything.")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val part = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    if (part.isNotBlank()) _partialTranscript.value = part
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (lang == "fr") "fr-CA" else "en-US")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            sr.startListening(intent)
        }
    }

    private fun startWhisperWavRecording(
        lang: String,
        onTranscript: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        stopRecordingRequested = false
        _phase.value = VoicePhase.LISTENING

        recordJob = scope.launch(Dispatchers.IO) {
            val sampleRate = 16_000
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val audioFormat = AudioFormat.ENCODING_PCM_16BIT
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
                .coerceAtLeast(3200)

            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    channelConfig,
                    audioFormat,
                    minBuf * 2
                )
            }.getOrNull()

            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                _phase.value = VoicePhase.IDLE
                withContext(Dispatchers.Main) { onError("Couldn't access microphone.") }
                return@launch
            }

            val pcmOut = ByteArrayOutputStream()
            val buf = ShortArray(1024)
            var heardSpeech = false
            var silenceMs = 0L
            val startedAt = System.currentTimeMillis()

            try {
                recorder.startRecording()
                while (isActive && !stopRecordingRequested) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        val bb = ByteBuffer.allocate(read * 2).order(ByteOrder.LITTLE_ENDIAN)
                        for (i in 0 until read) {
                            val s = buf[i]
                            bb.putShort(s)
                            sumSq += (s.toDouble() * s.toDouble())
                        }
                        pcmOut.write(bb.array())
                        val rms = sqrt(sumSq / read) / 32768.0
                        val level = (rms * 7.5).toFloat().coerceIn(0f, 1f)
                        _amplitude.value = level

                        val chunkMs = (read * 1000L) / sampleRate
                        if (rms > 0.018) {
                            heardSpeech = true
                            silenceMs = 0L
                        } else if (heardSpeech) {
                            silenceMs += chunkMs
                            if (silenceMs >= 1500L) break
                        }
                        if (System.currentTimeMillis() - startedAt > 25_000L) break
                    }
                }
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                _amplitude.value = 0f
            }

            val pcmBytes = pcmOut.toByteArray()
            if (pcmBytes.size < 3200) {
                _phase.value = VoicePhase.IDLE
                withContext(Dispatchers.Main) { onError("Tap the orb and speak clearly.") }
                return@launch
            }

            _phase.value = VoicePhase.TRANSCRIBING
            val wav = wrapPcmAsWav(pcmBytes, sampleRate, 1, 16)
            val result = voiceClient.transcribe(wav, lang)
            withContext(Dispatchers.Main) {
                result.fold(
                    onSuccess = { text ->
                        if (text.isBlank()) {
                            _phase.value = VoicePhase.IDLE
                            onError("Didn't catch any speech.")
                        } else {
                            _partialTranscript.value = text
                            onTranscript(text)
                        }
                    },
                    onFailure = { e ->
                        _phase.value = VoicePhase.IDLE
                        onError(e.message ?: "Transcription failed.")
                    }
                )
            }
        }
    }

    private fun playMp3Bytes(bytes: ByteArray, onFinished: () -> Unit) {
        val dir = File(context.cacheDir, "audio").apply { mkdirs() }
        val file = File(dir, "emma_tts_${System.currentTimeMillis()}.mp3")
        FileOutputStream(file).use { it.write(bytes) }

        mainHandler.post {
            runCatching {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(file.absolutePath)
                    setOnCompletionListener {
                        it.release()
                        if (mediaPlayer === it) mediaPlayer = null
                        file.delete()
                        _phase.value = VoicePhase.IDLE
                        onFinished()
                    }
                    setOnErrorListener { player, _, _ ->
                        player.release()
                        if (mediaPlayer === player) mediaPlayer = null
                        file.delete()
                        _phase.value = VoicePhase.IDLE
                        onFinished()
                        true
                    }
                    prepare()
                    start()
                }
                mediaPlayer = mp
            }.onFailure {
                file.delete()
                _phase.value = VoicePhase.IDLE
                onFinished()
            }
        }
    }

    private fun speakWithAndroidTts(text: String, lang: String, onFinished: () -> Unit) {
        val tts = androidTts
        if (tts == null || !ttsReady) {
            _phase.value = VoicePhase.IDLE
            onFinished()
            return
        }
        tts.language = if (lang == "fr") Locale.CANADA_FRENCH else Locale.US
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                _phase.value = VoicePhase.IDLE
                mainHandler.post(onFinished)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _phase.value = VoicePhase.IDLE
                mainHandler.post(onFinished)
            }
        })
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "emma_${System.currentTimeMillis()}")
    }

    companion object {
        fun wrapPcmAsWav(pcm: ByteArray, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
            val byteRate = sampleRate * channels * bitsPerSample / 8
            val blockAlign = channels * bitsPerSample / 8
            val dataLen = pcm.size
            val totalDataLen = dataLen + 36
            val out = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN)
            out.put("RIFF".toByteArray(Charsets.US_ASCII))
            out.putInt(totalDataLen)
            out.put("WAVE".toByteArray(Charsets.US_ASCII))
            out.put("fmt ".toByteArray(Charsets.US_ASCII))
            out.putInt(16) // PCM chunk size
            out.putShort(1) // PCM format
            out.putShort(channels.toShort())
            out.putInt(sampleRate)
            out.putInt(byteRate)
            out.putShort(blockAlign.toShort())
            out.putShort(bitsPerSample.toShort())
            out.put("data".toByteArray(Charsets.US_ASCII))
            out.putInt(dataLen)
            out.put(pcm)
            return out.array()
        }
    }
}
