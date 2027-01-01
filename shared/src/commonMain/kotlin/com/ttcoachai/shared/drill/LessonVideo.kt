package com.ttcoachai.shared.drill

/**
 * A public lesson a built-in drill's bands were measured on. Only the link is kept: no video is stored or
 * embedded. [author] and [title] are as on YouTube, not translated.
 */
data class LessonVideo(val youtubeId: String, val startSeconds: Int, val author: String, val title: String) {
    val url: String
        get() = "https://www.youtube.com/watch?v=$youtubeId" + if (startSeconds > 0) "&t=${startSeconds}s" else ""
}

/** The lessons behind [ShippedBaselines]' topspin and drive sets; change them together. */
object LessonVideos {
    /**
     * [ShippedBaselines.FOREHAND_TOPSPIN_BANDS]. The norm's fifth source, `gww_YdavlUI`, is not linked: it looks
     * like a copy of another coach's lesson on a third-party channel.
     */
    val FOREHAND_TOPSPIN: List<LessonVideo> = listOf(
        LessonVideo("rWLPIFzyVkE", 110, "TT_TOLMACHEV", "Держи локоть! Топ-спин справа. #tabletennis #настольныйтеннис #рекомендации"),
        LessonVideo("QIxLCvkzAUs", 123, "Артём Уточкин", "ТОП-СПИН СПРАВА в НАСТОЛЬНОМ ТЕННИСЕ (3 быстрых совета по технике топ-спина справа)"),
        LessonVideo("_D0FurWO_l0", 191, "LINK Channel", "【卓球】フォア打ち・フォアハンドドライブ基礎の基礎！横山友一コーチのフォームを様々な角度から徹底解析！！"),
        LessonVideo("-KqSH_FC6o8", 162, "卓球完全攻略 Meコーチ", "【卓球ドライブ】初心者でも無理なく入る！フォアドライブ打ち方の基本を完全解説"),
    )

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
