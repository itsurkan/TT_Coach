package com.ttcoachai.shared.drill

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedbackCadencePolicyTest {

    private val elbowHigh = FeedbackCue(
        DrillMetrics.METRIC_ELBOW_ANGLE, CueDirection.TOO_HIGH, 15.0, 3.0, MetricPrecision.PRECISE_DEGREES
    )
    private val kneeLow = FeedbackCue(
        DrillMetrics.METRIC_KNEE_BEND, CueDirection.TOO_LOW, -10.0, 2.0, MetricPrecision.PRECISE_DEGREES
    )

    @Test
    fun firstCueIsEmittedImmediately() {
        val policy = FeedbackCadencePolicy()
        assertEquals(elbowHigh, policy.offer(nowMs = 0L, cues = listOf(kneeLow, elbowHigh)))
    }

    @Test
    fun secondCueWithinMinIntervalIsSuppressed() {
        val policy = FeedbackCadencePolicy(minIntervalMs = 3000, maxIntervalMs = 5000)
        policy.offer(0L, listOf(elbowHigh))
        assertNull(policy.offer(2999L, listOf(kneeLow)))
        assertEquals(kneeLow, policy.offer(3000L, listOf(kneeLow)))
    }

    @Test
    fun emptyCuesEmitNothingAndDoNotResetTheClock() {
        val policy = FeedbackCadencePolicy()
        policy.offer(0L, listOf(elbowHigh))
        assertNull(policy.offer(4000L, emptyList()))
        assertEquals(kneeLow, policy.offer(4001L, listOf(kneeLow)), "empty offer must not consume the window")
    }

    @Test
    fun highestSeverityWins() {
        val policy = FeedbackCadencePolicy()
        assertEquals(elbowHigh, policy.offer(0L, listOf(kneeLow, elbowHigh)))
    }

    @Test
    fun positiveOnlyAfterMaxInterval() {
        val policy = FeedbackCadencePolicy(minIntervalMs = 3000, maxIntervalMs = 5000)
        policy.offer(0L, listOf(elbowHigh))
        assertFalse(policy.offerPositive(4000L), "positive must wait the full maxInterval")
        assertTrue(policy.offerPositive(5000L))
        assertFalse(policy.offerPositive(5001L), "positive consumes the window too")
    }

    @Test
    fun positiveAllowedImmediatelyWhenNothingSpokenYet() {
        assertTrue(FeedbackCadencePolicy().offerPositive(0L))
    }

    @Test
    fun resetClearsTheClock() {
        val policy = FeedbackCadencePolicy()
        policy.offer(0L, listOf(elbowHigh))
        policy.reset()
        assertEquals(kneeLow, policy.offer(1L, listOf(kneeLow)))
    }

    // ---- EVERY_STROKE mode: offerEveryStroke ----

    @Test
    fun everyStrokeCueReturnedWithVoiceFalseWhenBusy() {
        val policy = FeedbackCadencePolicy(modeProvider = { CadenceMode.EVERY_STROKE }, isVoiceBusy = { true })
        val result = policy.offerEveryStroke(listOf(kneeLow, elbowHigh))
        assertEquals(elbowHigh to false, result)
    }

    @Test
    fun everyStrokeCueReturnedWithVoiceTrueWhenFree() {
        val policy = FeedbackCadencePolicy(modeProvider = { CadenceMode.EVERY_STROKE }, isVoiceBusy = { false })
        val result = policy.offerEveryStroke(listOf(kneeLow, elbowHigh))
        assertEquals(elbowHigh to true, result)
    }

    @Test
    fun everyStrokeTwoConsecutiveFreeCallsBothSpeakNoIntervalSuppression() {
        val policy = FeedbackCadencePolicy(modeProvider = { CadenceMode.EVERY_STROKE }, isVoiceBusy = { false })
        val first = policy.offerEveryStroke(listOf(elbowHigh))
        val second = policy.offerEveryStroke(listOf(kneeLow))
        assertEquals(elbowHigh to true, first)
        assertEquals(kneeLow to true, second, "EVERY_STROKE must never throttle back-to-back calls")
    }

    @Test
    fun everyStrokeEmptyCuesReturnsNull() {
        val policy = FeedbackCadencePolicy(modeProvider = { CadenceMode.EVERY_STROKE }, isVoiceBusy = { false })
        assertNull(policy.offerEveryStroke(emptyList()))
    }

    // ---- EVERY_STROKE mode: offerPositiveEveryStroke ----

    @Test
    fun everyStrokePositiveFalseWhenBusy() {
        val policy = FeedbackCadencePolicy(modeProvider = { CadenceMode.EVERY_STROKE }, isVoiceBusy = { true })
        assertFalse(policy.offerPositiveEveryStroke())
    }

    @Test
    fun everyStrokePositiveTrueWhenFree() {
        val policy = FeedbackCadencePolicy(modeProvider = { CadenceMode.EVERY_STROKE }, isVoiceBusy = { false })
        assertTrue(policy.offerPositiveEveryStroke())
    }

    // ---- INTERVAL mode is unaffected by the new constructor param ----

    @Test
    fun intervalModeIsTheDefaultAndOfferBehaviorIsUnchanged() {
        val policy = FeedbackCadencePolicy()
        assertEquals(CadenceMode.INTERVAL, policy.mode)
        assertEquals(elbowHigh, policy.offer(nowMs = 0L, cues = listOf(kneeLow, elbowHigh)))
    }

    @Test
    fun modeIsReadLiveNeverCapturedAtConstruction() {
        // Mirrors the pause-menu scenario: the user flips the Annoying segment mid-drill,
        // and the SAME policy instance must observe the new mode on its very next read —
        // it must never have latched the mode from the constructor call.
        var currentMode = CadenceMode.INTERVAL
        val policy = FeedbackCadencePolicy(modeProvider = { currentMode })
        assertEquals(CadenceMode.INTERVAL, policy.mode)
        currentMode = CadenceMode.EVERY_STROKE
        assertEquals(CadenceMode.EVERY_STROKE, policy.mode)
    }
}
