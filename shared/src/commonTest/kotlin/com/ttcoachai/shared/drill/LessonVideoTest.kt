package com.ttcoachai.shared.drill

import kotlin.test.Test
import kotlin.test.assertEquals

class LessonVideoTest {

    @Test
    fun urlCarriesTheStartSecondOnlyWhenItIsNotZero() {
        assertEquals("https://www.youtube.com/watch?v=abc&t=114s", LessonVideo("abc", 114, "a", "t").url)
        assertEquals("https://www.youtube.com/watch?v=abc", LessonVideo("abc", 0, "a", "t").url)
    }

    @Test
    fun eachDriveNormListsItsOwnLessons() {
        assertEquals(
            listOf(
                "https://www.youtube.com/watch?v=GLDK9kKicGc&t=114s",
                "https://www.youtube.com/watch?v=EmYKJLEgSxE&t=103s"
            ),
            LessonVideos.FOREHAND_DRIVE_LOW_ARM.map { it.url }
        )
        assertEquals(
            listOf("https://www.youtube.com/watch?v=lLsepKnpWOE"),
            LessonVideos.FOREHAND_DRIVE_HIGH_ARM.map { it.url }
        )
    }

    @Test
    fun theTopspinNormListsItsLessons() {
        assertEquals(
            listOf(
                "https://www.youtube.com/watch?v=rWLPIFzyVkE&t=110s",
                "https://www.youtube.com/watch?v=QIxLCvkzAUs&t=123s",
                "https://www.youtube.com/watch?v=_D0FurWO_l0&t=191s",
                "https://www.youtube.com/watch?v=-KqSH_FC6o8&t=162s"
            ),
            LessonVideos.FOREHAND_TOPSPIN.map { it.url }
        )
        assertEquals(
            listOf(
                "TT_TOLMACHEV" to "Держи локоть! Топ-спин справа. #tabletennis #настольныйтеннис #рекомендации",
                "Артём Уточкин" to "ТОП-СПИН СПРАВА в НАСТОЛЬНОМ ТЕННИСЕ (3 быстрых совета по технике топ-спина справа)",
                "LINK Channel" to "【卓球】フォア打ち・フォアハンドドライブ基礎の基礎！横山友一コーチのフォームを様々な角度から徹底解析！！",
                "卓球完全攻略 Meコーチ" to "【卓球ドライブ】初心者でも無理なく入る！フォアドライブ打ち方の基本を完全解説"
            ),
            LessonVideos.FOREHAND_TOPSPIN.map { it.author to it.title }
        )
    }

    @Test
    fun authorsAndTitlesAreThoseOfYouTube() {
        assertEquals(
            listOf(
                "공자탁구" to "#1 포핸드롱 강좌 / FOREHAND STROKE",
                "Bojan Besinger" to "Vorhand Konter Technik im Tischtennis",
                "Артём Уточкин" to "4 ОШИБКИ ЛЮБИТЕЛЕЙ при НАКАТЕ СПРАВА в НАСТОЛЬНОМ ТЕННИСЕ"
            ),
            (LessonVideos.FOREHAND_DRIVE_LOW_ARM + LessonVideos.FOREHAND_DRIVE_HIGH_ARM).map { it.author to it.title }
        )
    }
}
