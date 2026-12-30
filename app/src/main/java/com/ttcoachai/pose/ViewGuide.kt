package com.ttcoachai.pose

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.drill.ThrottledPrompt
import com.ttcoachai.shared.drill.ViewStatus

/**
 * What to tell the player about the camera side: the mid-session banner and the spoken prompts.
 * Pure (no Android), driven by [LiveTrainingController]. Not thread-safe: call from one thread.
 */
internal class ViewGuide(
    /** False when the drill may cue nothing from this view (see [hasNoCues]). */
    private val drillHasCues: (CameraView) -> Boolean = { true }
) {
    sealed class Banner {
        /** No cues from [status]: BEHIND, UNCLEAR, or a front view the drill cues nothing from. */
        data class NoCues(val status: ViewStatus) : Banner()
        data class Learning(val collected: Int, val needed: Int) : Banner()
    }

    enum class Prompt { NO_CUES, LEARN, READY }

    /** Own-norm progress of one camera side. Each spoken line is said once per side. */
    private class Place {
        var collected = 0
        var needed = STROKES_TO_LEARN
        val learnt get() = collected >= needed
        var askedToLearn = false
        var readyPending = false
        var saidReady = false
    }

    private val places = mutableMapOf<CameraView, Place>()
    private val noCuesPrompt = ThrottledPrompt(NO_CUES_INTERVAL_MS)

    /** A stroke was used to learn the norm of [view]. A count below [needed] after completion
     *  means the norm is being learnt again. */
    fun onLearningRep(view: CameraView, collected: Int, needed: Int) {
        val place = places.getOrPut(view) { Place() }
        place.collected = collected
        place.needed = needed
        place.readyPending = place.learnt && !place.saidReady
    }

    fun banner(status: ViewStatus): Banner? {
        if (hasNoCues(status)) return Banner.NoCues(status)
        val view = learningViewOf(status) ?: return null
        val place = places[view]
        return when {
            place == null -> Banner.Learning(0, STROKES_TO_LEARN)
            place.learnt -> null
            else -> Banner.Learning(place.collected, place.needed)
        }
    }

    /**
     * The line to say now, or null. A returned prompt counts as said: while [voiceBusy] nothing is
     * returned or consumed, so the caller just asks again on a later frame.
     */
    fun nextPrompt(status: ViewStatus, trainingActive: Boolean, voiceBusy: Boolean, nowMs: Long): Prompt? {
        if (!trainingActive || !hasNoCues(status)) noCuesPrompt.reset()
        if (!trainingActive || voiceBusy) return null
        if (hasNoCues(status)) return if (noCuesPrompt.shouldFire(nowMs)) Prompt.NO_CUES else null

        val view = learningViewOf(status) ?: return null
        val place = places.getOrPut(view) { Place() }
        return when {
            place.readyPending -> {
                place.readyPending = false
                place.saidReady = true
                Prompt.READY
            }
            !place.learnt && !place.askedToLearn -> {
                place.askedToLearn = true
                Prompt.LEARN
            }
            else -> null
        }
    }

    /** True when the player must move the phone to hear anything. */
    fun hasNoCues(status: ViewStatus): Boolean =
        status == ViewStatus.BEHIND || status == ViewStatus.UNCLEAR ||
            frontViewOf(status)?.let { !drillHasCues(it) } == true

    /** The camera side of [status] if it is judged against the player's own norm. */
    private fun learningViewOf(status: ViewStatus): CameraView? =
        frontViewOf(status)?.takeIf(drillHasCues)

    private fun frontViewOf(status: ViewStatus): CameraView? = when (status) {
        ViewStatus.FRONT_45 -> CameraView.FRONT_45
        ViewStatus.FRONT -> CameraView.FRONT
        else -> null
    }

    private companion object {
        /** Shown before the first learning stroke reports the real count. */
        const val STROKES_TO_LEARN = 6
        const val NO_CUES_INTERVAL_MS = 8000L
    }
}
