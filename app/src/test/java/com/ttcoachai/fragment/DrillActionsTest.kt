package com.ttcoachai.fragment

import com.ttcoachai.Exercise
import com.ttcoachai.shared.drill.MovementProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrillActionsTest {

    private fun ex(id: String) = Exercise(id = id, name = id, description = "", difficulty = "", duration = "")

    @Test
    fun builtIn_isNotCustom_cloneAndContinueOnly() {
        val e = ex("forehand_drive")
        assertFalse(DrillActions.isCustom(e))
        assertTrue(DrillActions.canClone(e))
        assertTrue(DrillActions.canContinue(e))
        assertFalse(DrillActions.canEdit(e))
        assertFalse(DrillActions.canRename(e))
        assertFalse(DrillActions.canDelete(e))
    }

    @Test
    fun custom_isCustom_allActionsAllowed() {
        val e = ex("custom_1720000000000")
        assertTrue(DrillActions.isCustom(e))
        assertTrue(DrillActions.canClone(e))
        assertTrue(DrillActions.canContinue(e))
        assertTrue(DrillActions.canEdit(e))
        assertTrue(DrillActions.canRename(e))
        assertTrue(DrillActions.canDelete(e))
    }

    @Test
    fun partition_identifiesRecentButKeepsItInList() {
        val all = listOf(ex("a"), ex("b"), ex("c"))
        val (recent, programs) = DrillActions.partition(all, "b")
        assertEquals("b", recent?.id)
        assertEquals(listOf("a", "b", "c"), programs.map { it.id })
    }

    @Test
    fun partition_nullRecentId_returnsNullRecentAndFullList() {
        val all = listOf(ex("a"), ex("b"))
        val (recent, programs) = DrillActions.partition(all, null)
        assertNull(recent)
        assertEquals(listOf("a", "b"), programs.map { it.id })
    }

    @Test
    fun partition_unknownRecentId_returnsNullRecentAndFullList() {
        val all = listOf(ex("a"), ex("b"))
        val (recent, programs) = DrillActions.partition(all, "zzz")
        assertNull(recent)
        assertEquals(listOf("a", "b"), programs.map { it.id })
    }

    @Test
    fun custom_notShared_canShareTrue_canUnshareFalse() {
        val e = ex("custom_1720000000000")
        assertTrue(DrillActions.canShareToCommunity(e, isShared = false))
        assertFalse(DrillActions.canUnshare(e, isShared = false))
    }

    @Test
    fun custom_shared_canShareFalse_canUnshareTrue() {
        val e = ex("custom_1720000000000")
        assertFalse(DrillActions.canShareToCommunity(e, isShared = true))
        assertTrue(DrillActions.canUnshare(e, isShared = true))
    }

    @Test
    fun builtIn_bothFalse_regardlessOfSharedState() {
        val e = ex("forehand_drive")
        assertFalse(DrillActions.canShareToCommunity(e, isShared = false))
        assertFalse(DrillActions.canUnshare(e, isShared = false))
        assertFalse(DrillActions.canShareToCommunity(e, isShared = true))
        assertFalse(DrillActions.canUnshare(e, isShared = true))
    }

    @Test
    fun wholeStrokeDrill_cannotBeShared_butCanStillBeUnshared() {
        val e = ex("custom_seed_forehand_general").copy(movementProfile = MovementProfile.WHOLE_STROKE)
        assertFalse(DrillActions.canShareToCommunity(e, isShared = false))
        assertTrue(DrillActions.canUnshare(e, isShared = true))
        assertTrue(DrillActions.canEdit(e))
        assertTrue(DrillActions.canClone(e))
    }

    @Test
    fun generalProfileDrill_canStillBeShared() {
        val e = ex("custom_seed_forehand_general").copy(movementProfile = MovementProfile.GENERAL)
        assertTrue(DrillActions.canShareToCommunity(e, isShared = false))
    }
}
