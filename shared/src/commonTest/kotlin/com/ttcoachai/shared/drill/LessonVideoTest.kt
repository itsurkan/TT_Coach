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
