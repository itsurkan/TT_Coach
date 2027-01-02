package com.ttcoachai.util

import com.ttcoachai.shared.drill.LessonVideo
import com.ttcoachai.shared.drill.LessonVideos
import com.ttcoachai.shared.drill.MovementProfile

/**
 * The lessons a drill was made from. Keyed by `baseTemplate`, which clones keep, so no Room column is needed
 * (a schema change would wipe the local database); `drillType` only when there is no template.
 * The low-stance topspin lesson is shown only for the whole-stroke profile: old clones of the former General
 * drill keep the `general` profile and other numbers, which do not come from this lesson.
 * The big-swing topspin drill is not made from lessons, so it has none.
 */
object DrillLessonVideos {
    fun forDrill(baseTemplate: String?, drillType: String?, movementProfile: String?): List<LessonVideo> =
        when (baseTemplate?.takeIf { it.isNotEmpty() } ?: drillType) {
            SeededDrillsPolicy.SEED_GENERAL_ID ->
                if (movementProfile == MovementProfile.WHOLE_STROKE) LessonVideos.FOREHAND_TOPSPIN_LOW_STANCE else emptyList()
            SeededDrillsPolicy.SEED_TOPSPIN_SHORT_SWING_ID -> LessonVideos.FOREHAND_TOPSPIN_SHORT_SWING
            SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID -> LessonVideos.FOREHAND_DRIVE_LOW_ARM
            SeededDrillsPolicy.SEED_DRIVE_HIGH_ARM_ID -> LessonVideos.FOREHAND_DRIVE_HIGH_ARM
            else -> emptyList()
        }
}
