package io.github.oondraa.openstudent.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The Worker's JSON, field for field as the web app reads it (src/shared/types.ts, src/web/api.ts, src/worker/*.ts).

@Serializable
data class Lesson(
    val id: String? = null,
    /** Short name as the school writes it ("ČJ", "MAT"). */
    val subject: String = "",
    val subjectName: String? = null,
    val start: String,
    val end: String,
    val room: String = "",
    val group: String = "",
    /** The teacher's abbreviation from the public timetable. */
    val teacher: String = "",
    val changed: Boolean = false,
    /** Stays in the day, struck out, but isn't taught. */
    val cancelled: Boolean = false,
    /** Put in on top of the timetable, often in place of a cancelled one. */
    val added: Boolean = false,
    val meet: String? = null,
)

@Serializable
data class TimeSpan(val start: String, val end: String)

@Serializable
data class Day(
    val date: String,
    val label: String = "",
    val lessons: List<Lesson> = emptyList(),
    /** A break of at least 25 min around noon: when the class can go for lunch. */
    val lunch: TimeSpan? = null,
)

@Serializable
data class TimetableResponse(
    val week: String,
    val days: List<Day> = emptyList(),
    /** "no_class": school or class not chosen yet; "no_data": the school's timetable isn't uploaded yet */
    val error: String? = null,
    val fetched: String? = null,
    val weeks: List<String> = emptyList(),
)

/** A lesson of the whole school on one day, for free rooms and teachers. */
@Serializable
data class Cell(
    val cls: String = "",
    val period: Int,
    val slot: Int = 0,
    val subject: String = "",
    val teacher: String = "",
    val room: String = "",
    val changed: Boolean = false,
)

@Serializable
data class SchoolWeekResponse(val week: String, val periods: List<List<String>> = emptyList(), val days: List<List<Cell>> = emptyList())

@Serializable
data class Canteen(val id: String, val strava: String? = null, val name: String = "")

@Serializable
data class SchoolInfo(
    val id: String,
    val name: String = "",
    /** Short name for the app ("ZŠ Sever"). */
    val nick: String = "",
    val level: String = "",
    val system: String? = null,
    val logo: String? = null,
    val canteen: Canteen? = null,
    /** false = the school doesn't publish its timetable, the app can't show it. */
    val supported: Boolean = false,
    val classes: List<String> = emptyList(),
    val periods: List<List<String>>? = null,
    val fetched: String? = null,
)

@Serializable
data class SchoolsResponse(val schools: List<SchoolInfo> = emptyList())

@Serializable
data class GroupsResponse(val groups: List<String> = emptyList())

@Serializable
data class Passkey(val id: String, val label: String = "", val created: Long = 0, val lastUsed: Long? = null)

/** Where a student eats lunch: the school's canteen, Jídelna Hradecká, elsewhere, or not at all. */
object LunchPlace {
    const val SCHOOL = "school"
    const val HRADECKA = "hradecka"
    const val OTHER = "other"
    const val NONE = "none"
}

@Serializable
data class Me(
    /** passkeys that sign into this account on other devices; none = the account lives only on this device */
    val passkeys: List<Passkey> = emptyList(),
    val name: String? = null,
    val school: SchoolInfo? = null,
    /** null = not chosen yet (the school picker asks) */
    @SerialName("class") val cls: String? = null,
    val groups: List<String> = emptyList(),
    /** null = not asked yet (the Obědy screen asks) */
    val lunch: String? = null,
    val pushDevices: Int = 0,
    val strava: Boolean = false,
)

@Serializable
internal data class ErrorBody(val error: String? = null, val message: String? = null)

// ---------- canteen ----------

@Serializable
data class OrderedMeal(val label: String = "", val number: Int? = null, val name: String = "")

@Serializable
data class LunchDay(val date: String, val ordered: OrderedMeal? = null)

@Serializable
data class LunchResponse(val connected: Boolean = false, val days: List<LunchDay> = emptyList(), val error: String? = null)

@Serializable
data class Meal(
    val veta: String = "",
    val number: Int? = null,
    val label: String = "",
    val name: String = "",
    val price: Double = 0.0,
    val ordered: Boolean = false,
    /** can be ordered, changed or cancelled right now */
    val editable: Boolean = false,
    val allergens: List<String> = emptyList(),
)

@Serializable
data class MenuDay(
    val date: String,
    val soup: String? = null,
    val meals: List<Meal> = emptyList(),
    /** the canteen doesn't cook that day: the reason */
    val closed: String? = null,
    /** ordering deadline in Prague local time, "2026-10-13T12:00:00" */
    val deadline: String? = null,
)

@Serializable
data class CanteenResponse(
    val connected: Boolean = false,
    val canteen: Canteen? = null,
    val balance: Double? = null,
    val days: List<MenuDay> = emptyList(),
    val error: String? = null,
)

@Serializable
data class BestWindow(val from: String, val to: String, val wait: Double)

@Serializable
data class PeakWait(val time: String, val min: Double)

/** One day's queue forecast, a point every 5 minutes from `from`. */
@Serializable
data class CrowdDay(
    val from: String,
    val open: List<String>? = null,
    /** expected queue wait in minutes */
    val wait: List<Double> = emptyList(),
    val crowd: List<Double> = emptyList(),
    val best: BestWindow? = null,
    val peakWait: PeakWait? = null,
)

@Serializable
data class Crowd(
    val available: Boolean = false,
    val date: String? = null,
    val today: CrowdDay? = null,
    /** a usual Monday … Friday ("1"–"5") for the other days of the week */
    val typical: Map<String, CrowdDay> = emptyMap(),
)

// ---------- tests ----------

/** What students can mark on a lesson (src/shared/tests.ts). */
val TEST_KINDS = linkedMapOf("test" to "Test", "zkouseni" to "Zkoušení", "odevzdani" to "Odevzdání")
const val TEST_NOTE_MAX = 80

@Serializable
data class TestItem(
    val id: Long,
    val date: String,
    val start: String,
    val subject: String = "",
    val group: String = "",
    val kind: String = "test",
    val note: String = "",
    /** Added by this student: they can delete it. */
    val mine: Boolean = false,
    val by: String? = null,
    /** This student said it doesn't hold. */
    val flagged: Boolean = false,
    /** Hidden by classmates' flags; only its author still sees it, marked. */
    val hidden: Boolean = false,
)

/** The class's tests (from today on, or of one week). `class` null = no class chosen: nothing to show or add. */
@Serializable
data class TestsResponse(@SerialName("class") val cls: String? = null, val tests: List<TestItem> = emptyList(), val week: String? = null)

/** The lesson a test belongs to: the same slot in everyone's timetable of the class. */
fun TestItem.isOn(date: String, l: Lesson) = this.date == date && start == l.start && subject == l.subject && group == l.group

// ---------- Kdo kdy končí ----------

@Serializable
data class EndsSchool(val school: String, val size: Int = 0, val classes: Map<String, String> = emptyMap())

@Serializable
data class EndsResponse(val date: String, val dates: List<String> = emptyList(), val schools: List<EndsSchool> = emptyList())
