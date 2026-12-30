package com.ttcoachai.util

import com.ttcoachai.shared.drill.LessonVideos
import com.ttcoachai.ui.EditorMode
import com.ttcoachai.ui.baseTemplateForSave
import org.junit.Assert.assertEquals
import org.junit.Test

class DrillLessonVideosTest {

    private val low = SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID
    private val high = SeededDrillsPolicy.SEED_DRIVE_HIGH_ARM_ID

    @Test
    fun driveDrillsShowTheirOwnLessons() {
        assertEquals(LessonVideos.FOREHAND_DRIVE_LOW_ARM, DrillLessonVideos.forDrill(low, low))
        assertEquals(LessonVideos.FOREHAND_DRIVE_HIGH_ARM, DrillLessonVideos.forDrill(high, high))
    }

    @Test
    fun drillTypeIsUsedOnlyWithoutABaseTemplate() {
        assertEquals(LessonVideos.FOREHAND_DRIVE_LOW_ARM, DrillLessonVideos.forDrill(null, low))
        assertEquals(LessonVideos.FOREHAND_DRIVE_HIGH_ARM, DrillLessonVideos.forDrill("", high))
        assertEquals(emptyList<Any>(), DrillLessonVideos.forDrill("custom_1", low))
    }

    @Test
    fun drillsWithoutLessonsShowNothing() {
        for (id in listOf(SeededDrillsPolicy.SEED_GENERAL_ID, "custom_1700000000", "forehand_drive", null)) {
            assertEquals(emptyList<Any>(), DrillLessonVideos.forDrill(id, id))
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
            assertEquals(LessonVideos.FOREHAND_DRIVE_LOW_ARM, DrillLessonVideos.forDrill(template, "custom_3"))
        }
    }

    @Test
    fun aNewDrillIsItsOwnTemplate() {
        assertEquals("custom_4", baseTemplateForSave(EditorMode.NEW, "custom_4", "", null))
        assertEquals("custom_5", baseTemplateForSave(EditorMode.CLONE, "custom_5", "", null))
        assertEquals("custom_6", baseTemplateForSave(EditorMode.EDIT, "custom_6", "", null))
    }
}
