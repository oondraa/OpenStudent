package io.github.oondraa.openstudent.school

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.oondraa.openstudent.data.Cell
import io.github.oondraa.openstudent.data.Periods
import io.github.oondraa.openstudent.data.longDate
import io.github.oondraa.openstudent.data.minutes
import io.github.oondraa.openstudent.data.periodNumber
import io.github.oondraa.openstudent.data.today
import io.github.oondraa.openstudent.data.weekdayIndex
import io.github.oondraa.openstudent.timetable.rememberNow
import io.github.oondraa.openstudent.ui.Card
import io.github.oondraa.openstudent.ui.DayStrip
import io.github.oondraa.openstudent.ui.Divider
import io.github.oondraa.openstudent.ui.Empty
import io.github.oondraa.openstudent.ui.Footer
import io.github.oondraa.openstudent.ui.Icons
import io.github.oondraa.openstudent.ui.Loaded
import io.github.oondraa.openstudent.ui.PeriodStrip
import io.github.oondraa.openstudent.ui.Pill
import io.github.oondraa.openstudent.ui.Screen
import io.github.oondraa.openstudent.ui.ScreenHeader
import io.github.oondraa.openstudent.ui.SectionTitle
import io.github.oondraa.openstudent.ui.SkeletonList
import io.github.oondraa.openstudent.ui.theme.Tabular
import io.github.oondraa.openstudent.ui.theme.Tones
import java.time.LocalDate

/** Shared top of the two school-timetable screens; the states nothing can be shown in. */
@Composable
private fun SchoolScreen(
    title: String,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    week: Loaded<List<List<Cell>>>,
    onBack: () -> Unit,
    strip: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    Screen(
        header = {
            ScreenHeader(title, longDate(selected), onBack = onBack, loading = week.loading) {
                Spacer(Modifier.size(12.dp))
                DayStrip(selected, onSelect, Modifier.padding(end = 8.dp))
                strip()
            }
        },
        onRefresh = { week.refresh() },
    ) {
        when {
            week.data == null && week.failed -> item { Empty(Icons.Alert, "Rozvrh školy se nepodařilo načíst", null, Modifier.fillMaxWidth()) }
            week.data == null -> item { SkeletonList(8, 52.dp) }
            week.data.all { it.isEmpty() } ->
                item { Empty(Icons.CalendarOff, "Rozvrh školy tu není", "Školy zveřejňují rozvrh jen na tento a příští týden.", Modifier.fillMaxWidth()) }
            else -> content()
        }
    }
}

/** Free classrooms: every room the school timetable uses this week, minus the ones taken in the chosen period. */
@Composable
fun RoomsScreen(onBack: () -> Unit) {
    var selected by remember { mutableStateOf(schoolStartDay()) }
    var picked by remember { mutableStateOf<Int?>(null) }
    val school = rememberSchoolWeek(selected)
    val now by rememberNow()
    val live = selected == today()
    val week = school.data
    val day = week?.getOrNull(selected.weekdayIndex).orEmpty()
    val rooms = week?.let { allRooms(it) }.orEmpty()
    val last = lastPeriodOf(day)
    val period = minOf(picked ?: autoPeriod(day, live, now), last)
    val free = freeRooms(rooms, day, period)
    val blocks = blocksAt(day, period)
    val (start, end) = Periods.list[period]
    val isNow = live && minutes(start) <= now && now < minutes(end)

    SchoolScreen(
        "Volné učebny", selected, { selected = it; picked = null }, school, onBack,
        strip = { if (week != null) PeriodStrip(last, period, live, now) { picked = it } },
    ) {
        when {
            rooms.isEmpty() -> item { Empty(Icons.CalendarOff, "Tento týden se neučí", "Rozvrh školy nemá žádnou hodinu.", Modifier.fillMaxWidth()) }
            free.isEmpty() -> item { Empty(Icons.Door, "Všechno obsazeno", "V ${periodNumber(period)}. hodině se učí ve všech ${rooms.size} učebnách.", Modifier.fillMaxWidth()) }
            else -> {
                item { SectionTitle("${if (isNow) "Teď volné" else "Volné"} · $start–$end") }
                // Two columns of rooms: a list of 30 one-word rows is mostly empty space.
                items(free.chunked(2)) { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (r in pair) RoomTile(r, Modifier.weight(1f))
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                item {
                    Footer(
                        if (blocks.isNotEmpty()) "V této hodině běží ${blocks.joinToString(", ")}. Rozvrh školy neukazuje, ve kterých učebnách, takže některá z volných může být obsazená."
                        else "${free.size} z ${rooms.size} učeben. Podle veřejného rozvrhu školy, konzultace a akce mimo rozvrh tu nejsou.",
                    )
                }
            }
        }
    }
}

@Composable
private fun RoomTile(r: FreeRoom, modifier: Modifier) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(r.room, style = MaterialTheme.typography.headlineMedium.merge(Tabular), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (r.until == null) "do konce dne" else "do ${Periods.list[r.until].first}",
                style = MaterialTheme.typography.bodySmall.merge(Tabular),
                color = Tones.green,
            )
        }
    }
}

/** Where each teacher is in the chosen period, read off the school timetable like the free rooms. */
@Composable
fun TeachersScreen(onBack: () -> Unit) {
    var selected by remember { mutableStateOf(schoolStartDay()) }
    var picked by remember { mutableStateOf<Int?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val school = rememberSchoolWeek(selected)
    val now by rememberNow()
    val live = selected == today()
    val week = school.data
    val day = week?.getOrNull(selected.weekdayIndex).orEmpty()
    val last = lastPeriodOf(day)
    val period = minOf(picked ?: autoPeriod(day, live, now), last)
    val (start, end) = Periods.list[period]
    val isNow = live && minutes(start) <= now && now < minutes(end)
    val q = query.trim().uppercase()
    val (allTeaching, allFree) = teachersAt(day, period)
    val teaching = allTeaching.filter { q.isEmpty() || it.teacher.uppercase().contains(q) }
    val free = allFree.filter { q.isEmpty() || it.teacher.uppercase().contains(q) }

    SchoolScreen(
        "Učitelé", selected, { selected = it; picked = null }, school, onBack,
        strip = { if (week != null) PeriodStrip(last, period, live, now) { picked = it } },
    ) {
        if (day.isEmpty()) {
            item { Empty(Icons.CalendarOff, "Tento den se neučí", "Rozvrh školy nemá žádnou hodinu.", Modifier.fillMaxWidth()) }
            return@SchoolScreen
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Zkratka učitele, třeba HU") },
                leadingIcon = { Icon(Icons.Search, null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (teaching.isEmpty() && free.isEmpty()) {
            item { Empty(Icons.Teacher, "Nikdo takový", "Tento den neučí nikdo se zkratkou $q.", Modifier.fillMaxWidth()) }
            return@SchoolScreen
        }
        if (teaching.isNotEmpty()) item {
            Column {
                SectionTitle("${if (isNow) "Teď učí" else "Učí"} · $start–$end")
                Card {
                    teaching.forEachIndexed { i, t ->
                        if (i > 0) Divider()
                        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(t.teacher, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(60.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Column(Modifier.weight(1f)) {
                                Text(t.subject, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.classes.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Pill(t.rooms.joinToString(", ").ifEmpty { "blok" }, if (t.changed) Tones.orange else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (free.isNotEmpty()) item {
            Column {
                SectionTitle("Neučí")
                Card {
                    free.forEachIndexed { i, t ->
                        if (i > 0) Divider()
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(t.teacher, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            if (t.next == null) Pill("dnes už neučí", Tones.neutral) else Pill("učí od ${Periods.list[t.next].first}", Tones.green)
                        }
                    }
                }
                Footer("Podle veřejného rozvrhu školy: kdo v té hodině neučí, nemusí být ve škole. Suplování se tu objeví, až ho škola zanese do rozvrhu.")
            }
        }
    }
}
