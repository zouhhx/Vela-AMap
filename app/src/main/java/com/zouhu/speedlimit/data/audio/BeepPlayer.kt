package com.zouhu.speedlimit.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.util.Log
import com.zouhu.speedlimit.data.nav.NavTrace
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure PCM/WAV waveform synthesizer for Velora's severe-overspeed alert chime.
 *
 * Produces a 340 ms, 44.1 kHz 16-bit mono dual-chime tone with a short silent lead-in
 * (to survive speaker amp / Bluetooth A2DP wake-up), smooth cosine attack/release envelopes
 * (zero click), and subtle 2nd harmonics for high clarity on both phone and car speakers.
 */
internal object BeepWaveform {
    const val SAMPLE_RATE_HZ = 44_100
    const val WAV_HEADER_BYTES = 44
    const val LEAD_IN_MS = 20
    const val FIRST_TONE_MS = 110
    const val GAP_MS = 60
    const val SECOND_TONE_MS = 140
    const val TAIL_MS = 10
    const val TOTAL_MS = LEAD_IN_MS + FIRST_TONE_MS + GAP_MS + SECOND_TONE_MS + TAIL_MS

    private const val FIRST_FREQ_HZ = 1_046.5 // C6
    private const val SECOND_FREQ_HZ = 1_318.5 // E6

    fun generate(): ShortArray {
        val totalSamples = msToSamples(TOTAL_MS)
        val out = ShortArray(totalSamples)
        renderTone(
            out = out,
            startSample = msToSamples(LEAD_IN_MS),
            durationSamples = msToSamples(FIRST_TONE_MS),
            freqHz = FIRST_FREQ_HZ,
            gain = 0.88,
            attackMs = 8,
            releaseMs = 12,
        )
        renderTone(
            out = out,
            startSample = msToSamples(LEAD_IN_MS + FIRST_TONE_MS + GAP_MS),
            durationSamples = msToSamples(SECOND_TONE_MS),
            freqHz = SECOND_FREQ_HZ,
            gain = 0.92,
            attackMs = 8,
            releaseMs = 18,
        )
        return out
    }

    fun generateWavBytes(samples: ShortArray = generate()): ByteArray {
        val dataBytes = samples.size * 2
        val buf = ByteBuffer.allocate(WAV_HEADER_BYTES + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.put('R'.code.toByte()).put('I'.code.toByte()).put('F'.code.toByte()).put('F'.code.toByte())
        buf.putInt(36 + dataBytes)
        buf.put('W'.code.toByte()).put('A'.code.toByte()).put('V'.code.toByte()).put('E'.code.toByte())
        buf.put('f'.code.toByte()).put('m'.code.toByte()).put('t'.code.toByte()).put(' '.code.toByte())
        buf.putInt(16) // PCM fmt chunk size
        buf.putShort(1) // AudioFormat = 1 (PCM)
        buf.putShort(1) // NumChannels = 1 (Mono)
        buf.putInt(SAMPLE_RATE_HZ)
        buf.putInt(SAMPLE_RATE_HZ * 2) // ByteRate = SampleRate * NumChannels * BitsPerSample/8
        buf.putShort(2) // BlockAlign
        buf.putShort(16) // BitsPerSample
        buf.put('d'.code.toByte()).put('a'.code.toByte()).put('t'.code.toByte()).put('a'.code.toByte())
        buf.putInt(dataBytes)
        for (sample in samples) {
            buf.putShort(sample)
        }
        return buf.array()
    }

    internal fun msToSamples(ms: Int): Int = (SAMPLE_RATE_HZ * ms) / 1_000

    private fun renderTone(
        out: ShortArray,
        startSample: Int,
        durationSamples: Int,
        freqHz: Double,
        gain: Double,
        attackMs: Int,
        releaseMs: Int,
    ) {
        val attackSamples = msToSamples(attackMs).coerceAtLeast(1)
        val releaseSamples = msToSamples(releaseMs).coerceAtLeast(1)
        val twoPiF = 2.0 * PI * freqHz / SAMPLE_RATE_HZ
        for (i in 0 until durationSamples) {
            val idx = startSample + i
            if (idx !in out.indices) break
            val env = when {
                i < attackSamples -> 0.5 * (1.0 - cos(PI * i / attackSamples))
                i >= durationSamples - releaseSamples -> {
                    val rem = durationSamples - 1 - i
                    0.5 * (1.0 - cos(PI * rem / releaseSamples))
                }
                else -> 1.0
            }
            // Fundamental + 25% 2nd harmonic normalized to 1.0 so small speakers reproduce crisply.
            val wave = (sin(twoPiF * i) + 0.25 * sin(2.0 * twoPiF * i)) / 1.25
            val sample = (wave * env * gain * Short.MAX_VALUE).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[idx] = sample.toShort()
        }
    }
}

/**
 * Severe-overspeed chime player.
 *
 * Plays an in-memory RIFF WAV through [MediaPlayer] with [AudioAttributes.USAGE_MEDIA] and
 * [AudioAttributes.CONTENT_TYPE_MUSIC] (matching standard media playback and [com.zouhu.speedlimit.data.tts.TtsPlayer]),
 * avoiding OEM audio-routing / static-buffer silence issues seen with `ToneGenerator(STREAM_NOTIFICATION)`
 * and `AudioTrack(MODE_STATIC, USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)` on MIUI Android 13.
 * Falls back to streaming [AudioTrack] (`MODE_STREAM`, `USAGE_MEDIA`) if `MediaPlayer` fails.
 * Never requests exclusive audio focus so it does not interrupt navigation TTS.
 */
class BeepPlayer(context: Context? = null) {
    private val appContext = context?.applicationContext
    private val lock = Any()
    private val pcm: ShortArray by lazy { BeepWaveform.generate() }
    private val wavBytes: ByteArray by lazy { BeepWaveform.generateWavBytes(pcm) }
    private var executor: ExecutorService? = null
    private var activePlayer: MediaPlayer? = null
    private var activeTrack: AudioTrack? = null
    @Volatile
    private var released = false

    fun beep() {
        val worker = synchronized(lock) {
            if (released) return
            executor ?: Executors.newSingleThreadExecutor { r ->
                Thread(r, "Velora-BeepPlayer").apply { isDaemon = true }
            }.also { executor = it }
        }
        runCatching {
            worker.execute { playOffMain() }
        }
    }

    private fun playOffMain() {
        if (released) return
        logAudioState()
        if (!playWithMediaPlayer()) {
            playWithStreamingTrack()
        }
    }

    private fun logAudioState() {
        val am = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am == null) {
            NavTrace.log("BEEP", "trigger ctx=null")
            return
        }
        val info = runCatching {
            val music = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val musicMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val notif = am.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
            val notifMax = am.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION)
            val ringer = am.ringerMode
            val mode = am.mode
            val muted = am.isStreamMute(AudioManager.STREAM_MUSIC)
            "trigger music=$music/$musicMax muted=$muted notif=$notif/$notifMax ringer=$ringer mode=$mode"
        }.getOrElse { "trigger stateErr=${it.javaClass.simpleName}" }
        NavTrace.log("BEEP", info)
    }

    private fun playWithMediaPlayer(): Boolean {
        val bytes = wavBytes
        var created: MediaPlayer? = null
        return runCatching {
            val mp = MediaPlayer()
            created = mp
            mp.setAudioAttributes(mediaAudioAttributes())
            mp.setVolume(1.0f, 1.0f)
            mp.setDataSource(InMemoryWavDataSource(bytes))
            mp.setOnCompletionListener { finished ->
                NavTrace.log("BEEP", "mp complete")
                synchronized(lock) {
                    if (activePlayer === finished) activePlayer = null
                }
                releaseMediaPlayerQuietly(finished)
            }
            mp.setOnErrorListener { failed, what, extra ->
                NavTrace.log("BEEP", "mp error what=$what extra=$extra")
                synchronized(lock) {
                    if (activePlayer === failed) activePlayer = null
                }
                releaseMediaPlayerQuietly(failed)
                true
            }
            mp.prepare()
            val oldPlayer = synchronized(lock) {
                if (released) {
                    releaseMediaPlayerQuietly(mp)
                    return true
                }
                activePlayer.also { activePlayer = mp }
            }
            releaseMediaPlayerQuietly(oldPlayer)
            mp.start()
            NavTrace.log("BEEP", "mp start ok=true bytes=${bytes.size}")
            true
        }.getOrElse { err ->
            Log.w(TAG, "MediaPlayer beep failed: ${err.message}")
            NavTrace.log("BEEP", "mp failed=${err.javaClass.simpleName}:${err.message}")
            releaseMediaPlayerQuietly(created)
            false
        }
    }

    private fun playWithStreamingTrack() {
        if (released) return
        val samples = pcm
        val minBuf = runCatching {
            AudioTrack.getMinBufferSize(
                BeepWaveform.SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        }.getOrDefault(-1)
        if (minBuf <= 0) {
            NavTrace.log("BEEP", "stream minBuf=$minBuf")
            return
        }
        val bufSize = maxOf(minBuf * 2, 8_192)
        val track = runCatching {
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(BeepWaveform.SAMPLE_RATE_HZ)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            AudioTrack.Builder()
                .setAudioAttributes(mediaAudioAttributes())
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrElse { err ->
            Log.w(TAG, "AudioTrack stream build failed: ${err.message}")
            NavTrace.log("BEEP", "stream buildFailed=${err.javaClass.simpleName}:${err.message}")
            return
        }

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            NavTrace.log("BEEP", "stream notInit state=${track.state}")
            runCatching { track.release() }
            return
        }

        val oldTrack = synchronized(lock) {
            if (released) {
                runCatching { track.release() }
                return
            }
            activeTrack.also { activeTrack = track }
        }
        releaseTrackQuietly(oldTrack)

        try {
            runCatching { track.setVolume(AudioTrack.getMaxVolume()) }
            track.play()
            val written = track.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
            NavTrace.log("BEEP", "stream written=$written/${samples.size} state=${track.playState}")
            Thread.sleep(150L)
        } catch (err: Throwable) {
            Log.w(TAG, "AudioTrack stream play failed: ${err.message}")
            NavTrace.log("BEEP", "stream playFailed=${err.javaClass.simpleName}:${err.message}")
        } finally {
            synchronized(lock) {
                if (activeTrack === track) activeTrack = null
            }
            releaseTrackQuietly(track)
        }
    }

    private fun mediaAudioAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    fun release() {
        val (mpToRelease, trackToRelease, execToShutdown) = synchronized(lock) {
            released = true
            val mp = activePlayer.also { activePlayer = null }
            val tr = activeTrack.also { activeTrack = null }
            val ex = executor.also { executor = null }
            Triple(mp, tr, ex)
        }
        releaseMediaPlayerQuietly(mpToRelease)
        releaseTrackQuietly(trackToRelease)
        runCatching { execToShutdown?.shutdownNow() }
    }

    private fun releaseMediaPlayerQuietly(mp: MediaPlayer?) {
        if (mp == null) return
        runCatching { if (mp.isPlaying) mp.stop() }
        runCatching { mp.release() }
    }

    private fun releaseTrackQuietly(track: AudioTrack?) {
        if (track == null) return
        runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
        }
        runCatching { track.release() }
    }

    private class InMemoryWavDataSource(private val bytes: ByteArray) : MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position < 0L || position >= bytes.size) return -1
            val start = position.toInt()
            val count = minOf(size, bytes.size - start)
            System.arraycopy(bytes, start, buffer, offset, count)
            return count
        }

        override fun getSize(): Long = bytes.size.toLong()

        override fun close() = Unit
    }

    private companion object {
        const val TAG = "VeloraBeep"
    }
}
