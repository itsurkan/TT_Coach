package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.BaselineRule
import com.ttcoachai.shared.drill.movements.ForehandDriveGeneral

/**
 * Where the stance metrics (`knee_bend`, `torso_lean`) are sampled.
 *
 * [WINDUP]: playing-side knee and torso at the wind-up key frame (default).
 * [WHOLE_STROKE]: median over the whole stroke, knee on the FRONT leg (opposite the playing hand).
 * At wind-up the body is rotated, so the back knee points at the camera and looks straight in 2D
 * even in a deep squat.
 */
enum class PostureSampling { WINDUP, WHOLE_STROKE }

/** Per-drill pipeline settings selected by the drill's movement-profile key. */
data class MovementProfile(
    val hipTravelMaxTorso: Float,
    val postureSampling: PostureSampling
) {
    /**
     * Baseline rules that are comparable under this profile. Personal baselines hold wind-up-sampled
     * stats for the stance keys, so under [PostureSampling.WHOLE_STROKE] those rules are dropped.
     */
    fun compatibleBaselineRules(rules: List<BaselineRule>): List<BaselineRule> = when (postureSampling) {
        PostureSampling.WINDUP -> rules
        PostureSampling.WHOLE_STROKE -> rules.filterNot {
            it.metricKey == DrillMetrics.METRIC_KNEE_BEND || it.metricKey == DrillMetrics.METRIC_TORSO_LEAN
        }
    }

    companion object {
        /**
         * Legacy key: user clones of the old General drill keep wind-up sampling and the widened hip tolerance.
         * The shipped default uses [ShippedBaselines.PROTOCOL_MOVEMENT_PROFILE].
         */
        const val GENERAL = "general"
        const val WHOLE_STROKE = "whole_stroke"

        fun forKey(key: String?): MovementProfile = when (key) {
            GENERAL -> MovementProfile(ForehandDriveGeneral.MOVEMENT_TOLERANT_HIP_TRAVEL, PostureSampling.WINDUP)
            /** Default tolerance: the widened one counted walking towards the camera as a stroke. */
            WHOLE_STROKE -> MovementProfile(LocomotionFilter.DEFAULT_MAX_TRAVEL_TORSO, PostureSampling.WHOLE_STROKE)
            else -> MovementProfile(LocomotionFilter.DEFAULT_MAX_TRAVEL_TORSO, PostureSampling.WINDUP)
        }
    }
}
