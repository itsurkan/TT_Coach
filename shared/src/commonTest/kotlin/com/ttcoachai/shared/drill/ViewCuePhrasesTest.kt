package com.ttcoachai.shared.drill

import com.ttcoachai.shared.analysis.CameraView
import com.ttcoachai.shared.drill.MessageTemplates.TemplateKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class ViewCuePhrasesTest {

    private val styles = listOf("preset-playful", "preset-efficient", "preset-strict")

    @Test fun everyViewCueHasAPhraseInEveryAllowedDirection() {
        for (view in CameraView.entries) {
            for ((key, rule) in ViewCuePolicy.samePlaceRules(view)) {
                for (direction in rule.directions) {
                    for (lang in FeedbackLang.entries) {
                        assertNotNull(
                            CoreMessageTemplates.TEMPLATES.templates[TemplateKey(key, direction, lang)],
                            "template $key $direction $lang"
                        )
                        val cue = FeedbackCue(key, direction, 0.0, 1.0, MetricPrecision.QUALITATIVE)
                        for (style in styles) {
                            assertNotNull(VoicePresetCatalog.phraseFor(style, lang, cue), "$style $key $direction $lang")
                        }
                    }
                }
            }
        }
    }

    @Test fun handHeightPhrasesAreTheSameInEveryPreset() {
        val expected = mapOf(
            (DrillMetrics.METRIC_FINISH_HEIGHT to FeedbackLang.EN) to "Finish with your hand higher",
            (DrillMetrics.METRIC_FINISH_HEIGHT to FeedbackLang.UA) to "Завершуй рукою вище",
            (DrillMetrics.METRIC_START_HEIGHT to FeedbackLang.EN) to "Drop your hand lower before the stroke",
            (DrillMetrics.METRIC_START_HEIGHT to FeedbackLang.UA) to "Опускай руку нижче перед ударом"
        )
        for ((keyLang, phrase) in expected) {
            val (key, lang) = keyLang
            for (direction in CueDirection.entries) {
                val cue = FeedbackCue(key, direction, 0.0, 1.0, MetricPrecision.QUALITATIVE)
                assertEquals(phrase, FeedbackMessageCatalog.format(cue, lang))
                for (style in styles) assertEquals(phrase, VoicePresetCatalog.phraseFor(style, lang, cue))
            }
        }
    }
}
