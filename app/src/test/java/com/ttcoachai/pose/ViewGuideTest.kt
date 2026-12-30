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

    @Test
    fun banner_behindAndUnclear_haveNoCues() {
        for (status in listOf(ViewStatus.BEHIND, ViewStatus.UNCLEAR)) {
            assertEquals(ViewGuide.Banner.NoCues(status), guide.banner(status))
        }
    }

    @Test
    fun banner_sideAndUnknown_isHidden() {
        assertNull(guide.banner(ViewStatus.SIDE))
        assertNull(guide.banner(ViewStatus.UNKNOWN))
    }

    @Test
    fun banner_frontViews_showProgressUntilLearnt() {
        assertEquals(ViewGuide.Banner.Learning(0, 6), guide.banner(ViewStatus.FRONT))
        guide.onLearningRep(CameraView.FRONT, 2, 6)
        assertEquals(ViewGuide.Banner.Learning(2, 6), guide.banner(ViewStatus.FRONT))
        // Each side learns its own norm.
        assertEquals(ViewGuide.Banner.Learning(0, 6), guide.banner(ViewStatus.FRONT_45))
        guide.onLearningRep(CameraView.FRONT, 6, 6)
        assertNull(guide.banner(ViewStatus.FRONT))
    }

    @Test
    fun banner_noCuesBeatsLearning() {
        guide.onLearningRep(CameraView.FRONT, 2, 6)
        assertEquals(ViewGuide.Banner.NoCues(ViewStatus.BEHIND), guide.banner(ViewStatus.BEHIND))
    }

    @Test
    fun noCuesPrompt_isThrottledToEightSeconds() {
        assertEquals(ViewGuide.Prompt.NO_CUES, prompt(ViewStatus.BEHIND, 0))
        assertNull(prompt(ViewStatus.BEHIND, 7999))
        assertEquals(ViewGuide.Prompt.NO_CUES, prompt(ViewStatus.UNCLEAR, 8000))
    }

    @Test
    fun noCuesPrompt_busyVoiceDoesNotConsumeTheThrottle() {
        assertNull(prompt(ViewStatus.BEHIND, 0, busy = true))
        assertEquals(ViewGuide.Prompt.NO_CUES, prompt(ViewStatus.BEHIND, 1))
    }

    @Test
    fun noCuesPrompt_resetsAfterAnotherViewOrPause() {
        prompt(ViewStatus.BEHIND, 0)
        prompt(ViewStatus.SIDE, 100)
        assertEquals(ViewGuide.Prompt.NO_CUES, prompt(ViewStatus.BEHIND, 200))
        prompt(ViewStatus.BEHIND, 300, active = false)
        assertEquals(ViewGuide.Prompt.NO_CUES, prompt(ViewStatus.BEHIND, 400))
    }

    @Test
    fun nothingIsSaidWhileNotTraining() {
        for (status in ViewStatus.values()) assertNull(prompt(status, active = false))
    }

    @Test
    fun learnPrompt_isRetriedUntilSaid_thenOnce() {
        assertNull(prompt(ViewStatus.FRONT, active = false))
        assertNull(prompt(ViewStatus.FRONT, busy = true))
        assertEquals(ViewGuide.Prompt.LEARN, prompt(ViewStatus.FRONT))
        assertNull(prompt(ViewStatus.FRONT, 60_000))
    }

    @Test
    fun readyPrompt_waitsForTheVoice_thenOnce() {
        prompt(ViewStatus.FRONT_45)
        guide.onLearningRep(CameraView.FRONT_45, 6, 6)
        assertNull(prompt(ViewStatus.FRONT_45, busy = true))
        assertEquals(ViewGuide.Prompt.READY, prompt(ViewStatus.FRONT_45))
        assertNull(prompt(ViewStatus.FRONT_45))
    }

    @Test
    fun readyPrompt_waitsWhileTheViewHasNoCues() {
        guide.onLearningRep(CameraView.FRONT, 6, 6)
        assertEquals(ViewGuide.Prompt.NO_CUES, prompt(ViewStatus.UNCLEAR))
        assertEquals(ViewGuide.Prompt.READY, prompt(ViewStatus.FRONT))
    }

    @Test
    fun learningAgain_showsProgress_butDoesNotRepeatReady() {
        guide.onLearningRep(CameraView.FRONT, 6, 6)
        prompt(ViewStatus.FRONT)
        guide.onLearningRep(CameraView.FRONT, 1, 6)
        assertEquals(ViewGuide.Banner.Learning(1, 6), guide.banner(ViewStatus.FRONT))
        guide.onLearningRep(CameraView.FRONT, 6, 6)
        assertNull(prompt(ViewStatus.FRONT))
    }

    @Test
    fun frontViewWithNothingToCue_saysSoInsteadOfLearning() {
        val silent = ViewGuide(drillHasCues = { false })
        for (status in listOf(ViewStatus.FRONT_45, ViewStatus.FRONT)) {
            assertEquals(ViewGuide.Banner.NoCues(status), silent.banner(status))
        }
        assertEquals(ViewGuide.Prompt.NO_CUES, silent.nextPrompt(ViewStatus.FRONT, true, false, 0))
        assertNull(silent.nextPrompt(ViewStatus.FRONT, true, false, 7999))
        assertEquals(ViewGuide.Prompt.NO_CUES, silent.nextPrompt(ViewStatus.FRONT, true, false, 8000))
        assertNull(silent.banner(ViewStatus.SIDE))
    }
}
