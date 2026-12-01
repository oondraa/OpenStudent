package io.github.oondraa.openstudent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oondraa.openstudent.data.Api
import io.github.oondraa.openstudent.data.Cache
import io.github.oondraa.openstudent.data.Me
import io.github.oondraa.openstudent.data.Periods
import io.github.oondraa.openstudent.data.SchoolInfo
import io.github.oondraa.openstudent.data.SchoolsResponse
import io.github.oondraa.openstudent.data.Unauthorized
import kotlinx.coroutines.launch
import java.text.Normalizer

private fun fold(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()

/** The school's initials on a tile (the web shows its logo; most are SVGs the phone can't draw without a library). */
@Composable
fun SchoolBadge(school: SchoolInfo, size: Dp = 36.dp) {
    val ini = school.nick.filter { it.isUpperCase() }.take(3).ifEmpty { school.nick.take(2) }
    Box(
        Modifier.size(size * 1.4f, size).clip(RoundedCornerShape(size / 4)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(ini, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp, maxLines = 1)
    }
}

/**
 * Picks the school, the class and (optionally) the groups. Shown by itself right after "Začít" (nothing works without
 * a class), and from Settings to change it. `onCancel` null: it can't be closed.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SchoolPicker(me: Me?, onSaved: () -> Unit, onCancel: (() -> Unit)?) {
    val list = rememberCached("schools", SchoolsResponse.serializer()) { Api.schools() }
    var school by remember { mutableStateOf(me?.school) }
    var cls by remember { mutableStateOf(me?.cls) }
    var groups by remember { mutableStateOf(me?.groups.orEmpty()) }
    var allGroups by remember { mutableStateOf<List<String>?>(null) }
    var step by remember { mutableStateOf(if (me?.school != null) "class" else "school") }
    var q by remember { mutableStateOf("") }
    var state by remember { mutableStateOf("idle") }
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { onCancel != null || it != androidx.compose.material3.SheetValue.Hidden })

    LaunchedEffect(step, school, cls) {
        val s = school
        val c = cls
        if (step == "groups" && s != null && c != null) {
            allGroups = null
            allGroups = runCatching { Api.classGroups(s.id, c).groups }.getOrDefault(emptyList())
        }
    }

    fun save() {
        val s = school ?: return
        val c = cls ?: return
        state = "busy"
        scope.launch {
            try {
                Api.setProfile(school = s.id, cls = c, groups = groups)
                Cache.set("me", Me.serializer(), (me ?: Me()).copy(school = s, cls = c, groups = groups, lunch = if (s.id == me?.school?.id) me.lunch else null))
                // Every screen reads the class from the server: start them fresh.
                Cache.remove("canteen", "canteen-crowd", "lunch", "tests:upcoming")
                Periods.set(s.periods)
                onSaved()
            } catch (e: Unauthorized) {
                // signed out
            } catch (e: Exception) {
                state = "error"
            }
        }
    }

    ModalBottomSheet(onDismissRequest = { onCancel?.invoke() }, sheetState = sheet) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (step) {
                "school" -> {
                    Text("Na jakou chodíš školu?", style = MaterialTheme.typography.headlineMedium)
                    OutlinedTextField(q, { q = it }, placeholder = { Text("Hledat školu") }, leadingIcon = { Icon(Icons.Search, null) }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                    val all = list.data?.schools.orEmpty()
                    val f = fold(q.trim())
                    val shown = if (f.isEmpty()) all else all.filter { fold("${it.nick} ${it.name}").contains(f) }
                    if (list.data == null) Text(if (list.failed) "Školy se nepodařilo načíst." else "Načítám školy…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(Modifier.heightIn(max = 460.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        items(shown, key = { it.id }) { s ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .then(if (s.supported) Modifier.clickable { school = s; cls = null; groups = emptyList(); step = "class" } else Modifier)
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SchoolBadge(s)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(s.nick, style = MaterialTheme.typography.titleMedium, color = if (s.supported) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        if (!s.supported) "Škola nezveřejňuje rozvrh, zatím nejde" else if (s.level == "ZŠ") "ZŠ · 2. stupeň" else s.level,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    if (onCancel != null) TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Zrušit") }
                }
                "class" -> {
                    val s = school ?: return@Column
                    TextButton(onClick = { step = "school" }, contentPadding = PaddingValues(0.dp)) { Text("‹ Jiná škola") }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SchoolBadge(s, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Ve které jsi třídě?", style = MaterialTheme.typography.headlineMedium)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (c in s.classes) FilterChip(cls == c, onClick = { cls = c }, label = { Text(c, style = MaterialTheme.typography.titleMedium) })
                    }
                    Button(onClick = { step = "groups" }, enabled = cls != null, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Pokračovat") }
                    if (onCancel != null) TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Zrušit") }
                }
                else -> {
                    TextButton(onClick = { step = "class" }, contentPadding = PaddingValues(0.dp)) { Text("‹ Jiná třída") }
                    Text("Ve kterých jsi skupinách?", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Když se třída dělí (jazyky, cvičení), vyber svoje skupiny a v rozvrhu uvidíš jen svoje hodiny. Můžeš to přeskočit a vidět všechno.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val ag = allGroups
                    when {
                        ag == null -> Text("Načítám skupiny…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ag.isEmpty() -> Text("Tahle třída se v rozvrhu na skupiny nedělí.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (g in ag) FilterChip(g in groups, onClick = { groups = if (g in groups) groups - g else groups + g }, label = { Text(g) })
                        }
                    }
                    if (state == "error") Text("Nepodařilo se uložit, zkus to znovu.", color = MaterialTheme.colorScheme.error)
                    Button(onClick = ::save, enabled = state != "busy", shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text(if (state == "busy") "Ukládám…" else if (groups.isNotEmpty()) "Hotovo" else "Hotovo, ukazuj všechno")
                    }
                }
            }
        }
    }
}

/** Asks for school and class right after "Začít", when the account doesn't have them yet. */
@Composable
fun ClassPrompt(onSaved: () -> Unit) {
    val me = rememberCached("me", Me.serializer()) { Api.me() }
    var done by remember { mutableStateOf(false) }
    LaunchedEffect(me.data) { me.data?.school?.let { Periods.set(it.periods) } }
    // A cached answer can be stale; wait for the fresh one.
    val m = me.data
    if (me.loading || m == null || done || (m.school != null && m.cls != null)) return
    SchoolPicker(m, onSaved = { done = true; onSaved() }, onCancel = null)
}
