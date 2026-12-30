package com.ttcoachai.util

import com.ttcoachai.shared.drill.LessonVideo
import com.ttcoachai.shared.drill.LessonVideos

/**
 * The lessons a drill was made from. Keyed by `baseTemplate`, which clones keep, so no Room column is needed
 * (a schema change would wipe the local database); `drillType` only when there is no template.
 */
object DrillLessonVideos {
    fun forDrill(baseTemplate: String?, drillType: String?): List<LessonVideo> =
        when (baseTemplate?.takeIf { it.isNotEmpty() } ?: drillType) {
            SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID -> LessonVideos.FOREHAND_DRIVE_LOW_ARM
            SeededDrillsPolicy.SEED_DRIVE_HIGH_ARM_ID -> LessonVideos.FOREHAND_DRIVE_HIGH_ARM
            else -> emptyList()
        }
}
