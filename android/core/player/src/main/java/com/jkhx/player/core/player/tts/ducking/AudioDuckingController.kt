package com.jkhx.player.core.player.tts.ducking

import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.*

class AudioDuckingController(
    private val hasTarget: () -> Boolean,
    private val getVolume: () -> Float,
    private val setVolume: (Float) -> Unit
) {
    constructor(playerProvider: () -> ExoPlayer?) : this(
        hasTarget = { playerProvider() != null },
        getVolume = { playerProvider()?.volume ?: 1.0f },
        setVolume = { vol -> playerProvider()?.volume = vol }
    )

    private var duckJob: Job? = null
    private var isDucked: Boolean = false
    private var baseVolume: Float = 1.0f

    fun duck(targetVolume: Float = 0.35f, durationMs: Long = 140L, scope: CoroutineScope) {
        if (!hasTarget() || isDucked) return
        isDucked = true

        duckJob?.cancel()
        duckJob = scope.launch(Dispatchers.Main) {
            val startVol = getVolume()
            val steps = 7
            val stepDelay = durationMs / steps
            val diff = targetVolume - startVol
            for (i in 1..steps) {
                setVolume((startVol + diff * (i.toFloat() / steps)).coerceIn(0f, 1f))
                delay(stepDelay)
            }
            setVolume(targetVolume)
        }
    }

    fun restore(durationMs: Long = 200L, scope: CoroutineScope) {
        if (!hasTarget() || !isDucked) return
        isDucked = false

        duckJob?.cancel()
        duckJob = scope.launch(Dispatchers.Main) {
            val startVol = getVolume()
            val targetVol = baseVolume
            val steps = 8
            val stepDelay = durationMs / steps
            val diff = targetVol - startVol
            for (i in 1..steps) {
                setVolume((startVol + diff * (i.toFloat() / steps)).coerceIn(0f, 1f))
                delay(stepDelay)
            }
            setVolume(targetVol)
        }
    }

    fun setBaseVolume(vol: Float) {
        baseVolume = vol.coerceIn(0f, 1f)
        if (!isDucked && hasTarget()) {
            setVolume(baseVolume)
        }
    }

    fun reset() {
        duckJob?.cancel()
        isDucked = false
        if (hasTarget()) {
            setVolume(baseVolume)
        }
    }
}
