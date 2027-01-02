package com.ttcoachai.pose

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.drill.ThrottledPrompt
import com.ttcoachai.shared.drill.ViewStatus

/**
 * What to tell the player about the camera (its side, legs out of the picture): the mid-session banner and the
 * spoken prompts.
 * Pure (no Android), driven by [LiveTrainingController]. Not thread-safe: call from one thread.
 */
internal class ViewGuide(
    /** False when the drill may cue nothing from this view (see [hasNoCues]). */
    private val drillHasCues: (CameraView) -> Boolean = { true }
) {
    sealed class Banner {
        /** No cues from [status]: BEHIND, or a front view the drill cues nothing from. */
        data class NoCues(val status: ViewStatus) : Banner()
        data class Learning(val collected: Int, val needed: Int) : Banner()
        object LegsNotSeen : Banner()
    }

    /** [NO_CUES]: the camera is behind. [NO_DRILL_CUES]: this drill cues nothing from the view. */
    enum class Prompt { NO_CUES, NO_DRILL_CUES, LEARN, READY, LEGS_NOT_SEEN }

    /** Own-norm progress of one camera side, known only once a stroke was hit from there (the
     *  first seconds often show a player still walking into position). Each spoken line is said
     *  once per side. */
    private class Place {
        var collected = 0
        var needed = 0
        val learnt get() = collected >= needed
        var askedToLearn = false
        var readyPending = false
        var saidReady = false
    }

    private val places = mutableMapOf<CameraView, Place>()
    private val noCuesPrompt = ThrottledPrompt(NO_CUES_INTERVAL_MS)

    /** A stroke was hit with no cues possible and the player has not been told yet. */
    private var noCuesStroke = false

    private var legsNotSeen = false
    private val legsPrompt = ThrottledPrompt(LEGS_INTERVAL_MS)

    /** A stroke was hit with the legs out of the picture and the line is still due for it. */
    private var legsStroke = false

    /** After every stroke: whether the legs the drill needs are out of the picture. */
    fun onLegs(notSeen: Boolean) {
        legsNotSeen = notSeen
        legsStroke = notSeen
    }

    fun resetLegs() {
        onLegs(false)
        legsPrompt.reset()
    }

    /** A stroke was used to learn the norm of [view]. A count below [needed] after completion
     *  means the norm is being learnt again. */
    fun onLearningRep(view: CameraView, collected: Int, needed: Int) {
        val place = places.getOrPut(view) { Place() }
        place.collected = collected
        place.needed = needed
        place.readyPending = false
    }

    /**
     * A stroke of [view] was compared with the own norm. Only this proves the norm was kept: after
     * the last learning stroke it can still be dropped as unsteady.
     */
    fun onJudgedRep(view: CameraView) {
        val place = places[view] ?: return
        if (!place.saidReady) place.readyPending = true
    }

    /** A stroke was hit but not judged, while the camera side is [status]. */
    fun onExcludedRep(status: ViewStatus) {
        if (hasNoCues(status)) noCuesStroke = true
    }

    fun banner(status: ViewStatus): Banner? {
        if (hasNoCues(status)) return Banner.NoCues(status)
        learningPlace(status)?.let { return Banner.Learning(it.collected, it.needed) }
        return if (legsNotSeen) Banner.LegsNotSeen else null
    }

    /** The norm still being learnt at [status], if any. */
    private fun learningPlace(status: ViewStatus): Place? =
        learningViewOf(status)?.let { places[it] }?.takeUnless { it.learnt }

    /**
     * The line to say now, or null. A returned prompt counts as said: while [voiceBusy] nothing is
     * returned or consumed, so the caller just asks again on a later frame.
     */
    fun nextPrompt(status: ViewStatus, trainingActive: Boolean, voiceBusy: Boolean, nowMs: Long): Prompt? {
        if (!trainingActive || !hasNoCues(status)) {
            noCuesPrompt.reset()
            noCuesStroke = false
        }
        if (!trainingActive) legsStroke = false
        if (!trainingActive || voiceBusy) return null
        val camera = nextCameraPrompt(status, nowMs)
        // Camera-side hints win; a stroke they cover does not bring the legs line later.
        if (camera != null || hasNoCues(status) || learningPlace(status) != null) {
            legsStroke = false
            return camera
        }
        if (!legsStroke) return null
        legsStroke = false
        return if (legsPrompt.shouldFire(nowMs)) Prompt.LEGS_NOT_SEEN else null
    }

    private fun nextCameraPrompt(status: ViewStatus, nowMs: Long): Prompt? {
        if (hasNoCues(status)) {
            if (!noCuesStroke) return null
            // A stroke inside the throttle interval is dropped, not saved for later: by then
            // the player may only be walking around.
            noCuesStroke = false
            if (!noCuesPrompt.shouldFire(nowMs)) return null
            return if (status == ViewStatus.BEHIND) Prompt.NO_CUES else Prompt.NO_DRILL_CUES
        }

        val place = learningViewOf(status)?.let { places[it] } ?: return null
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
        status == ViewStatus.BEHIND ||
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
        const val NO_CUES_INTERVAL_MS = 8000L
        const val LEGS_INTERVAL_MS = 30_000L
    }
}
