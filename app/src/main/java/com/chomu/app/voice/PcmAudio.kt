package com.chomu.app.voice

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor

/** Streaming PCM16 mono player (24 kHz for Gemini Live and Cartesia raw output). */
class PcmPlayer(val sampleRate: Int = 24_000) {

    private var track: AudioTrack? = null
    private var started = false

    @Synchronized
    fun start() {
        if (track != null && started) return
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val t = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 4)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        t.play()
        track = t
        started = true
    }

    @Synchronized
    fun write(pcm: ByteArray) {
        if (pcm.isEmpty()) return
        if (!started) start()
        track?.write(pcm, 0, pcm.size)
    }

    @Synchronized
    fun flush() {
        val t = track ?: return
        runCatching {
            t.pause()
            t.flush()
            t.play()
        }
    }

    @Synchronized
    fun stop() {
        val t = track
        track = null
        started = false
        if (t != null) {
            runCatching { t.pause() }
            runCatching { t.flush() }
            runCatching { t.stop() }
            runCatching { t.release() }
        }
    }

    /** Plays a complete buffer and returns once the estimated playback duration has elapsed. */
    fun playAll(pcm: ByteArray, maxWaitMs: Long = 45_000) {
        start()
        write(pcm)
        val durationMs = (pcm.size.toLong() * 1000L) / (sampleRate.toLong() * 2L)
        Thread.sleep(durationMs.coerceIn(0, maxWaitMs))
        stop()
    }

    companion object {
        fun estimatedDurationMs(bytes: Int, sampleRate: Int = 24_000): Long =
            (bytes.toLong() * 1000L) / (sampleRate.toLong() * 2L)
    }
}

/** 16 kHz PCM16 microphone capture with hardware echo cancellation / noise suppression. */
class PcmRecorder(
    val sampleRate: Int = 16_000,
    private val onFrame: (ByteArray) -> Unit
) {
    private var record: AudioRecord? = null
    private var thread: Thread? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null

    @Volatile
    private var running = false

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false
        val rec = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf * 2, 6400)
            )
        }.getOrNull() ?: return false
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { rec.release() }
            return false
        }
        runCatching { if (AcousticEchoCanceler.isAvailable()) aec = AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true } }
        runCatching { if (NoiseSuppressor.isAvailable()) ns = NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true } }
        runCatching { if (AutomaticGainControl.isAvailable()) agc = AutomaticGainControl.create(rec.audioSessionId)?.apply { enabled = true } }
        record = rec
        running = true
        runCatching { rec.startRecording() }
        thread = Thread({
            val buf = ByteArray(640) // 20 ms at 16 kHz mono PCM16
            while (running) {
                val n = runCatching { rec.read(buf, 0, buf.size) }.getOrDefault(-1)
                if (n > 0) runCatching { onFrame(buf.copyOf(n)) }
            }
        }, "chomu-mic").apply { isDaemon = true; start() }
        return true
    }

    fun stop() {
        running = false
        runCatching { record?.stop() }
        runCatching { thread?.join(400) }
        runCatching { record?.release() }
        record = null
        thread = null
        listOf(aec, ns, agc).forEach { fx -> runCatching { fx?.enabled = false; fx?.release() } }
        aec = null; ns = null; agc = null
    }
}
