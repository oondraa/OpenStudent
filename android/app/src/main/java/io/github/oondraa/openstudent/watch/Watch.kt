package io.github.oondraa.openstudent.watch

import io.github.oondraa.openstudent.data.Day
import io.github.oondraa.openstudent.data.Lesson
import io.github.oondraa.openstudent.data.TEST_KINDS
import io.github.oondraa.openstudent.data.TestItem
import io.github.oondraa.openstudent.data.minutes
import java.time.LocalDate

// What changed since the last check, on the phone itself (like OpenSISAKHK's src/shared/watch.ts): the timetable of the
// class and the tests classmates added. Everything stays on the student's own phone.

/** Personal timetable as last seen: date → lesson start → what was in that slot. */
typealias SeenTimetable = Map<String, Map<String, String>>

/** `lesson`: the lesson now in that slot, or null when it was cancelled. */
data class TimetableChange(val date: String, val start: String, val lesson: Lesson?)

/**
 * Compares the personal timetable (from `today` on) with the last check. Only days that were already seen are
 * compared: a week that just came into view has nothing to differ from.
 */
fun compareTimetable(seen: SeenTimetable?, days: List<Day>, today: String): Pair<SeenTimetable, List<TimetableChange>> {
    val next = mutableMapOf<String, Map<String, String>>()
    val changes = mutableListOf<TimetableChange>()
    for (d in days) {
        if (d.date < today) continue
        // The "changed" flag is left out: a school can drop it again the next day without anything changing.
        // A cancelled lesson stays in the day struck out: its slot is reported as cancelled, as if it were gone.
        val lessons = d.lessons.filter { !it.cancelled }
        val slots = lessons.associate { it.start to listOf(it.subject, it.room, it.teacher, it.group).joinToString("|") }
        next[d.date] = slots
        val before = seen?.get(d.date) ?: continue
        for (l in lessons) if (before[l.start] != slots[l.start]) changes += TimetableChange(d.date, l.start, l)
        for (start in before.keys) if (start !in slots) changes += TimetableChange(d.date, start, null)
    }
    return next to changes
}

private val DAYS = listOf("Po", "Út", "St", "Čt", "Pá", "So", "Ne")
private fun day(iso: String) = LocalDate.parse(iso).let { "${DAYS[it.dayOfWeek.value - 1]} ${it.dayOfMonth}. ${it.monthValue}." }

data class Message(val title: String, val body: String)

fun timetableMessage(changes: List<TimetableChange>, today: String): Message {
    fun item(c: TimetableChange) =
        if (c.lesson != null) "${c.start} ${listOf(c.lesson.subject, c.lesson.room, c.lesson.teacher).filter { it.isNotEmpty() }.joinToString(" · ")}" else "${c.start} odpadá"
    val lines = changes.groupBy { it.date }.toSortedMap().map { (date, cs) ->
        "${if (date == today) "Dnes" else day(date)}: ${cs.sortedBy { minutes(it.start) }.joinToString(", ") { item(it) }}"
    }
    return Message("Změna rozvrhu", lines.joinToString("\n"))
}

/** Tests added since the last check by classmates (not the student's own). The first check only remembers. */
fun newTests(seen: Set<Long>?, tests: List<TestItem>): Pair<Set<Long>, List<TestItem>> {
    val ids = tests.map { it.id }.toSet()
    if (seen == null) return ids to emptyList()
    return ids to tests.filter { it.id !in seen && !it.mine && !it.hidden }
}

fun testsMessage(tests: List<TestItem>, today: String): Message {
    fun line(t: TestItem) = "${if (t.date == today) "Dnes" else day(t.date)}: ${TEST_KINDS[t.kind] ?: t.kind} ${t.subject}${if (t.note.isNotEmpty()) " · ${t.note}" else ""}"
    return Message(if (tests.size == 1) "Nový test" else "Nové testy (${tests.size})", tests.sortedBy { it.date }.take(6).joinToString("\n") { line(it) })
}
