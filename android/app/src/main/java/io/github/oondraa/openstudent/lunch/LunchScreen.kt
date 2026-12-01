package io.github.oondraa.openstudent.lunch

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.oondraa.openstudent.data.Api
import io.github.oondraa.openstudent.data.ApiError
import io.github.oondraa.openstudent.data.Cache
import io.github.oondraa.openstudent.data.CanteenResponse
import io.github.oondraa.openstudent.data.Crowd
import io.github.oondraa.openstudent.data.CrowdDay
import io.github.oondraa.openstudent.data.LunchPlace
import io.github.oondraa.openstudent.data.Me
import io.github.oondraa.openstudent.data.Meal
import io.github.oondraa.openstudent.data.MenuDay
import io.github.oondraa.openstudent.data.Unauthorized
import io.github.oondraa.openstudent.data.WEEKDAYS
import io.github.oondraa.openstudent.data.hhmm
import io.github.oondraa.openstudent.data.longDate
import io.github.oondraa.openstudent.data.minutes
import io.github.oondraa.openstudent.data.nowMinutes
import io.github.oondraa.openstudent.data.today
import io.github.oondraa.openstudent.data.weekdayIndex
import io.github.oondraa.openstudent.timetable.rememberNow
import io.github.oondraa.openstudent.ui.Banner
import io.github.oondraa.openstudent.ui.Card
import io.github.oondraa.openstudent.ui.DayStrip
import io.github.oondraa.openstudent.ui.Divider
import io.github.oondraa.openstudent.ui.Empty
import io.github.oondraa.openstudent.ui.Footer
import io.github.oondraa.openstudent.ui.Icons
import io.github.oondraa.openstudent.ui.ListRow
import io.github.oondraa.openstudent.ui.Screen
import io.github.oondraa.openstudent.ui.ScreenHeader
import io.github.oondraa.openstudent.ui.Section
import io.github.oondraa.openstudent.ui.SkeletonList
import io.github.oondraa.openstudent.ui.Tag
import io.github.oondraa.openstudent.ui.rememberCached
import io.github.oondraa.openstudent.ui.theme.LocalExtra
import io.github.oondraa.openstudent.ui.theme.Tabular
import io.github.oondraa.openstudent.ui.theme.Tones
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

private val CZ = NumberFormat.getNumberInstance(Locale.forLanguageTag("cs")).apply { maximumFractionDigits = 2 }

fun kc(n: Double) = "${CZ.format(n)} Kč"

/** "2026-10-14T12:00:00" → "st 14. 10. ve 12:00" */
private fun deadline(t: String): String {
    val d = LocalDate.parse(t.take(10))
    return "${WEEKDAYS[d.weekdayIndex].take(2).lowercase()} ${d.dayOfMonth}. ${d.monthValue}. ve ${t.substring(11, 16)}"
}

private val REFUSED = mapOf(
    "locked" to "Na tenhle den už objednávky skončily.",
    "not_applied" to "Strava změnu nepřijala. Zkontroluj objednávku ve Stravě.",
    "not_saved" to "Strava změnu neuložila.",
    "rate_limited" to "Moc změn za sebou, zkus to za minutu.",
)

/** Today until lunch is over, otherwise the next day with a menu. */
private fun startDay(days: List<MenuDay>?): LocalDate {
    val t = today().toString()
    val late = nowMinutes() >= 14 * 60
    return days?.find { it.date > t || (it.date == t && !late) }?.date?.let(LocalDate::parse) ?: today()
}

private data class Pending(val day: MenuDay, val meal: Meal?, val from: Meal?)

@Composable
fun LunchScreen(onBack: () -> Unit) {
    var tick by remember { mutableStateOf(0) }
    val menu = rememberCached("canteen", CanteenResponse.serializer()) { Api.canteen() }
    val crowd = rememberCached("canteen-crowd", Crowd.serializer()) { Api.canteenCrowd() }
    val me = rememberCached("me", Me.serializer()) { Api.me() }
    var fresh by remember { mutableStateOf<CanteenResponse?>(null) }
    val data = fresh ?: menu.data
    var picked by remember { mutableStateOf<LocalDate?>(null) }
    val selected = picked ?: startDay(data?.days)
    var pending by remember { mutableStateOf<Pending?>(null) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val day = data?.days?.find { it.date == selected.toString() }
    val scope = rememberCoroutineScope()

    fun confirm() {
        val p = pending ?: return
        busy = true
        msg = null
        scope.launch {
            try {
                val next = Api.order(p.day.date, p.meal?.veta)
                fresh = next
                Cache.set("canteen", CanteenResponse.serializer(), next)
                Cache.remove("lunch") // the timetable's lunch row reloads
                msg = true to if (p.meal != null) "Objednáno: ${p.meal.label}." else "Oběd je odhlášený."
            } catch (e: Unauthorized) {
                // signed out
            } catch (e: Exception) {
                msg = false to (REFUSED[(e as? ApiError)?.code] ?: "Objednávku se nepodařilo změnit. Nic se nezměnilo, nebo to zkontroluj ve Stravě.")
            } finally {
                busy = false
                pending = null
            }
        }
    }

    // Asked once, on top of the menu; the answer can be changed in Settings.
    val ask: (androidx.compose.foundation.lazy.LazyListScope.() -> Unit) = {
        val m = me.data
        if (m?.school != null && m.lunch == null) item {
            LunchPlaceSection(m) {
                fresh = null
                me.refresh()
                menu.refresh()
                crowd.refresh()
                tick++
            }
        }
    }

    Screen(
        header = {
            ScreenHeader("Obědy", longDate(selected), onBack = onBack, loading = menu.loading || busy) {
                Spacer(Modifier.size(12.dp))
                DayStrip(selected, { picked = it; msg = null }, Modifier.padding(end = 8.dp))
            }
        },
        onRefresh = { fresh = null; menu.refresh(); crowd.refresh() },
    ) {
        // No canteen to show: the student doesn't eat in one, or we don't know theirs (or it isn't on Strava.cz).
        if (data != null && !data.connected && data.canteen?.strava == null) {
            ask()
            val lunch = me.data?.lunch
            item {
                Empty(
                    Icons.Utensils,
                    when (lunch) {
                        LunchPlace.NONE -> "Na obědy nechodíš"
                        LunchPlace.OTHER -> "Obědváš jinde"
                        else -> "Jídelníček neznáme"
                    },
                    when {
                        lunch == LunchPlace.NONE || lunch == LunchPlace.OTHER -> "Změníš to v Nastavení."
                        data.canteen != null -> "Tvoje jídelna nemá jídelníček na Strava.cz."
                        else -> "Nevíme, kam se od vás chodí na oběd. Odpověz nahoře a ukážeme správnou jídelnu."
                    },
                    Modifier.fillMaxWidth(),
                )
            }
            if (data.canteen != null) item { CrowdCard(crowd.data, selected) }
            return@Screen
        }
        if (menu.failed && fresh == null && data != null) item { Banner("Obědy se nepodařilo obnovit. Zobrazuji poslední uložené.") }
        msg?.let { (ok, text) -> item { Banner(text, if (ok) Tones.green else MaterialTheme.colorScheme.error) } }
        ask()
        val ordered = day?.meals?.find { it.ordered }
        when {
            data == null && menu.loading -> item { SkeletonList(3, 88.dp) }
            data == null -> item { Empty(Icons.Alert, "Obědy se nepodařilo načíst", null, Modifier.fillMaxWidth()) }
            day == null -> item { Empty(Icons.CalendarOff, "Na tenhle den jídelníček není", "Strava ukazuje zhruba tři týdny dopředu.", Modifier.fillMaxWidth()) }
            day.closed != null -> item { Empty(Icons.CalendarOff, "Nevaří se", day.closed, Modifier.fillMaxWidth()) }
            else -> {
                day.soup?.let { item { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp)) } }
                for ((i, m) in day.meals.withIndex()) item(m.veta.ifEmpty { "meal-$i" }) {
                    MealCard(m, enabled = data.connected && m.editable && !m.ordered && !busy) { pending = Pending(day, m, ordered) }
                }
                item { CrowdCard(crowd.data, selected) }
                if (!data.connected) item {
                    Footer(
                        if (data.error != null) "Heslo do Stravy se změnilo. Propoj ji znovu v Nastavení."
                        else "Jídelníček ${data.canteen?.name ?: "jídelny"} ze Strava.cz. Propoj účet v Nastavení a objednávej obědy přímo tady.",
                    )
                }
                if (ordered != null && ordered.editable) item {
                    TextButton(onClick = { pending = Pending(day, null, ordered) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("Odhlásit oběd", color = MaterialTheme.colorScheme.error)
                    }
                }
                if (data.connected) day.deadline?.let { dl ->
                    item {
                        Footer(
                            if (day.meals.any { it.editable }) "Objednat, změnit nebo odhlásit jde do ${deadline(dl)}."
                            else "Objednávky na tenhle den skončily ${deadline(dl)}. V den výdeje jde oběd měnit jen přes burzu ve Stravě.",
                        )
                    }
                }
            }
        }
        data?.balance?.let { item { Footer("Konto ve Stravě: ${kc(it)}", center = true) } }
    }

    pending?.let { p -> ConfirmOrder(p, busy, onConfirm = ::confirm, onCancel = { if (!busy) pending = null }) }
}

@Composable
private fun MealCard(m: Meal, enabled: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(24.dp),
        color = if (m.ordered) c.primaryContainer else c.surfaceContainer,
        contentColor = if (m.ordered) c.onPrimaryContainer else c.onSurface,
        border = if (m.ordered) BorderStroke(2.dp, c.primary) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${m.number ?: "–"}", style = MaterialTheme.typography.headlineMedium.merge(Tabular), modifier = Modifier.widthIn(min = 32.dp))
                Text(m.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (m.ordered) {
                    Tag("Objednáno", c.primary, c.onPrimary)
                    Spacer(Modifier.width(8.dp))
                }
                if (m.price > 0) Text(kc(m.price), style = MaterialTheme.typography.bodyMedium.merge(Tabular))
            }
            Text(m.name, style = MaterialTheme.typography.bodyLarge)
            if (m.allergens.isNotEmpty()) Text(m.allergens.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val STEP = 5
private fun waitText(min: Double) = if (min < 1) "bez fronty" else "fronta ~${min.roundToInt()} min"

/**
 * How long the queue will be over lunch: today's forecast, or a usual weekday for the other days. It's computed
 * by OpenŠtudent from the timetables of the schools that eat here, so it says "odhad", never "teď je tam".
 */
@Composable
private fun CrowdCard(crowd: Crowd?, date: LocalDate) {
    val now by rememberNow()
    val wd = date.weekdayIndex + 1
    val usual = crowd?.date != date.toString()
    val f: CrowdDay = (if (!usual) crowd?.today else null) ?: crowd?.typical?.get("$wd") ?: return
    if (f.wait.isEmpty()) return
    val start = minutes(f.from)
    // Only the opening hours: before and after there's nobody to serve.
    val (lo, hi) = f.open?.takeIf { it.size == 2 }?.let { minutes(it[0]) to minutes(it[1]) } ?: (start to start + f.wait.size * STEP)
    val points = f.wait.mapIndexed { i, w -> start + i * STEP to w }.filter { (t, _) -> t in lo until hi }
    if (points.isEmpty()) return
    val top = maxOf(5.0, points.maxOf { it.second })
    val live = date == today() && !usual
    val nowPoint = if (live) points.find { (t, _) -> now >= t && now < t + STEP } else null
    val lunch = LocalExtra.current.lunch
    val faint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Fronta v jídelně", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(if (usual) "obvykle v ${WEEKDAYS[wd - 1].lowercase()}" else "odhad z rozvrhů", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            nowPoint?.let { Text("Teď nejspíš ${waitText(it.second)}", style = MaterialTheme.typography.bodyLarge, color = lunch, fontWeight = FontWeight.SemiBold) }
            Canvas(Modifier.fillMaxWidth().height(72.dp)) {
                val gap = 2.dp.toPx()
                val w = (size.width - gap * (points.size - 1)) / points.size
                points.forEachIndexed { i, (t, v) ->
                    val h = maxOf(3.dp.toPx(), (v / top).toFloat() * size.height)
                    drawRoundRect(
                        if (nowPoint?.first == t) lunch else if (live && t + STEP <= now) faint else lunch.copy(alpha = 0.55f),
                        Offset(i * (w + gap), size.height - h),
                        Size(w, h),
                        CornerRadius(minOf(w / 2, 3.dp.toPx())),
                    )
                }
            }
            // Full hours under the bars.
            BoxWithConstraints(Modifier.fillMaxWidth().height(16.dp)) {
                val total = points.size * STEP
                for ((t, _) in points.filter { it.first % 60 == 0 }) {
                    Text(
                        hhmm(t),
                        style = MaterialTheme.typography.labelSmall.merge(Tabular),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.offset(x = maxWidth * ((t - points.first().first).toFloat() / total)),
                    )
                }
            }
            Text(
                buildString {
                    f.best?.let { append("Nejkratší fronta ${it.from}–${it.to}. ") }
                    f.peakWait?.takeIf { it.min >= 1 }?.let { append("Nejhůř kolem ${it.time}, ${waitText(it.min)}.") }
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Text("Odhad z veřejných rozvrhů škol, které sem chodí na oběd. Ne živý počet lidí.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Chodíš na obědy?" The answer picks the menu and the crowd the app shows (src/web/LunchPlace.tsx). */
@Composable
fun LunchPlaceSection(me: Me, title: String = "Chodíš na obědy?", onSaved: () -> Unit) {
    var busy by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var chosen by remember(me.lunch) { mutableStateOf(me.lunch) }
    val scope = rememberCoroutineScope()
    val school = me.school?.canteen
    val atHradecka = school?.id == "jidelna-hradecka"
    val options = buildList {
        add(LunchPlace.SCHOOL to if (atHradecka) "Ano, do Jídelny Hradecká se školou" else if (school != null) "Ano, do školní jídelny" else "Ano, ve škole")
        if (!atHradecka) add(LunchPlace.HRADECKA to "Ano, do Jídelny Hradecká")
        add(LunchPlace.OTHER to "Ano, ale jinam")
        add(LunchPlace.NONE to "Ne, na obědy nechodím")
    }
    Section(
        title,
        if (failed) "Nepodařilo se uložit, zkus to znovu." else "Podle toho ukážeme jídelníček a jak plno bude. Kolik lidí kam chodí, počítáme jen souhrnně za školu.",
    ) {
        options.forEachIndexed { i, (value, label) ->
            if (i > 0) Divider()
            ListRow(
                if (busy == value) "Ukládám…" else label,
                chevron = false,
                onClick = {
                    if (busy != null) return@ListRow
                    busy = value
                    failed = false
                    scope.launch {
                        try {
                            Api.setProfile(lunch = value)
                            Cache.set("me", Me.serializer(), me.copy(lunch = value))
                            // The menu and the crowd depend on it.
                            Cache.remove("canteen", "canteen-crowd")
                            chosen = value
                            onSaved()
                        } catch (e: Unauthorized) {
                            // signed out
                        } catch (e: Exception) {
                            failed = true
                        } finally {
                            busy = null
                        }
                    }
                },
                trail = { if (chosen == value) Icon(Icons.Check, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary) },
            )
        }
    }
}

/** Real money: every change is spelled out and confirmed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfirmOrder(p: Pending, busy: Boolean, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val d = LocalDate.parse(p.day.date)
    val whenText = if (d == today().plusDays(1)) "na zítra" else "na ${WEEKDAYS[d.weekdayIndex].lowercase()} ${d.dayOfMonth}. ${d.monthValue}."
    val title = if (p.meal != null) (if (p.from != null) "Změnit oběd $whenText?" else "Objednat oběd $whenText?") else "Odhlásit oběd $whenText?"
    ModalBottomSheet(onDismissRequest = onCancel, sheetState = sheet) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            p.from?.let {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(it.label) }
                        append(" ${it.name}")
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (p.meal != null) TextDecoration.LineThrough else null,
                    color = if (p.meal != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
            p.meal?.let {
                Text(
                    buildAnnotatedString {
                        if (p.from != null) append("→ ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(it.label) }
                        append(" ${it.name} · ${kc(it.price)}")
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onConfirm,
                enabled = !busy,
                shape = RoundedCornerShape(16.dp),
                colors = if (p.meal == null) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error) else ButtonDefaults.buttonColors(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(if (busy) "Ukládám ve Stravě…" else if (p.meal != null) (if (p.from != null) "Změnit" else "Objednat") else "Odhlásit")
            }
            TextButton(onClick = { scope.launch { sheet.hide() }.invokeOnCompletion { onCancel() } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Zrušit") }
        }
    }
}
