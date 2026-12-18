package com.lokeachess.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log

/**
 * Where [ChessSoundPlayer] sends its samples. The production implementation is a [SoundPool];
 * tests drive a recording implementation so the timing, volume and mute rules can be checked
 * without an audio device.
 */
internal interface ChessSoundBackend {
    fun play(sound: ChessSound, volume: Float)

    fun pause()

    fun resume()

    fun release()
}

/**
 * Short, preloaded chess sounds. All samples are decoded once into a [SoundPool] so a
 * move never waits for a file read, playback never touches the main thread beyond the queue
 * call, and repeated events cannot stack up into noise.
 */
class ChessSoundPlayer internal constructor(
    private val backend: ChessSoundBackend?,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    constructor(context: Context) : this(SoundPoolBackend(context.applicationContext))

    private var enabled = true
    private var explosionSounds = true
    private var volume = DEFAULT_VOLUME
    private var paused = false
    private val lastPlayedAt = LongArray(ChessSound.entries.size) { Long.MIN_VALUE }

    fun configure(enabled: Boolean, volume: Float, explosionSounds: Boolean = true) {
        this.enabled = enabled
        this.volume = volume.coerceIn(0f, 1f)
        this.explosionSounds = explosionSounds
    }

    /**
     * Plays [sound] unless sounds are off, muted, paused with the app in the background, or the
     * same sound started moments ago. Returns whether a sample was handed to the backend.
     *
     * An explosion with explosion sounds turned off falls back to the ordinary capture sound, so
     * an atomic capture still has feedback without the blast.
     */
    fun play(sound: ChessSound): Boolean {
        val backend = backend ?: return false
        if (!enabled || volume <= MUTE_THRESHOLD || paused) return false
        val effective = if (sound == ChessSound.EXPLOSION && !explosionSounds) {
            ChessSound.CAPTURE
        } else {
            sound
        }
        val now = nowMs()
        val previous = lastPlayedAt[effective.ordinal]
        if (previous != Long.MIN_VALUE && now - previous < minRepeatIntervalMs(effective)) return false
        lastPlayedAt[effective.ordinal] = now
        backend.play(effective, volume)
        return true
    }

    /** The app went to the background: stop the current sample and ignore new ones. */
    fun pause() {
        paused = true
        backend?.pause()
    }

    fun resume() {
        paused = false
        backend?.resume()
    }

    fun release() {
        backend?.release()
    }

    companion object {
        const val DEFAULT_VOLUME = 0.7f
        private const val MUTE_THRESHOLD = 0.01f
        // Two moves cannot happen this close together; the window only drops duplicate events.
        private const val MIN_REPEAT_INTERVAL_MS = 30L
        // An explosion rings for about 600 ms, so a second one inside this window would only
        // muddy the first. A premove chain still gets every capture, just not on top of itself.
        private const val EXPLOSION_MIN_INTERVAL_MS = 120L

        private fun minRepeatIntervalMs(sound: ChessSound): Long =
            if (sound == ChessSound.EXPLOSION) EXPLOSION_MIN_INTERVAL_MS else MIN_REPEAT_INTERVAL_MS
    }
}

/**
 * Which sample of a multi-sample sound to play next. Pure so the rotation can be tested without
 * an audio device: it starts at the cursor and walks forward, skipping samples that have not
 * finished decoding, so a run of captures never repeats a variation while another is ready.
 */
internal object SoundVariationPicker {

    fun pick(cursor: Int, count: Int, isReady: (Int) -> Boolean): Int? {
        if (count <= 0) return null
        val start = cursor.mod(count)
        return (0 until count)
            .map { (start + it) % count }
            .firstOrNull(isReady)
    }

    /** Where the next pick starts once [played] was used. */
    fun advance(played: Int, count: Int): Int = if (count <= 0) 0 else (played + 1) % count
}

/**
 * [SoundPool] with every sample loaded at construction. A sample that has not finished decoding
 * is skipped rather than queued, so the first tap after opening the board stays silent instead of
 * playing late. Sounds with several samples (the explosions) are rotated so a series of captures
 * does not replay the same file.
 */
internal class SoundPoolBackend(context: Context) : ChessSoundBackend {
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(MAX_STREAMS)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val sampleIds = HashMap<ChessSound, IntArray>(ChessSound.entries.size)
    private val soundBySampleId = HashMap<Int, ChessSound>(ChessSound.entries.size)
    private val loaded = HashMap<Int, Boolean>(ChessSound.entries.size)
    private val variationCursor = IntArray(ChessSound.entries.size)

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            val sound = soundBySampleId[sampleId] ?: return@setOnLoadCompleteListener
            if (status == 0) {
                loaded[sampleId] = true
            } else {
                Log.w(TAG, "Could not load sample $sampleId for ${sound.name.lowercase()} (status $status)")
            }
        }
        ChessSound.entries.forEach { sound ->
            val ids = sound.resourceIds
                .map { pool.load(context, it, 1) }
                .filter { it != 0 }
                .toIntArray()
            if (ids.isNotEmpty()) {
                sampleIds[sound] = ids
                ids.forEach { soundBySampleId[it] = sound }
            }
        }
    }

    override fun play(sound: ChessSound, volume: Float) {
        val ids = sampleIds[sound] ?: return
        val index = SoundVariationPicker.pick(
            cursor = variationCursor[sound.ordinal],
            count = ids.size,
            isReady = { loaded[ids[it]] == true },
        ) ?: return
        variationCursor[sound.ordinal] = SoundVariationPicker.advance(index, ids.size)
        pool.play(ids[index], volume, volume, 1, 0, 1f)
    }

    override fun pause() {
        pool.autoPause()
    }

    override fun resume() {
        pool.autoResume()
    }

    override fun release() {
        pool.setOnLoadCompleteListener(null)
        pool.release()
    }

    private companion object {
        const val TAG = "LokeachessSound"
        const val MAX_STREAMS = 3
    }
}
