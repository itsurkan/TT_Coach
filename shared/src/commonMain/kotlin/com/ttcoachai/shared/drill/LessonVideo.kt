package com.ttcoachai.shared.drill

/**
 * A public lesson a built-in drill's bands were measured on. Only the link is kept: no video is stored or
 * embedded. [author] and [title] are as on YouTube, not translated.
 */
data class LessonVideo(val youtubeId: String, val startSeconds: Int, val author: String, val title: String) {
    val url: String
        get() = "https://www.youtube.com/watch?v=$youtubeId" + if (startSeconds > 0) "&t=${startSeconds}s" else ""
}

/** The lessons behind [ShippedBaselines]' drive sets; change them together. */
object LessonVideos {
    /** [ShippedBaselines.FOREHAND_DRIVE_LOW_ARM_BANDS]. */
    val FOREHAND_DRIVE_LOW_ARM: List<LessonVideo> = listOf(
        LessonVideo("GLDK9kKicGc", 114, "공자탁구", "#1 포핸드롱 강좌 / FOREHAND STROKE"),
        LessonVideo("EmYKJLEgSxE", 103, "Bojan Besinger", "Vorhand Konter Technik im Tischtennis"),
    )

    /** [ShippedBaselines.FOREHAND_DRIVE_HIGH_ARM_BANDS]. */
    val FOREHAND_DRIVE_HIGH_ARM: List<LessonVideo> = listOf(
        LessonVideo("lLsepKnpWOE", 0, "Артём Уточкин", "4 ОШИБКИ ЛЮБИТЕЛЕЙ при НАКАТЕ СПРАВА в НАСТОЛЬНОМ ТЕННИСЕ"),
    )
}
