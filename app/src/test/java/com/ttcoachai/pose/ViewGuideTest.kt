package com.ttcoachai.pose

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.drill.ViewStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViewGuideTest {

    private val guide = ViewGuide()

    private fun prompt(
        status: ViewStatus,
        nowMs: Long = 0L,
        active: Boolean = true,
        busy: Boolean = false
    ) = guide.nextPrompt(status, active, busy, nowMs)

    private fun learning(view: CameraView, collected: Int) = guide.onLearningRep(view, collected, 6)

    private fun missedStroke(status: ViewStatus, nowMs: Long): ViewGuide.Prompt? {
        guide.onExcludedRep(status)
        return prompt(status, nowMs)
    }

    @Test
    fun banner_behind_hasNoCues() {
        assertEquals(ViewGuide.Banner.NoCues(ViewStatus.BEHIND), guide.banner(ViewStatus.BEHIND))
    }

    @Test
    fun banner_sideAndUnknown_isHidden() {
        assertNull(guide.banner(ViewStatus.SIDE))
        assertNull(guide.banner(ViewStatus.UNKNOWN))
    }

    @Test
    fun frontViewWithoutAStroke_showsAndSaysNothing() {
        for (status in listOf(ViewStatus.FRONT_45, ViewStatus.FRONT)) {
            assertNull(guide.banner(status))
            assertNull(prompt(status))
        }
    }

    @Test
    fun banner_frontViews_showProgressFromTheFirstStrokeUntilLearnt() {
        learning(CameraView.FRONT, 1)
        assertEquals(ViewGuide.Banner.Learning(1, 6), guide.banner(ViewStatus.FRONT))
        // Each side learns its own norm.
        assertNull(guide.banner(ViewStatus.FRONT_45))
        learning(CameraView.FRONT, 6)
        assertNull(guide.banner(ViewStatus.FRONT))
    }

    @Test
    fun banner_noCuesBeatsLearning() {
        learning(CameraView.FRONT, 2)
        assertEquals(ViewGuide.Banner.NoCues(ViewStatus.BEHIND), guide.banner(ViewStatus.BEHIND))
    }

    @Test
    fun noCuesPrompt_needsAStroke() {
        assertNull(prompt(ViewStatus.BEHIND, 0))
        assertNull(prompt(ViewStatus.BEHIND, 20_000))
        assertEquals(ViewGuide.Prompt.NO_CUES, missedStroke(ViewStatus.BEHIND, 20_100))
        assertNull(prompt(ViewStatus.BEHIND, 40_000))
    }

    @Test
    fun noCuesPrompt_isThrottledToEightSeconds_andDropsStrokesInBetween() {
        assertEquals(ViewGuide.Prompt.NO_CUES, missedStroke(ViewStatus.BEHIND, 0))
        assertNull(missedStroke(ViewStatus.BEHIND, 7999))
        assertNull(prompt(ViewStatus.BEHIND, 9000))
        assertEquals(ViewGuide.Prompt.NO_CUES, missedStroke(ViewStatus.BEHIND, 9100))
    }

    @Test
    fun noCuesPrompt_busyVoiceKeepsTheStroke() {
        guide.onExcludedRep(ViewStatus.BEHIND)
        assertNull(prompt(ViewStatus.BEHIND, 0, busy = true))
        assertEquals(ViewGuide.Prompt.NO_CUES, prompt(ViewStatus.BEHIND, 1))
    }

    @Test
    fun noCuesPrompt_forgetsTheStrokeAfterAnotherViewOrPause() {
        guide.onExcludedRep(ViewStatus.BEHIND)
        prompt(ViewStatus.SIDE, 100)
        assertNull(prompt(ViewStatus.BEHIND, 200))
        guide.onExcludedRep(ViewStatus.BEHIND)
        prompt(ViewStatus.BEHIND, 300, active = false)
        assertNull(prompt(ViewStatus.BEHIND, 400))
    }

    @Test
    fun excludedStrokeAtAUsableView_isNotSaidLater() {
        guide.onExcludedRep(ViewStatus.SIDE)
        assertNull(prompt(ViewStatus.BEHIND, 100))
    }

    @Test
    fun nothingIsSaidWhileNotTraining() {
        learning(CameraView.FRONT, 1)
        for (status in ViewStatus.values()) {
            guide.onExcludedRep(status)
            assertNull(prompt(status, active = false))
        }
    }

    @Test
    fun learnPrompt_comesWithTheFirstStroke_isRetriedUntilSaid_thenOnce() {
        assertNull(prompt(ViewStatus.FRONT))
        learning(CameraView.FRONT, 1)
        assertNull(prompt(ViewStatus.FRONT, busy = true))
        assertEquals(ViewGuide.Prompt.LEARN, prompt(ViewStatus.FRONT))
        learning(CameraView.FRONT, 2)
        assertNull(prompt(ViewStatus.FRONT, 60_000))
    }

    @Test
    fun readyPrompt_needsAJudgedStroke_thenOnce() {
        learning(CameraView.FRONT_45, 6)
        assertNull(prompt(ViewStatus.FRONT_45))
        guide.onJudgedRep(CameraView.FRONT_45)
        assertNull(prompt(ViewStatus.FRONT_45, busy = true))
        assertEquals(ViewGuide.Prompt.READY, prompt(ViewStatus.FRONT_45))
        guide.onJudgedRep(CameraView.FRONT_45)
        assertNull(prompt(ViewStatus.FRONT_45))
    }

    @Test
    fun droppedNorm_neverSaysReady() {
        learning(CameraView.FRONT, 1)
        prompt(ViewStatus.FRONT)
        learning(CameraView.FRONT, 6)
        assertNull(prompt(ViewStatus.FRONT))
        learning(CameraView.FRONT, 1)
        assertEquals(ViewGuide.Banner.Learning(1, 6), guide.banner(ViewStatus.FRONT))
        assertNull(prompt(ViewStatus.FRONT))
    }

    @Test
    fun judgedStrokeAtTheSide_saysNothing() {
        guide.onJudgedRep(CameraView.SIDE)
        assertNull(prompt(ViewStatus.SIDE))
    }

    @Test
    fun readyPrompt_waitsWhileTheViewHasNoCues() {
        learning(CameraView.FRONT, 6)
        guide.onJudgedRep(CameraView.FRONT)
        assertNull(prompt(ViewStatus.BEHIND))
        assertEquals(ViewGuide.Prompt.READY, prompt(ViewStatus.FRONT))
    }

    @Test
    fun frontViewWithNothingToCue_saysSoInsteadOfLearning() {
        val silent = ViewGuide(drillHasCues = { false })
        for (status in listOf(ViewStatus.FRONT_45, ViewStatus.FRONT)) {
            assertEquals(ViewGuide.Banner.NoCues(status), silent.banner(status))
        }
        assertNull(silent.nextPrompt(ViewStatus.FRONT, true, false, 0))
        silent.onExcludedRep(ViewStatus.FRONT)
        assertEquals(ViewGuide.Prompt.NO_DRILL_CUES, silent.nextPrompt(ViewStatus.FRONT, true, false, 100))
        assertNull(silent.banner(ViewStatus.SIDE))
    }

    private fun legsStroke(nowMs: Long, status: ViewStatus = ViewStatus.SIDE): ViewGuide.Prompt? {
        guide.onLegs(true)
        return prompt(status, nowMs)
    }

    @Test
    fun legs_bannerAndLineAfterTheStroke_clearWhenSeenAgain() {
        assertNull(prompt(ViewStatus.SIDE))
        guide.onLegs(true)
        assertEquals(ViewGuide.Banner.LegsNotSeen, guide.banner(ViewStatus.SIDE))
        assertEquals(ViewGuide.Banner.LegsNotSeen, guide.banner(ViewStatus.UNKNOWN))
        assertEquals(ViewGuide.Prompt.LEGS_NOT_SEEN, prompt(ViewStatus.SIDE))
        guide.onLegs(false)
        assertNull(guide.banner(ViewStatus.SIDE))
        assertNull(prompt(ViewStatus.SIDE, 60_000))
    }

    @Test
    fun legsLine_atMostEveryThirtySeconds_andOnlyAfterAStroke() {
        assertEquals(ViewGuide.Prompt.LEGS_NOT_SEEN, legsStroke(0))
        assertNull(legsStroke(29_999))
        assertNull(prompt(ViewStatus.SIDE, 45_000))
        assertEquals(ViewGuide.Prompt.LEGS_NOT_SEEN, legsStroke(45_100))
    }

    @Test
    fun legsLine_waitsForTheVoice_andIsDroppedByPause() {
        guide.onLegs(true)
        assertNull(prompt(ViewStatus.SIDE, 0, busy = true))
        assertEquals(ViewGuide.Prompt.LEGS_NOT_SEEN, prompt(ViewStatus.SIDE, 1))
        guide.onLegs(true)
        assertNull(prompt(ViewStatus.SIDE, 40_000, active = false))
        assertNull(prompt(ViewStatus.SIDE, 40_001))
    }

    @Test
    fun cameraSideHintsWinOverLegs() {
        guide.onExcludedRep(ViewStatus.BEHIND)
        guide.onLegs(true)
        assertEquals(ViewGuide.Banner.NoCues(ViewStatus.BEHIND), guide.banner(ViewStatus.BEHIND))
        assertEquals(ViewGuide.Prompt.NO_CUES, prompt(ViewStatus.BEHIND, 0))
        assertNull(prompt(ViewStatus.BEHIND, 1))
        learning(CameraView.FRONT, 1)
        guide.onLegs(true)
        assertEquals(ViewGuide.Banner.Learning(1, 6), guide.banner(ViewStatus.FRONT))
        assertEquals(ViewGuide.Prompt.LEARN, prompt(ViewStatus.FRONT, 2))
        assertNull(prompt(ViewStatus.FRONT, 3))
    }

    @Test
    fun legs_resetClearsEverything() {
        assertEquals(ViewGuide.Prompt.LEGS_NOT_SEEN, legsStroke(0))
        guide.resetLegs()
        assertNull(guide.banner(ViewStatus.SIDE))
        assertEquals(ViewGuide.Prompt.LEGS_NOT_SEEN, legsStroke(1))
    }
}
