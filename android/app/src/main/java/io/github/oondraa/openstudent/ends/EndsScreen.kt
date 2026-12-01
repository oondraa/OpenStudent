package io.github.oondraa.openstudent.ends

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.oondraa.openstudent.data.Api
import io.github.oondraa.openstudent.data.Cache
import io.github.oondraa.openstudent.data.EndsResponse
import io.github.oondraa.openstudent.data.Me
import io.github.oondraa.openstudent.data.SchoolsResponse
import io.github.oondraa.openstudent.data.defaultSchoolDay
import io.github.oondraa.openstudent.data.hhmm
import io.github.oondraa.openstudent.data.longDate
import io.github.oondraa.openstudent.data.minutes
import io.github.oondraa.openstudent.data.today
import io.github.oondraa.openstudent.timetable.rememberNow
import io.github.oondraa.openstudent.ui.Card
import io.github.oondraa.openstudent.ui.DayStrip
import io.github.oondraa.openstudent.ui.Divider
import io.github.oondraa.openstudent.ui.Empty
import io.github.oondraa.openstudent.ui.Footer
import io.github.oondraa.openstudent.ui.Icons
import io.github.oondraa.openstudent.ui.SchoolBadge
import io.github.oondraa.openstudent.ui.Screen
import io.github.oondraa.openstudent.ui.ScreenHeader
import io.github.oondraa.openstudent.ui.SkeletonList
import io.github.oondraa.openstudent.ui.rememberCached
import io.github.oondraa.openstudent.ui.theme.Tabular
import java.text.NumberFormat
import java.util.Locale

private const val BIN = 10
private val CZ = NumberFormat.getIntegerInstance(Locale.forLanguageTag("cs"))

private class Group(val classes: MutableList<String> = mutableListOf(), var n: Int = 0)
private class Wave(val k: Int, var at: Int, var n: Int = 0, val schools: LinkedHashMap<String, Group> = LinkedHashMap())

/**
 * Kdo kdy končí: when the classes of every Hradec school with a public timetable finish, in waves of ten minutes.
 * The student's own school is marked; past waves fade out today (src/web/Ends.tsx).
 */
@Composable
fun EndsScreen(onBack: () -> Unit) {
    var selected by remember { mutableStateOf(defaultSchoolDay()) }
    val data = rememberCached("ends:$selected", EndsResponse.serializer()) { Api.ends(selected.toString()) }
    val list = rememberCached("schools", SchoolsResponse.serializer()) { Api.schools() }
    val mine = remember { Cache.get("me", Me.serializer())?.school?.id }
    val now by rememberNow()
    val live = selected == today()

    val byId = list.data?.schools.orEmpty().associateBy { it.id }
    val waves = remember(data.data) {
        val out = sortedMapOf<Int, Wave>()
        for (s in data.data?.schools.orEmpty()) for ((cls, end) in s.classes) {
            val m = runCatching { minutes(end) }.getOrNull() ?: continue
            val k = m / BIN * BIN
            val w = out.getOrPut(k) { Wave(k, m) }
            w.at = minOf(w.at, m)
            w.n += s.size
            val g = w.schools.getOrPut(s.school) { Group() }
            g.classes += cls
            g.n += s.size
        }
        out.values.toList()
    }
    val max = maxOf(1, waves.maxOfOrNull { it.n } ?: 0)
    val peak = waves.maxByOrNull { it.n }
    val next = if (live) waves.find { it.k + BIN > now } else null

    Screen(
        header = {
            ScreenHeader("Kdo kdy končí", longDate(selected), onBack = onBack, loading = data.loading) {
                Spacer(Modifier.size(12.dp))
                DayStrip(selected, { selected = it }, Modifier.padding(end = 8.dp))
            }
        },
        onRefresh = { data.refresh() },
    ) {
        when {
            data.data == null && data.failed -> item { Empty(Icons.Alert, "Nepodařilo se načíst", null, Modifier.fillMaxWidth()) }
            data.data == null -> item { SkeletonList(6) }
            waves.isEmpty() -> item { Empty(Icons.CalendarOff, "Žádné rozvrhy", "Na tenhle den nemáme rozvrhy. Školy zveřejňují jen tento a příští týden.", Modifier.fillMaxWidth()) }
            else -> {
                item {
                    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(20.dp)) {
                            if (next != null) {
                                Text("Nejbližší konec", style = MaterialTheme.typography.labelLarge)
                                Text(hhmm(next.at), style = MaterialTheme.typography.displayMedium.merge(Tabular), fontWeight = FontWeight.Bold)
                                Text("~${CZ.format(next.n)} studentů z ${next.schools.size} ${if (next.schools.size == 1) "školy" else "škol"}", style = MaterialTheme.typography.bodyMedium)
                            } else if (peak != null) {
                                Text(if (live) "Dnes už všichni skončili. Nejvíc končilo" else "Nejvíc končí", style = MaterialTheme.typography.labelLarge)
                                Text("${hhmm(peak.k)}–${hhmm(peak.k + BIN)}", style = MaterialTheme.typography.displaySmall.merge(Tabular), fontWeight = FontWeight.Bold)
                                Text("~${CZ.format(peak.n)} studentů", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                item {
                    Card {
                        waves.forEachIndexed { i, w ->
                            if (i > 0) Divider()
                            val past = live && w.k + BIN <= now
                            Row(Modifier.fillMaxWidth().alpha(if (past) 0.45f else 1f).padding(horizontal = 16.dp, vertical = 12.dp)) {
                                Column(Modifier.width(64.dp)) {
                                    Text(hhmm(w.at), style = MaterialTheme.typography.titleLarge.merge(Tabular), color = if (w === next) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                                    Text("~${CZ.format(w.n)}", style = MaterialTheme.typography.bodySmall.merge(Tabular), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))) {
                                        Box(Modifier.fillMaxWidth(w.n.toFloat() / max).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.primary))
                                    }
                                    for ((id, g) in w.schools.entries.sortedByDescending { it.value.n }) {
                                        val s = byId[id]
                                        val me = mine == id
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (s != null) {
                                                SchoolBadge(s, 22.dp)
                                                Spacer(Modifier.width(8.dp))
                                            }
                                            Text(
                                                buildAnnotatedString {
                                                    withStyle(SpanStyle(fontWeight = if (me) FontWeight.Bold else FontWeight.Medium, color = if (me) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)) {
                                                        append(s?.nick ?: id)
                                                    }
                                                    val cls = if (g.classes.size > 4) "${g.classes.take(4).joinToString(", ")} +${g.classes.size - 4}" else g.classes.joinToString(", ")
                                                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append(" · $cls") }
                                                },
                                                style = MaterialTheme.typography.bodyMedium,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item { Footer("Konec = poslední hodina celé třídy podle veřejného rozvrhu. Počty jsou odhad z kapacity škol v rejstříku MŠMT.") }
            }
        }
    }
}
