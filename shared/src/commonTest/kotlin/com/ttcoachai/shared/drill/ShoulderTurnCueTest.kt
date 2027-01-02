package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.BaselineRule
import com.ttcoachai.shared.analysis.CameraView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** How a shoulder-turn value becomes (or does not become) a cue. */
class ShoulderTurnCueTest {

    private val key = DrillMetrics.METRIC_SHOULDER_TURN

    private fun cues(value: Double): List<FeedbackCue> {
        val band = mapOf(key to 40.0..Double.POSITIVE_INFINITY)
        return DrillFeedbackEngine.evaluateRep(
            mapOf(key to value),
            BandBaselineSynthesizer.fromBands(band),
            listOf(BaselineRule.RangeRule("turn", key, 40.0, Double.POSITIVE_INFINITY))
        )
    }

    @Test fun tooLittleTurnIsCuedQualitatively() {
        val cue = cues(20.0).single()
        assertEquals(CueDirection.TOO_LOW, cue.direction)
        assertEquals(MetricPrecision.QUALITATIVE, cue.precision)
    }

    @Test fun shortfallUnderFiveDegreesIsSilent() {
        assertTrue(cues(35.1).isEmpty())
        assertEquals(1, cues(34.9).size)
    }

    @Test fun moreTurnIsNeverCued() {
        assertTrue(!CueSidePolicy.allows(key, CueDirection.TOO_HIGH))
        assertTrue(cues(80.0).isEmpty())
    }

    @Test fun cueDoesNotFlagTheRep() {
        assertEquals(RepState.CLEAN, classify(true, cues(20.0)))
    }

    @Test fun otherViewsNeitherLearnNorCueIt() {
        for (view in CameraView.entries) assertTrue(key !in ViewCuePolicy.samePlaceRules(view), "$view")
        val norm = SamePlaceNorm()
        val usual = mapOf(key to 50.0, DrillMetrics.METRIC_FINISH_HEIGHT to 0.2)
        repeat(6) { norm.offer(CameraView.FRONT_45, 36f, usual) }
        val judged = norm.offer(CameraView.FRONT_45, 36f, usual + (key to 0.0)) as SamePlaceNorm.Result.Judged
        assertTrue(judged.cues.isEmpty())
    }

    @Test fun everyPresetSaysTheSamePhraseForBothDirections() {
        val expected = mapOf(
            ("preset-playful" to FeedbackLang.EN) to "turn your body a bit more on the backswing",
            ("preset-playful" to FeedbackLang.UA) to "трохи більше повертай корпус на замаху",
            ("preset-strict" to FeedbackLang.EN) to "turn your body more on the backswing",
            ("preset-strict" to FeedbackLang.UA) to "більше повертай корпус на замаху",
            ("preset-efficient" to FeedbackLang.EN) to "turn more on the backswing",
            ("preset-efficient" to FeedbackLang.UA) to "більше повороту на замаху",
        )
        for ((style, text) in expected) {
            val (styleId, lang) = style
            for (direction in CueDirection.entries) {
                val cue = FeedbackCue(key, direction, -10.0, 1.0, MetricPrecision.QUALITATIVE)
                assertEquals(text, VoicePresetCatalog.phraseFor(styleId, lang, cue), "$styleId/$lang/$direction")
            }
        }
    }
}
