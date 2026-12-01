package io.github.oondraa.openstudent.tests

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.oondraa.openstudent.data.Api
import io.github.oondraa.openstudent.data.ApiError
import io.github.oondraa.openstudent.data.Cache
import io.github.oondraa.openstudent.data.Day
import io.github.oondraa.openstudent.data.Lesson
import io.github.oondraa.openstudent.data.Periods
import io.github.oondraa.openstudent.data.TEST_KINDS
import io.github.oondraa.openstudent.data.TEST_NOTE_MAX
import io.github.oondraa.openstudent.data.TestItem
import io.github.oondraa.openstudent.data.TestsResponse
import io.github.oondraa.openstudent.data.TimetableResponse
import io.github.oondraa.openstudent.data.Unauthorized
import io.github.oondraa.openstudent.data.WEEKDAYS
import io.github.oondraa.openstudent.data.isOn
import io.github.oondraa.openstudent.data.longDate
import io.github.oondraa.openstudent.data.minutes
import io.github.oondraa.openstudent.data.monday
import io.github.oondraa.openstudent.data.nextSchoolDay
import io.github.oondraa.openstudent.data.periodNumber
import io.github.oondraa.openstudent.data.today
import io.github.oondraa.openstudent.data.weekdayIndex
import io.github.oondraa.openstudent.timetable.held
import io.github.oondraa.openstudent.timetable.periodOf
import io.github.oondraa.openstudent.ui.Banner
import io.github.oondraa.openstudent.ui.DayStrip
import io.github.oondraa.openstudent.ui.Divider
import io.github.oondraa.openstudent.ui.Empty
import io.github.oondraa.openstudent.ui.Footer
import io.github.oondraa.openstudent.ui.Icons
import io.github.oondraa.openstudent.ui.ListRow
import io.github.oondraa.openstudent.ui.Screen
import io.github.oondraa.openstudent.ui.ScreenHeader
import io.github.oondraa.openstudent.ui.Section
import io.github.oondraa.openstudent.ui.Segmented
import io.github.oondraa.openstudent.ui.SkeletonList
import io.github.oondraa.openstudent.ui.rememberCached
import io.github.oondraa.openstudent.ui.theme.LocalExtra
import io.github.oondraa.openstudent.ui.theme.Tabular
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// Port of src/web/Tests.tsx: the class's upcoming tests, and the one place to add them.

/** "Dnes", "Zítra", else the weekday and date, with how far off it is. */
fun testDay(date: String, t: LocalDate = today()): String {
    val d = LocalDate.parse(date)
    if (d == t) return "Dnes"
    if (d == t.plusDays(1)) return "Zítra"
    val days = ChronoUnit.DAYS.between(t, d)
    return "${WEEKDAYS[d.weekdayIndex]} ${d.dayOfMonth}. ${d.monthValue}. · ${if (days < 5) "za $days dny" else "za $days dní"}"
}

/** The school period starting closest to `start` (a test keeps only its lesson's start). */
private fun periodAt(start: String): Int {
    val m = minutes(start)
    return Periods.list.indices.minByOrNull { kotlin.math.abs(minutes(Periods.list[it].first) - m) } ?: 0
}

/** The permanent timetable of this and next week (both, for alternating weeks). */
fun permanentKey(monday: LocalDate) = "permanent:$monday"
val PERMANENT_SER = ListSerializer(ListSerializer(Day.serializer()))

suspend fun loadPermanent(monday: LocalDate): List<List<Day>> = coroutineScope {
    listOf(monday, monday.plusWeeks(1)).map { w -> async { Api.permanentTimetable(w.toString()).days } }.awaitAll()
}

/** Subject → the groups of it you're in ("" = the whole class), from the permanent timetable. */
fun groupsOf(weeks: List<List<Day>>?): Map<String, Set<String>>? =
    weeks?.flatten()?.flatMap { it.lessons }?.groupBy { it.subject }?.mapValues { (_, ls) -> ls.map { it.group }.toSet() }

/** A test of a group is only for that group; tests of the whole class are for everyone. Unknown timetable: all show. */
fun forMe(t: TestItem, groups: Map<String, Set<String>>?) = t.group.isEmpty() || t.mine || groups == null || groups[t.subject]?.contains(t.group) == true

/** What a failed test request means for the student. */
private fun testError(e: Exception) = when ((e as? ApiError)?.code) {
    "no_lesson" -> "Tuhle hodinu tvoje třída v rozvrhu nemá."
    "no_class" -> "Nejdřív si v Nastavení vyber třídu."
    "bad_date" -> "Test jde přidat jen na dnešek a dál."
    "rate_limited" -> "Na dnešek už je testů dost, zkus to zítra."
    "blocked" -> "Přidávání testů máš zablokované."
    else -> "Nepodařilo se to uložit, zkus to znovu."
}

@Composable
fun TestsScreen(onBack: () -> Unit) {
    val list = rememberCached("tests:upcoming", TestsResponse.serializer()) { Api.upcomingTests() }
    var local by remember(list.data) { mutableStateOf<TestsResponse?>(null) }
    val data = local ?: list.data
    var adding by remember { mutableStateOf(false) }
    val t = today()
    val permanent = rememberCached(permanentKey(t.monday()), PERMANENT_SER) { loadPermanent(t.monday()) }
    val groups = groupsOf(permanent.data)

    fun update(r: TestsResponse) {
        Cache.set("tests:upcoming", TestsResponse.serializer(), r)
        local = r
    }

    if (adding) {
        BackHandler { adding = false }
        AddTest(onCancel = { adding = false }) { update(it); adding = false }
        return
    }

    val tests = data?.tests.orEmpty().filter { it.date >= t.toString() && forMe(it, groups) }
        .sortedWith(compareBy<TestItem> { it.date }.thenBy { minutes(it.start) })
    val byDay = tests.groupBy { it.date }

    Screen(
        header = {
            ScreenHeader(
                "Testy", data?.cls?.let { "Třída $it" }, onBack = onBack, loading = list.loading,
                accessory = { if (data?.cls != null) TextButton(onClick = { adding = true }) { Icon(Icons.Plus, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Přidat") } },
            )
        },
        onRefresh = { list.refresh() },
    ) {
        if (list.failed && data != null) item { Banner("Testy se nepodařilo obnovit. Zobrazuji poslední uložené.") }
        when {
            data == null && list.failed -> item { Empty(Icons.Alert, "Testy se nepodařilo načíst", null, Modifier.fillMaxWidth()) }
            data == null -> item { SkeletonList(4) }
            data.cls == null -> item { Empty(Icons.Test, "Nejdřív vyber třídu", "Testy se sdílí se spolužáky ze třídy. Třídu nastavíš v Nastavení.", Modifier.fillMaxWidth()) }
            byDay.isEmpty() -> {
                item { Empty(Icons.Test, "Nic nás nečeká", "Až někdo ze třídy přidá test, objeví se tady i v rozvrhu u hodiny.", Modifier.fillMaxWidth()) }
                item { Button(onClick = { adding = true }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Přidat test") } }
            }
            else -> {
                for ((date, ts) in byDay) item(date) {
                    Section(testDay(date, t)) {
                        ts.forEachIndexed { i, test ->
                            if (i > 0) Divider()
                            TestRow(test, ::update)
                        }
                    }
                }
                item {
                    Footer(
                        "Testy celé třídy vidí všichni ze ${data.cls}, testy skupiny jen ta skupina. Když test neplatí, dej „Neplatí?“. Po třech hlášeních zmizí.",
                        center = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun TestRow(t: TestItem, onChange: (TestsResponse) -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val muted = t.hidden || t.flagged
    val c = MaterialTheme.colorScheme
    fun act(req: suspend () -> TestsResponse) {
        busy = true
        error = null
        scope.launch {
            try {
                onChange(req())
            } catch (e: Unauthorized) {
                // signed out
            } catch (e: Exception) {
                error = testError(e)
            } finally {
                busy = false
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
        Text(
            TEST_KINDS[t.kind] ?: t.kind,
            style = MaterialTheme.typography.labelLarge,
            color = if (muted) c.onSurfaceVariant else LocalExtra.current.test,
            modifier = Modifier.width(84.dp).padding(top = 2.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(t.subject, style = MaterialTheme.typography.titleMedium, color = if (muted) c.onSurfaceVariant else c.onSurface)
            Text(
                buildString {
                    append("${t.start} · ${periodNumber(periodAt(t.start))}. hodina")
                    if (t.group.isNotEmpty()) append(" · sk. ${t.group}")
                },
                style = MaterialTheme.typography.bodySmall.merge(Tabular),
                color = c.onSurfaceVariant,
            )
            if (t.note.isNotEmpty()) Text(t.note, style = MaterialTheme.typography.bodyMedium)
            Text(if (t.mine) "Přidáno tebou" else "Přidáno · ${t.by ?: "spolužák"}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            if (t.hidden) Text("Skryto, spolužáci hlásí, že neplatí", style = MaterialTheme.typography.bodySmall, color = c.error)
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.error) }
        }
        if (t.mine) TextButton(onClick = { act { Api.deleteTest(t.id) } }, enabled = !busy) { Text("Smazat", color = c.error) }
        else TextButton(onClick = { act { Api.flagTest(t.id, !t.flagged) } }, enabled = !busy) { Text(if (t.flagged) "Nahlášeno" else "Neplatí?") }
    }
}

/** Adding a test: a day (from today on), one of your own lessons that day, what it is and a short note. */
@Composable
private fun AddTest(onCancel: () -> Unit, onAdded: (TestsResponse) -> Unit) {
    val t = today()
    var selected by remember { mutableStateOf(nextSchoolDay(t)) }
    var picked by remember { mutableStateOf<Lesson?>(null) }
    var kind by remember { mutableStateOf("test") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val monday = selected.monday()
    val tt = rememberCached("timetable:$monday", TimetableResponse.serializer()) { Api.timetable(monday.toString()) }
    val known = remember { Cache.get("tests:upcoming", TestsResponse.serializer())?.tests.orEmpty() }
    val day = tt.data?.takeIf { it.week == monday.toString() }?.days?.find { it.date == selected.toString() }
    val lessons = held(day?.lessons.orEmpty()).sortedBy { minutes(it.start) }
    fun key(l: Lesson) = "${l.start}-${l.subject}-${l.group}"

    fun save() {
        val l = picked ?: return
        busy = true
        error = null
        scope.launch {
            try {
                onAdded(Api.addTest(selected.toString(), l, kind, note.trim()))
            } catch (e: Unauthorized) {
                // signed out
            } catch (e: Exception) {
                error = testError(e)
            } finally {
                busy = false
            }
        }
    }

    Screen(
        header = {
            ScreenHeader(
                "Nový test", longDate(selected), onBack = onCancel, backLabel = "Testy", loading = tt.loading,
            ) {
                Spacer(Modifier.size(12.dp))
                DayStrip(selected, { selected = it; picked = null }, Modifier.padding(end = 8.dp))
            }
        },
    ) {
        when {
            selected < t -> item { Empty(Icons.CalendarOff, "Tenhle den už byl", "Test jde přidat na dnešek a dál.", Modifier.fillMaxWidth()) }
            day == null && tt.loading -> item { SkeletonList(6) }
            day == null -> item { Empty(Icons.CalendarOff, "Žádná data", null, Modifier.fillMaxWidth()) }
            lessons.isEmpty() -> item { Empty(Icons.CalendarOff, "Volno", "Tenhle den nemáš žádnou hodinu.", Modifier.fillMaxWidth()) }
            else -> {
                item {
                    Section("Která hodina") {
                        lessons.forEachIndexed { i, l ->
                            if (i > 0) Divider(62.dp)
                            val on = picked?.let(::key) == key(l)
                            val has = known.filter { it.isOn(selected.toString(), l) }
                            ListRow(
                                l.subject,
                                buildString {
                                    append("${l.start}–${l.end}")
                                    if (l.teacher.isNotEmpty()) append(" · ${l.teacher}")
                                    if (l.group.isNotEmpty()) append(" · sk. ${l.group}")
                                    if (has.isNotEmpty()) append(" · už má: ${has.joinToString(", ") { (TEST_KINDS[it.kind] ?: it.kind).lowercase() }}")
                                },
                                onClick = { picked = l },
                                chevron = false,
                                lead = { Text(periodOf(l.start, l.end), style = MaterialTheme.typography.titleMedium.merge(Tabular), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(32.dp)) },
                                trail = { if (on) Icon(Icons.Check, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary) },
                            )
                        }
                    }
                }
                item {
                    Section("Co bude") {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Segmented(TEST_KINDS.toList(), kind, { kind = it })
                            OutlinedTextField(
                                note, { if (it.length <= TEST_NOTE_MAX) note = it },
                                placeholder = { Text("Poznámka, třeba kapitola 3–4 (nepovinné)") },
                                singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                error?.let { item { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 4.dp)) } }
                item {
                    Button(onClick = ::save, enabled = picked != null && !busy, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text(if (busy) "Ukládám…" else picked?.let { "Přidat k ${it.subject}" } ?: "Vyber hodinu")
                    }
                }
                item { Footer("Uvidí to všichni ze třídy, kdo tuhle hodinu mají (u skupinového předmětu jen tvoje skupina), i s tvým jménem.", center = true) }
            }
        }
    }
}
