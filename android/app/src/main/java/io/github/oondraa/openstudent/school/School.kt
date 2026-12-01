package io.github.oondraa.openstudent.school

import androidx.compose.runtime.Composable
import io.github.oondraa.openstudent.data.Api
import io.github.oondraa.openstudent.data.Cache
import io.github.oondraa.openstudent.data.Cell
import io.github.oondraa.openstudent.data.Periods
import io.github.oondraa.openstudent.data.defaultSchoolDay
import io.github.oondraa.openstudent.data.minutes
import io.github.oondraa.openstudent.data.monday
import io.github.oondraa.openstudent.data.nextSchoolDay
import io.github.oondraa.openstudent.data.nowMinutes
import io.github.oondraa.openstudent.data.today
import io.github.oondraa.openstudent.data.weekdayIndex
import io.github.oondraa.openstudent.ui.Loaded
import io.github.oondraa.openstudent.ui.rememberCached
import kotlinx.serialization.builtins.ListSerializer
import java.text.Collator
import java.time.LocalDate
import java.util.Locale

// Port of src/web/Rooms.tsx (helpers), freeRooms.ts and whoTeaches.ts.

/** Cache key of a week's five school days (the whole school, from the server). */
fun roomsKey(d: LocalDate) = "rooms:${d.monday()}"

val WEEK_SER = ListSerializer(ListSerializer(Cell.serializer()))

/** The cached school week of `d`, if any (home tiles, start days). */
fun cachedSchoolWeek(d: LocalDate): List<List<Cell>>? = Cache.get(roomsKey(d), WEEK_SER)

/** The school timetable of `selected`'s whole week: the room list comes from all of it, and switching days is then instant. */
@Composable
fun rememberSchoolWeek(selected: LocalDate): Loaded<List<List<Cell>>> =
    rememberCached(roomsKey(selected), WEEK_SER) { Api.schoolWeek(selected.monday().toString()).also { Periods.set(it.periods) }.days }

fun lastPeriodOf(day: List<Cell>) = minOf(Periods.list.lastIndex, maxOf(5, day.maxOfOrNull { it.period } ?: 0))

/** Period to show first: the one on now (or next) today, otherwise the first one anybody has. */
fun autoPeriod(day: List<Cell>, live: Boolean, now: Int): Int {
    val first = day.minOfOrNull { it.period } ?: 1
    if (!live) return first
    val last = lastPeriodOf(day)
    val current = Periods.list.withIndex().indexOfFirst { (p, it) -> p <= last && now < minutes(it.second) }
    return if (current < 0) last else maxOf(first, current)
}

/** Today until its last period is over, then the next school day; decided from cache so it doesn't flip after a paint. */
fun schoolStartDay(): LocalDate {
    val t = today()
    val day = defaultSchoolDay()
    val week = cachedSchoolWeek(t)
    if (day != t || week == null) return day
    return if (nowMinutes() >= minutes(Periods.list[lastPeriodOf(week.getOrNull(t.weekdayIndex).orEmpty())].second)) nextSchoolDay(t) else t
}

private val collator: Collator = Collator.getInstance(Locale.forLanguageTag("cs"))

/** "B13" < "206" < "211", numbers by value like localeCompare(…, { numeric: true }). */
private val roomOrder = Comparator<String> { a, b ->
    val na = a.toIntOrNull()
    val nb = b.toIntOrNull()
    if (na != null && nb != null) na.compareTo(nb) else collator.compare(a, b)
}

/** Sports halls and the weight room: nobody goes there to sit and study. */
private val NOT_CLASSROOMS = setOf("T0", "P0")

/** Elective blocks (B06): the timetable names the block, not the rooms its groups are spread over. */
fun isBlock(c: Cell) = c.room.isEmpty() && Regex("^B\\d+$").matches(c.subject)

/** Every classroom the school timetable uses on any of these days. */
fun allRooms(days: List<List<Cell>>): List<String> =
    days.flatten().map { it.room }.filter { it.isNotEmpty() && it !in NOT_CLASSROOMS }.distinct().sortedWith(roomOrder)

/** `until`: period in which a lesson takes it, null = free for the rest of the day. */
data class FreeRoom(val room: String, val until: Int?)

/** All rooms minus the ones taken in `period`, each with how long it stays free. */
fun freeRooms(rooms: List<String>, day: List<Cell>, period: Int): List<FreeRoom> {
    fun taken(r: String, p: Int) = day.any { it.period == p && it.room == r }
    val later = day.map { it.period }.distinct().filter { it > period }.sorted()
    return rooms.filter { !taken(it, period) }.map { room -> FreeRoom(room, later.find { taken(room, it) }) }
}

/** Blocks running in `period` ("B06"), whose rooms may be taken without the timetable saying so. */
fun blocksAt(day: List<Cell>, period: Int) = day.filter { it.period == period && isBlock(it) }.map { it.subject }.distinct()

data class Teaching(val teacher: String, val subject: String, val classes: List<String>, val rooms: List<String>, val changed: Boolean)

/** `next`: their next period that day, null = done for the day. */
data class NotTeaching(val teacher: String, val next: Int?)

/**
 * Who teaches in `period` of a day and where. Everyone else who teaches that day is listed with when they teach
 * next: the timetable only knows lessons, so that's the closest to "is in school".
 */
fun teachersAt(day: List<Cell>, period: Int): Pair<List<Teaching>, List<NotTeaching>> {
    val now = day.filter { it.teacher.isNotEmpty() && it.period == period }.groupBy { it.teacher }
    val teaching = now.map { (teacher, cells) ->
        Teaching(
            teacher,
            cells.map { it.subject }.filter { it.isNotEmpty() }.distinct().joinToString(", "),
            cells.map { it.cls }.filter { it.isNotEmpty() }.distinct(),
            cells.map { it.room }.filter { it.isNotEmpty() }.distinct().sortedWith(roomOrder),
            cells.any { it.changed },
        )
    }.sortedWith(compareBy(collator) { it.teacher })
    val free = day.map { it.teacher }.filter { it.isNotEmpty() && it !in now }.distinct().map { teacher ->
        NotTeaching(teacher, day.filter { it.teacher == teacher && it.period > period }.minOfOrNull { it.period })
    }.sortedWith(compareBy<NotTeaching> { it.next ?: 99 }.thenBy(collator) { it.teacher }) // still teaching first, soonest on top
    return teaching to free
}
