package com.ttcoachai.shared.drill

enum class CadenceMode { INTERVAL, EVERY_STROKE }

/**
 * 3–5 s feedback cadence (the product's definition of "real-time" — context doc §1).
 * At most one corrective cue per [minIntervalMs]; positive reinforcement only after
 * [maxIntervalMs] of silence so corrections always have priority for the voice channel.
 *
 * Stateful and single-session: create one per drill run, [reset] between runs.
 * Callers must supply monotonically increasing timestamps.
 *
 * EVERY_STROKE mode callers must not call `offer`/`offerPositive` — those consume
 * the INTERVAL clock.
 */
class FeedbackCadencePolicy(
    private val minIntervalMs: Long = 3000,
    private val maxIntervalMs: Long = 5000,
    private val modeProvider: () -> CadenceMode = { CadenceMode.INTERVAL },
    private val isVoiceBusy: () -> Boolean = { false }
) {

    init {
        require(minIntervalMs >= 0 && maxIntervalMs >= minIntervalMs) {
            "invalid cadence intervals: min=$minIntervalMs max=$maxIntervalMs"
        }
    }

    /** Read live on every call, never captured: the user can flip the cadence segment from the
     *  in-drill pause menu mid-session, exactly like the correction chips. */
    val mode: CadenceMode get() = modeProvider()

    private var lastEmittedMs: Long? = null

    /** Returns the cue to speak now (highest severity), or null if the window is closed. */
    fun offer(nowMs: Long, cues: List<FeedbackCue>): FeedbackCue? {
        val last = lastEmittedMs
        if (last != null && nowMs - last < minIntervalMs) return null
        val top = cues.maxByOrNull { it.severity } ?: return null
        lastEmittedMs = nowMs
        return top
    }

    /** True if a positive message may be spoken now; consumes the window if so. */
    fun offerPositive(nowMs: Long): Boolean {
        val last = lastEmittedMs
        if (last != null && nowMs - last < maxIntervalMs) return false
        lastEmittedMs = nowMs
        return true
    }

    fun reset() {
        lastEmittedMs = null
    }

    /** EVERY_STROKE only: highest-severity cue, paired with whether the voice channel is
     *  currently free. Never touches [minIntervalMs]/[maxIntervalMs] or any clock state —
     *  there is no window to consume in this mode. Returns null iff [cues] is empty. */
    fun offerEveryStroke(cues: List<FeedbackCue>): Pair<FeedbackCue, Boolean>? {
        val top = cues.maxByOrNull { it.severity } ?: return null
        return top to !isVoiceBusy()
    }

    /** EVERY_STROKE only: true iff the voice channel is free right now. No text-only praise —
     *  callers must skip praise entirely when this returns false (per spec: no "silent praise"). */
    fun offerPositiveEveryStroke(): Boolean = !isVoiceBusy()
}
