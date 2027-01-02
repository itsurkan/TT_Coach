package com.ttcoachai.util

import com.ttcoachai.shared.drill.LessonVideos
import com.ttcoachai.shared.drill.MovementProfile
import com.ttcoachai.ui.EditorMode
import com.ttcoachai.ui.baseTemplateForSave
import org.junit.Assert.assertEquals
import org.junit.Test

class DrillLessonVideosTest {

    private val low = SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID
    private val high = SeededDrillsPolicy.SEED_DRIVE_HIGH_ARM_ID

    private val general = SeededDrillsPolicy.SEED_GENERAL_ID
    private val whole = MovementProfile.WHOLE_STROKE

    @Test
    fun theTopspinDrillAndItsWholeStrokeClonesShowItsLessons() {
        assertEquals(LessonVideos.FOREHAND_TOPSPIN_LOW_STANCE, DrillLessonVideos.forDrill(general, general, whole))
        assertEquals(LessonVideos.FOREHAND_TOPSPIN_LOW_STANCE, DrillLessonVideos.forDrill(general, "custom_1", whole))
        assertEquals(LessonVideos.FOREHAND_TOPSPIN_LOW_STANCE, DrillLessonVideos.forDrill(null, general, whole))
    }

    /** Old clones of the former General drill keep the owner's numbers, so the lessons are not their source. */
    @Test
    fun generalProfileClonesOfTheTopspinDrillShowNothing() {
        for (profile in listOf(MovementProfile.GENERAL, null)) {
            assertEquals(emptyList<Any>(), DrillLessonVideos.forDrill(general, "custom_1", profile))
        }
    }

    @Test
    fun theShortSwingTopspinAndItsClonesShowItsLesson() {
        val id = SeededDrillsPolicy.SEED_TOPSPIN_SHORT_SWING_ID
        assertEquals(LessonVideos.FOREHAND_TOPSPIN_SHORT_SWING, DrillLessonVideos.forDrill(id, id, whole))
        assertEquals(LessonVideos.FOREHAND_TOPSPIN_SHORT_SWING, DrillLessonVideos.forDrill(id, "custom_1", whole))
    }

    @Test
    fun driveDrillsShowTheirOwnLessons() {
        assertEquals(LessonVideos.FOREHAND_DRIVE_LOW_ARM, DrillLessonVideos.forDrill(low, low, whole))
        assertEquals(LessonVideos.FOREHAND_DRIVE_HIGH_ARM, DrillLessonVideos.forDrill(high, high, whole))
    }

    @Test
    fun drillTypeIsUsedOnlyWithoutABaseTemplate() {
        assertEquals(LessonVideos.FOREHAND_DRIVE_LOW_ARM, DrillLessonVideos.forDrill(null, low, whole))
        assertEquals(LessonVideos.FOREHAND_DRIVE_HIGH_ARM, DrillLessonVideos.forDrill("", high, whole))
        assertEquals(emptyList<Any>(), DrillLessonVideos.forDrill("custom_1", low, whole))
    }

    @Test
    fun theBigSwingTopspinIsNotMadeFromLessons() {
        val id = SeededDrillsPolicy.SEED_TOPSPIN_BIG_SWING_ID
        assertEquals(emptyList<Any>(), DrillLessonVideos.forDrill(id, id, whole))
        assertEquals(emptyList<Any>(), DrillLessonVideos.forDrill(id, "custom_1", whole))
    }

    @Test
    fun drillsWithoutLessonsShowNothing() {
        for (id in listOf("custom_1700000000", "forehand_drive", null)) {
            assertEquals(emptyList<Any>(), DrillLessonVideos.forDrill(id, id, whole))
        }
    }

    /** EDIT keeps the row's template; a clone takes the source's, and so does a clone of that clone. */
    @Test
    fun editCloneAndEditedCloneKeepTheSameLessons() {
        val edited = baseTemplateForSave(EditorMode.EDIT, low, "", low)
        assertEquals(low, edited)
        val clone = baseTemplateForSave(EditorMode.CLONE, "custom_2", low, low)
        assertEquals(low, clone)
        val editedClone = baseTemplateForSave(EditorMode.EDIT, "custom_2", "", clone)
        val cloneOfClone = baseTemplateForSave(EditorMode.CLONE, "custom_3", editedClone, editedClone)
        for (template in listOf(edited, clone, editedClone, cloneOfClone)) {
            assertEquals(LessonVideos.FOREHAND_DRIVE_LOW_ARM, DrillLessonVideos.forDrill(template, "custom_3", whole))
        }
    }

    @Test
    fun aNewDrillIsItsOwnTemplate() {
        assertEquals("custom_4", baseTemplateForSave(EditorMode.NEW, "custom_4", "", null))
        assertEquals("custom_5", baseTemplateForSave(EditorMode.CLONE, "custom_5", "", null))
        assertEquals("custom_6", baseTemplateForSave(EditorMode.EDIT, "custom_6", "", null))
    }
}
