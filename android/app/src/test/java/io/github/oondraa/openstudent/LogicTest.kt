package io.github.oondraa.openstudent

import io.github.oondraa.openstudent.data.Day
import io.github.oondraa.openstudent.data.Lesson
import io.github.oondraa.openstudent.data.Periods
import io.github.oondraa.openstudent.data.TestItem
import io.github.oondraa.openstudent.data.TimeSpan
import io.github.oondraa.openstudent.data.periodNumber
import io.github.oondraa.openstudent.timetable.Item
import io.github.oondraa.openstudent.timetable.dayItems
import io.github.oondraa.openstudent.timetable.periodOf
import io.github.oondraa.openstudent.watch.compareTimetable
import io.github.oondraa.openstudent.watch.newTests
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    private fun l(start: String, end: String, subject: String, cancelled: Boolean = false, room: String = "21") =
        Lesson(start = start, end = end, subject = subject, room = room, cancelled = cancelled)

    @Test
    fun lunchTakesHalfAnHourOfTheGapAndTheRestIsFree() {
        val day = Day(
            "2026-12-01",
            lessons = listOf(l("8:00", "8:45", "M"), l("11:50", "12:35", "ČJ"), l("14:35", "15:20", "TV")),
            lunch = TimeSpan("12:35", "14:00"),
        )
        val items = dayItems(day)
        assertTrue(items.any { it is Item.Lunch && it.start == "12:35" && it.end == "13:05" })
        assertTrue(items.any { it is Item.Free && it.start == "13:05" && it.end == "14:35" })
    }

    @Test
    fun cancelledLessonFoldsIntoItsReplacement() {
        val day = Day("2026-12-01", lessons = listOf(l("8:00", "8:45", "M", cancelled = true), l("8:00", "8:45", "F")))
        val items = dayItems(day).filterIsInstance<Item.LessonItem>()
        assertEquals(1, items.size)
        assertEquals("M", items[0].was.single().subject)
    }

    @Test
    fun periodsCountFromZeroWithAnEarlyLesson() {
        Periods.set(listOf(listOf("7:10", "7:55"), listOf("8:00", "8:45"), listOf("8:55", "9:40")))
        assertEquals(0, periodNumber(0))
        assertEquals("1–2", periodOf("8:00", "9:40"))
        Periods.set(listOf(listOf("8:00", "8:45"), listOf("8:55", "9:40")))
        assertEquals("1", periodOf("8:00", "8:45"))
    }

    @Test
    fun timetableChangeIsFoundOnlyOnDaysSeenBefore() {
        val before = listOf(Day("2026-12-02", lessons = listOf(l("8:00", "8:45", "M"))))
        val (seen, first) = compareTimetable(null, before, "2026-12-01")
        assertTrue(first.isEmpty())
        val after = listOf(
            Day("2026-12-02", lessons = listOf(l("8:00", "8:45", "M", room = "35"))),
            Day("2026-12-03", lessons = listOf(l("8:00", "8:45", "ČJ"))),
        )
        val (_, changes) = compareTimetable(seen, after, "2026-12-01")
        assertEquals(listOf("2026-12-02"), changes.map { it.date })
    }

    @Test
    fun newTestsSkipTheFirstCheckAndOwnOnes() {
        fun t(id: Long, mine: Boolean = false) = TestItem(id, "2026-12-03", "8:00", "M", mine = mine)
        val (ids, none) = newTests(null, listOf(t(1)))
        assertTrue(none.isEmpty())
        val (_, added) = newTests(ids, listOf(t(1), t(2), t(3, mine = true)))
        assertEquals(listOf(2L), added.map { it.id })
    }
}
