package com.ttcoachai.pose

import android.content.Context
import android.speech.tts.TextToSpeech
import com.ttcoachai.shared.drill.FeedbackLang
import com.ttcoachai.shared.drill.SpokenFeedback

/**
 * Thin Android TextToSpeech wrapper for spoken drill feedback.
 *
 * On-screen text ([onScreen]) is the guaranteed channel — always invoked on [speak].
 * TTS is a best-effort secondary channel: only spoken when the engine initialized
 * successfully, the resolved locale is available, and the controller is not muted.
 *
 * Locale resolution delegates entirely to [DrillTtsLocale] (D1); this class does not
 * reimplement language→Locale mapping. Cadence throttling is the caller's
 * responsibility (upstream `FeedbackCadencePolicy`) — this class never re-throttles.
 */
class DrillTtsController(
    private val context: Context,
    private val lang: FeedbackLang,
    private val onScreen: (String) -> Unit,
) {
    private var tts: TextToSpeech? = null
    @Volatile private var speechAvailable: Boolean = false
    private var muted: Boolean = false
    private var utteranceCounter: Long = 0
    @Volatile private var ttsSpeaking: Boolean = false

    /** Creates the TextToSpeech engine and resolves the locale via [DrillTtsLocale]. Never throws. */
    fun init() {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts
                if (engine != null) {
                    val locale = DrillTtsLocale.resolve(lang) { candidate ->
                        val availability = engine.isLanguageAvailable(candidate)
                        availability >= TextToSpeech.LANG_AVAILABLE
                    }
                    if (locale != null) {
                        engine.language = locale
                        speechAvailable = true
                        engine.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) { ttsSpeaking = true }
                            override fun onDone(utteranceId: String?) { ttsSpeaking = false }
                            override fun onError(utteranceId: String?) { ttsSpeaking = false }
                            override fun onStop(utteranceId: String?, interrupted: Boolean) { ttsSpeaking = false }
                        })
                    } else {
                        speechAvailable = false
                    }
                } else {
                    speechAvailable = false
                }
            } else {
                speechAvailable = false
            }
        }
    }

    /**
     * Delivers feedback. On-screen text is always shown first (guaranteed channel).
     * TTS is spoken only when available and not muted, using QUEUE_FLUSH so the
     * newest correction always wins.
     */
    fun speak(feedback: SpokenFeedback) {
        onScreen(feedback.message)

        if (!speechAvailable || muted) return
        val engine = tts ?: return
        utteranceCounter += 1
        val result = engine.speak(
            feedback.message,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "drill-feedback-$utteranceCounter"
        )
        // onStart() fires asynchronously, after speak() has already returned — a window where
        // isBusy() reads false and a second rep's speak() can barge in with QUEUE_FLUSH mid-word.
        // Set the flag optimistically on a successful call instead; onDone/onError/onStop already
        // clear it if the engine never actually starts speaking.
        if (result == TextToSpeech.SUCCESS) {
            ttsSpeaking = true
        }
    }

    /** Shows [feedback]'s on-screen text WITHOUT playing any audio — used when the caller has
     *  already decided (e.g. [com.ttcoachai.shared.drill.SpokenFeedback.voice] is false) that this
     *  item must not be spoken, but the text must still appear (spec: text/on-screen feedback is
     *  never gated by cadence or voice-busy state). */
    fun showOnly(feedback: SpokenFeedback) {
        onScreen(feedback.message)
    }

    /** Mutes/unmutes the TTS channel. On-screen text is unaffected. */
    fun setMuted(muted: Boolean) {
        this.muted = muted
    }

    /** True while TTS is mid-utterance. Read from the UI thread by callers building an
     *  EVERY_STROKE [com.ttcoachai.shared.drill.FeedbackCadencePolicy]'s `isVoiceBusy` lambda;
     *  the backing field is updated off-thread (TTS utterance-progress callbacks) hence
     *  @Volatile. */
    fun isBusy(): Boolean = ttsSpeaking

    /** Stops and releases the engine. Null-safe and idempotent. */
    fun shutdown() {
        tts?.stop()
        // onStop() also clears this, but an engine that never delivers onStop must not be able
        // to strand ttsSpeaking = true and permanently disable isBusy()'s throttle.
        ttsSpeaking = false
        tts?.shutdown()
        tts = null
        speechAvailable = false
    }
}
