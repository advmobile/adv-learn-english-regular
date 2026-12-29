package org.callapp.regularenglish.game

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Procedural sound engine for the games — the Android counterpart of the web
 * version's WebAudio engine. All audio is synthesized in code (no assets):
 * a gentle C–Am–F–G pad loop with a pentatonic music-box melody at 76 BPM,
 * plus collect / wrong / word-complete effects. Files are generated once
 * into the cache dir and played with MediaPlayer (music) + SoundPool (sfx).
 */
class GameSoundPlayer(private val context: Context) {

    @Volatile
    var muted: Boolean = false

    private var prepared = false
    private var musicPlayer: MediaPlayer? = null
    private var voicePlayer: MediaPlayer? = null
    private var soundPool: SoundPool? = null
    private var collectId = 0
    private var wrongId = 0
    private var completeId = 0
    private var popId = 0
    private var chimeId = 0
    private lateinit var musicFile: File

    fun startMusic() {
        prepare()
        try {
            if (musicPlayer == null) {
                musicPlayer = MediaPlayer().apply {
                    setAudioAttributes(gameAudioAttributes())
                    setDataSource(musicFile.absolutePath)
                    isLooping = true
                    setVolume(0.55f, 0.55f)
                    prepare()
                }
            }
            val player = musicPlayer ?: return
            if (!muted && !player.isPlaying) player.start()
        } catch (e: Exception) {
            // Sound must never crash the game.
        }
    }

    fun pauseMusic() {
        try {
            musicPlayer?.let { if (it.isPlaying) it.pause() }
        } catch (e: Exception) {
        }
    }

    fun resumeMusic() {
        try {
            val player = musicPlayer ?: return
            if (!muted && !player.isPlaying) player.start()
        } catch (e: Exception) {
        }
    }

    fun stopMusic() {
        try {
            musicPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (e: Exception) {
        }
        musicPlayer = null
    }

    fun playCollect() = playEffect(collectId)
    fun playWrong() = playEffect(wrongId)
    fun playComplete() = playEffect(completeId)

    /** Short tile-tap blip (Sentence Builder). */
    fun playPop() = playEffect(popId)

    /** Bright music-box arpeggio: a sentence rebuilt correctly. */
    fun playChime() = playEffect(chimeId)

    private fun playEffect(soundId: Int) {
        if (muted || soundId == 0) return
        try {
            soundPool?.play(soundId, 0.9f, 0.9f, 1, 0, 1f)
        } catch (e: Exception) {
        }
    }

    /** Plays the recorded pronunciation of a word (URL from the local DB), if any. */
    fun playPronunciation(url: String?) {
        if (url.isNullOrBlank()) return
        try {
            voicePlayer?.release()
            voicePlayer = MediaPlayer().apply {
                setAudioAttributes(gameAudioAttributes())
                setDataSource(url)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { it.release() }
                setOnErrorListener { mp, _, _ -> mp.release(); true }
                prepareAsync()
            }
        } catch (e: Exception) {
        }
    }

    fun release() {
        stopMusic()
        try {
            voicePlayer?.release()
        } catch (e: Exception) {
        }
        voicePlayer = null
        soundPool?.release()
        soundPool = null
        prepared = false
    }

    private fun prepare() {
        if (prepared) return
        val dir = File(context.cacheDir, "game-audio").apply { mkdirs() }
        musicFile = File(dir, "music.wav")
        val collectFile = File(dir, "collect.wav")
        val wrongFile = File(dir, "uhoh.wav") // new name: old wrong.wav stays cached on devices
        val completeFile = File(dir, "complete.wav")
        val popFile = File(dir, "pop.wav")
        val chimeFile = File(dir, "chime.wav")
        if (!musicFile.exists()) writeWav(musicFile, synthMusic())
        if (!collectFile.exists()) writeWav(collectFile, synthCollect())
        if (!wrongFile.exists()) writeWav(wrongFile, synthWrong())
        if (!completeFile.exists()) writeWav(completeFile, synthComplete())
        if (!popFile.exists()) writeWav(popFile, synthPop())
        if (!chimeFile.exists()) writeWav(chimeFile, synthChime())
        soundPool = SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(gameAudioAttributes())
            .build()
        collectId = soundPool?.load(collectFile.absolutePath, 1) ?: 0
        wrongId = soundPool?.load(wrongFile.absolutePath, 1) ?: 0
        completeId = soundPool?.load(completeFile.absolutePath, 1) ?: 0
        popId = soundPool?.load(popFile.absolutePath, 1) ?: 0
        chimeId = soundPool?.load(chimeFile.absolutePath, 1) ?: 0
        prepared = true
    }

    private fun gameAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

    // ---- Synthesis (22050 Hz mono PCM) ----

    private fun synthMusic(): ShortArray {
        val seconds = 8.0
        val total = (SAMPLE_RATE * seconds).toInt()
        val out = DoubleArray(total)
        // Pad: C – Am – F – G, one chord every 2 seconds.
        val chords = listOf(
            doubleArrayOf(261.63, 329.63, 392.00),
            doubleArrayOf(220.00, 261.63, 329.63),
            doubleArrayOf(174.61, 220.00, 261.63),
            doubleArrayOf(196.00, 246.94, 293.66)
        )
        val chordLen = total / chords.size
        for (c in chords.indices) {
            val start = c * chordLen
            for (i in 0 until chordLen) {
                val t = i / SAMPLE_RATE.toDouble()
                val env = sin(PI * i / chordLen) // smooth in/out per chord, seamless loop
                var v = 0.0
                for (f in chords[c]) v += sin(2 * PI * f * t) + 0.4 * sin(2 * PI * f * 0.5 * t)
                out[start + i] += v * 0.055 * env
            }
        }
        // Music-box melody: C-major pentatonic on a 0.5 s grid (null = rest).
        val melody = listOf(
            659.25, null, 783.99, null, 880.00, 783.99, 659.25, null,
            587.33, null, 523.25, 587.33, 659.25, null, 440.00, null
        )
        val slot = (SAMPLE_RATE * 0.5).toInt()
        for (s in melody.indices) {
            val freq = melody[s] ?: continue
            val start = s * slot
            val noteLen = (SAMPLE_RATE * 0.45).toInt()
            for (i in 0 until noteLen) {
                if (start + i >= total) break
                val t = i / SAMPLE_RATE.toDouble()
                val env = exp(-6.0 * t)
                out[start + i] += (sin(2 * PI * freq * t) + 0.3 * sin(2 * PI * freq * 3 * t)) * 0.16 * env
            }
        }
        return toShorts(out)
    }

    private fun synthCollect(): ShortArray {
        val len = (SAMPLE_RATE * 0.22).toInt()
        val out = DoubleArray(len)
        for (i in 0 until len) {
            val t = i / SAMPLE_RATE.toDouble()
            val freq = 987.77 + (1318.51 - 987.77) * (i.toDouble() / len)
            out[i] = sin(2 * PI * freq * t) * exp(-9.0 * t) * 0.5
        }
        return toShorts(out)
    }

    private fun synthWrong(): ShortArray {
        // "Uh-oh!" - two falling notes: a short higher one, then a lower slide.
        val len = (SAMPLE_RATE * 0.52).toInt()
        val out = DoubleArray(len)
        var phase = 0.0
        for (i in 0 until len) {
            val t = i / SAMPLE_RATE.toDouble()
            val freq = when {
                t < 0.17 -> 370.0 - (t / 0.17) * 21.0 // "uh"
                t < 0.23 -> 349.0 - ((t - 0.17) / 0.06) * 87.0 // dip between the notes
                else -> 262.0 - ((t - 0.23) / 0.29) * 29.0 // "oh"
            }
            phase += 2 * PI * freq / SAMPLE_RATE
            val env = min(1.0, t / 0.015) * (1.0 - max(0.0, (t - 0.40) / 0.12))
            out[i] = (sin(phase) + 0.25 * sin(phase * 2)) * env * 0.5
        }
        return toShorts(out)
    }

    private fun synthComplete(): ShortArray {
        val len = (SAMPLE_RATE * 0.7).toInt()
        val out = DoubleArray(len)
        val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50)
        for (n in notes.indices) {
            val start = (SAMPLE_RATE * 0.09 * n).toInt()
            val noteLen = (SAMPLE_RATE * 0.4).toInt()
            for (i in 0 until noteLen) {
                if (start + i >= len) break
                val t = i / SAMPLE_RATE.toDouble()
                out[start + i] += sin(2 * PI * notes[n] * t) * exp(-8.0 * t) * 0.4
            }
        }
        return toShorts(out)
    }

    private fun synthPop(): ShortArray {
        val len = (SAMPLE_RATE * 0.09).toInt()
        val out = DoubleArray(len)
        for (i in 0 until len) {
            val t = i / SAMPLE_RATE.toDouble()
            val freq = 620.0 + (940.0 - 620.0) * (i.toDouble() / len)
            out[i] = (sin(2 * PI * freq * t) + 0.25 * sin(2 * PI * freq * 2 * t)) * exp(-16.0 * t) * 0.4
        }
        return toShorts(out)
    }

    private fun synthChime(): ShortArray {
        val len = (SAMPLE_RATE * 0.55).toInt()
        val out = DoubleArray(len)
        val notes = doubleArrayOf(1318.51, 1567.98, 2093.00)
        for (n in notes.indices) {
            val start = (SAMPLE_RATE * 0.06 * n).toInt()
            val noteLen = (SAMPLE_RATE * 0.38).toInt()
            for (i in 0 until noteLen) {
                if (start + i >= len) break
                val t = i / SAMPLE_RATE.toDouble()
                out[start + i] += (sin(2 * PI * notes[n] * t) + 0.3 * sin(2 * PI * notes[n] * 3 * t)) * exp(-7.0 * t) * 0.34
            }
        }
        return toShorts(out)
    }

    private fun toShorts(data: DoubleArray): ShortArray {
        val out = ShortArray(data.size)
        for (i in data.indices) {
            out[i] = (data[i].coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun writeWav(file: File, samples: ShortArray) {
        val byteRate = SAMPLE_RATE * 2
        FileOutputStream(file).use { out ->
            fun writeIntLE(v: Int) {
                out.write(v and 0xff); out.write(v shr 8 and 0xff); out.write(v shr 16 and 0xff); out.write(v shr 24 and 0xff)
            }
            fun writeShortLE(v: Int) {
                out.write(v and 0xff); out.write(v shr 8 and 0xff)
            }
            out.write("RIFF".toByteArray(Charsets.US_ASCII))
            writeIntLE(36 + samples.size * 2)
            out.write("WAVE".toByteArray(Charsets.US_ASCII))
            out.write("fmt ".toByteArray(Charsets.US_ASCII))
            writeIntLE(16)
            writeShortLE(1) // PCM
            writeShortLE(1) // mono
            writeIntLE(SAMPLE_RATE)
            writeIntLE(byteRate)
            writeShortLE(2) // block align
            writeShortLE(16) // bits per sample
            out.write("data".toByteArray(Charsets.US_ASCII))
            writeIntLE(samples.size * 2)
            val buffer = ByteArray(8192)
            var bi = 0
            for (s in samples) {
                val v = s.toInt()
                buffer[bi++] = (v and 0xff).toByte()
                buffer[bi++] = (v shr 8 and 0xff).toByte()
                if (bi == buffer.size) {
                    out.write(buffer)
                    bi = 0
                }
            }
            if (bi > 0) out.write(buffer, 0, bi)
        }
    }

    private companion object {
        const val SAMPLE_RATE = 22050
    }
}
