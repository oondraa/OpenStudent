package io.github.oondraa.openstudent.settings

import android.Manifest
import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.oondraa.openstudent.BuildConfig
import io.github.oondraa.openstudent.Part
import io.github.oondraa.openstudent.data.Api
import io.github.oondraa.openstudent.data.ApiError
import io.github.oondraa.openstudent.data.Cache
import io.github.oondraa.openstudent.data.Me
import io.github.oondraa.openstudent.data.PasskeyCancelled
import io.github.oondraa.openstudent.data.Passkeys
import io.github.oondraa.openstudent.data.Unauthorized
import io.github.oondraa.openstudent.homeOrder
import io.github.oondraa.openstudent.lunch.LunchPlaceSection
import io.github.oondraa.openstudent.saveHomeOrder
import io.github.oondraa.openstudent.ui.Card
import io.github.oondraa.openstudent.ui.Divider
import io.github.oondraa.openstudent.ui.Footer
import io.github.oondraa.openstudent.ui.Icons
import io.github.oondraa.openstudent.ui.ListRow
import io.github.oondraa.openstudent.ui.SchoolBadge
import io.github.oondraa.openstudent.ui.SchoolPicker
import io.github.oondraa.openstudent.ui.Screen
import io.github.oondraa.openstudent.ui.ScreenHeader
import io.github.oondraa.openstudent.ui.Section
import io.github.oondraa.openstudent.ui.Segmented
import io.github.oondraa.openstudent.ui.TintIcon
import io.github.oondraa.openstudent.ui.rememberCached
import io.github.oondraa.openstudent.ui.theme.Look
import io.github.oondraa.openstudent.ui.theme.Tones
import io.github.oondraa.openstudent.watch.Message
import io.github.oondraa.openstudent.watch.Notifications
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

@Composable
fun SettingsScreen(onBack: () -> Unit, onOrder: () -> Unit, onProfile: () -> Unit) {
    val me = rememberCached("me", Me.serializer()) { Api.me() }
    var report by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val m = me.data

    Screen(header = { ScreenHeader("Nastavení", onBack = onBack, loading = me.loading) }, onRefresh = { me.refresh() }) {
        item {
            Card {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    m?.school?.let { SchoolBadge(it, 44.dp) }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(m?.school?.nick ?: "Škola nevybraná", style = MaterialTheme.typography.titleLarge)
                        Text(m?.cls ?: "Třída nevybraná", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        // Right under the profile, so a broken screen is two taps from being reported.
        item {
            Section(footer = "Přijde to rovnou autorovi appky.") {
                ListRow("Nahlásit chybu nebo nápad", onClick = { report = true }, lead = { TintIcon(Icons.Bug, Tones.red) })
            }
        }
        item {
            Section(footer = if (m?.groups?.isNotEmpty() == true) "Tvoje skupiny: ${m.groups.joinToString(", ")}" else "Vidíš všechny hodiny třídy. Skupiny si můžeš vybrat při změně třídy.") {
                ListRow("Škola a třída", onClick = { picking = true }, trail = {
                    Text(m?.school?.let { "${it.nick} · ${m.cls ?: "?"}" } ?: "Vybrat", color = MaterialTheme.colorScheme.primary, maxLines = 1)
                })
            }
        }
        if (m?.school != null) item { LunchPlaceSection(m, title = "Obědy") { me.refresh() } }
        item {
            Section("Vzhled", if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "Barvy z tapety: appka si vezme barvy z tvé tapety (Material You). Vypnuté: zelená jako na webu." else null) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Režim", style = MaterialTheme.typography.bodyLarge)
                    Segmented(listOf(Look.Mode.System to "Auto", Look.Mode.Light to "Světlý", Look.Mode.Dark to "Tmavý"), Look.mode, Look::chooseMode)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Divider()
                    ListRow("Barvy z tapety", chevron = false, onClick = { Look.chooseDynamic(!Look.dynamic) }, trail = { Switch(Look.dynamic, onCheckedChange = Look::chooseDynamic) })
                }
            }
        }
        item { OrderSection(onOrder) }
        item { NotificationSection() }
        item { StravaSection(m?.strava ?: false) }
        item { PasskeySection(m) { me.refresh() } }
        item {
            Section("Soukromí") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Privacy(
                        "Co ukládáme:",
                        "jen školu, třídu a skupiny, které si vybereš, a u passkey jeho veřejný klíč. Žádný e-mail, jméno ani heslo: účet je anonymní.",
                    )
                    Privacy(
                        "Odkud jsou data:",
                        "rozvrhy jen z veřejných rozvrhů, které školy samy zveřejňují bez přihlášení (Bakaláři, EduPage). Jídelníček z veřejného jídelníčku Strava.cz. O tobě ze školy nevíme nic.",
                    )
                    Privacy(
                        "Strava:",
                        "když propojíš účet jídelny, jméno a heslo do Stravy zůstávají jen v zašifrované cookie v tomhle telefonu. Server je neukládá.",
                    )
                    Privacy("Notifikace:", "telefon sám kontroluje rozvrh a testy zhruba jednou za hodinu. Na server o tom nic neposíláme.")
                    TextButton(onClick = { uri.openUri("https://github.com/oondraa/OpenStudent") }, contentPadding = PaddingValues(0.dp)) {
                        Text("Zdrojový kód je veřejný.")
                    }
                }
            }
        }
        item {
            Section(footer = "Appka je zdarma a bez reklam. Když ti šetří nervy, můžeš autorovi koupit kafe.") {
                ListRow("Podpořit na Ko-fi", onClick = { uri.openUri("https://ko-fi.com/oondraa") }, lead = { TintIcon(Icons.Coffee, Tones.orange) })
            }
        }
        item {
            Card {
                ListRow("Odhlásit se", chevron = false, titleColor = MaterialTheme.colorScheme.error, onClick = { confirm = "logout" })
                Divider()
                ListRow("Smazat účet", chevron = false, titleColor = MaterialTheme.colorScheme.error, onClick = { confirm = "delete" })
            }
        }
        item { Footer("OpenŠtudent pro Android ${BuildConfig.VERSION_NAME}\nstudentská aplikace, není spojená s žádnou školou", center = true) }
    }

    if (report) ReportSheet { report = false }
    if (picking) SchoolPicker(m, onSaved = { picking = false; me.refresh(); onProfile() }, onCancel = { picking = false })
    confirm?.let { what ->
        val noPasskey = m?.passkeys.isNullOrEmpty()
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (what == "delete") "Smazat účet?" else "Odhlásit se?") },
            text = {
                Text(
                    when {
                        what == "delete" -> "Zmizí škola, třída, passkeys i testy, které jsi přidal(a)."
                        noPasskey -> "Účet nemá passkey, takže se do něj po odhlášení už nedostaneš a smaže se (i testy, které jsi přidal(a))."
                        else -> "Do účtu se pak vrátíš passkeyem."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    scope.launch { if (what == "delete") runCatching { Api.deleteAccount() } else Api.logout() }
                }) { Text(if (what == "delete") "Smazat" else "Odhlásit", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Zrušit") } },
        )
    }
}

@Composable
private fun Privacy(title: String, text: String) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(title) }
            append(" $text")
        },
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** Timetable changes and new tests of the class. The phone checks by itself; nothing about it goes to the server. */
@Composable
private fun NotificationSection() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(Notifications.enabled && Notifications.permitted(context)) }
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        on = granted
        Notifications.setEnabled(granted)
    }
    fun set(want: Boolean) {
        if (want && !Notifications.permitted(context) && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        else {
            on = want
            Notifications.setEnabled(want)
        }
    }
    Section(
        "Notifikace",
        if (denied) "Notifikace jsou pro appku zakázané. Povol je v nastavení Androidu u OpenŠtudentu."
        else "Přijde ti zpráva, když škola změní rozvrh tvojí třídy (suplování, odpadlá hodina, jiná učebna) nebo když někdo ze třídy přidá test. Jen pro tvoje skupiny, pokud si je vybereš.",
    ) {
        ListRow("Rozvrh a testy", chevron = false, onClick = { set(!on) }, trail = { Switch(on, onCheckedChange = ::set) })
        if (on) {
            Divider()
            ListRow("Poslat zkušební notifikaci", chevron = false, titleColor = MaterialTheme.colorScheme.primary, onClick = {
                Notifications.post(context, Part.Timetable, Message("Takhle vypadá notifikace", "Dnes: 10:00 M · 21 · NO"))
            })
        }
    }
}

/** Up/down arrows rather than dragging: precise with a thumb, and works with TalkBack. */
@Composable
private fun OrderSection(onOrder: () -> Unit) {
    var order by remember { mutableStateOf(homeOrder()) }
    fun move(i: Int, by: Int) {
        val next = order.toMutableList()
        next[i] = order[i + by].also { next[i + by] = order[i] }
        order = next
        saveHomeOrder(next)
        onOrder()
    }
    Section("Pořadí na ploše", "Rozvrh je vždycky nahoře, první čtyři jsou velké dlaždice, ostatní v seznamu pod nimi.") {
        order.forEachIndexed { i, part ->
            if (i > 0) Divider(62.dp)
            ListRow(part.label, chevron = false, lead = { TintIcon(part.icon, part.tint) }, trail = {
                Row {
                    IconButton(onClick = { move(i, -1) }, enabled = i > 0) { Icon(Icons.ChevronDown, "${part.label} výš", Modifier.size(18.dp).rotate(180f)) }
                    IconButton(onClick = { move(i, 1) }, enabled = i < order.lastIndex) { Icon(Icons.ChevronDown, "${part.label} níž", Modifier.size(18.dp)) }
                }
            })
        }
    }
}

/** Canteen account (Strava.cz): its login lives only in the encrypted session cookie. */
@Composable
private fun StravaSection(connected: Boolean) {
    var on by remember { mutableStateOf<Boolean?>(null) }
    var jmeno by remember { mutableStateOf("") }
    var heslo by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val isOn = on ?: connected
    val scope = rememberCoroutineScope()

    fun forgetMeals() = Cache.remove("lunch", "canteen")

    Section(
        "Obědy (Strava)",
        msg ?: if (isOn) "Obědy objednáváš a měníš v sekci Obědy, v rozvrhu u oběda uvidíš, co máš objednané."
        else "Propoj účet jídelny a budeš objednávat obědy přímo tady. Heslo zůstává jen zašifrované v tomhle telefonu.",
    ) {
        if (isOn) {
            ListRow("Účet jídelny", chevron = false, trail = { Text("Propojeno", color = Tones.green) })
            Divider()
            ListRow("Odpojit Stravu", chevron = false, titleColor = MaterialTheme.colorScheme.error, onClick = {
                if (busy) return@ListRow
                busy = true
                scope.launch {
                    runCatching { Api.stravaDisconnect() }.onSuccess { forgetMeals(); on = false }
                    busy = false
                }
            })
        } else Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(jmeno, { jmeno = it }, label = { Text("Uživatel ve Stravě") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                heslo, { heslo = it }, label = { Text("Heslo do Stravy") }, singleLine = true, shape = RoundedCornerShape(14.dp),
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    busy = true
                    msg = null
                    scope.launch {
                        try {
                            Api.stravaConnect(jmeno.trim(), heslo)
                            forgetMeals()
                            on = true
                            heslo = ""
                        } catch (e: Unauthorized) {
                            // signed out
                        } catch (e: Exception) {
                            msg = when ((e as? ApiError)?.code) {
                                "strava_bad_credentials" -> "Špatné jméno nebo heslo do Stravy."
                                "no_canteen" -> "Tvoje jídelna není na Strava.cz, nebo ji neznáme. Vyber nahoře, kam chodíš na obědy."
                                else -> "Stravu se nepodařilo propojit."
                            }
                        } finally {
                            busy = false
                        }
                    }
                },
                enabled = !busy && jmeno.isNotBlank() && heslo.isNotEmpty(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (busy) "Propojuji…" else "Propojit") }
        }
    }
}

/** Passkeys: the only way to open this anonymous account on another device (and not lose it with this phone). */
@Composable
private fun PasskeySection(me: Me?, onChange: () -> Unit) {
    val activity = LocalContext.current as Activity
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val passkeys = me?.passkeys.orEmpty()
    Section(
        "Účet na dalších zařízeních",
        msg ?: if (passkeys.isNotEmpty()) "Na jiném zařízení otevři OpenŠtudent a dej „Už mám OpenŠtudent na jiném zařízení“."
        else "Účet je zatím jen v tomhle telefonu. S passkey (otisk prstu, obličej nebo PIN telefonu) ho otevřeš i jinde a neztratíš ho. Žádný e-mail ani heslo.",
    ) {
        for (p in passkeys) {
            val created = Instant.ofEpochMilli(p.created).atZone(ZoneId.of("Europe/Prague")).toLocalDate()
            ListRow("Passkey · ${p.label}", "přidán ${created.dayOfMonth}. ${created.monthValue}. ${created.year}", chevron = false, trail = {
                TextButton(onClick = { removing = p.id }) { Text("Odebrat", color = MaterialTheme.colorScheme.error) }
            })
            Divider()
        }
        ListRow(
            if (busy) "Čekám na telefon…" else if (passkeys.isNotEmpty()) "Přidat další passkey" else "Přidat passkey",
            lead = { TintIcon(Icons.Key, Tones.teal) },
            onClick = {
                if (busy) return@ListRow
                busy = true
                msg = null
                scope.launch {
                    try {
                        Passkeys.add(activity)
                        onChange()
                        msg = "Hotovo. Na jiném zařízení otevři OpenŠtudent a dej „Už mám OpenŠtudent na jiném zařízení“."
                    } catch (e: PasskeyCancelled) {
                        // closed the dialog
                    } catch (e: Unauthorized) {
                        // signed out
                    } catch (e: Exception) {
                        msg = when ((e as? ApiError)?.code) {
                            "passkey_exists" -> "Tenhle telefon už passkey má."
                            "too_many" -> "Passkeys je už moc. Nějaký odeber."
                            else -> "Passkey se nepodařilo přidat."
                        }
                    } finally {
                        busy = false
                    }
                }
            },
        )
    }
    removing?.let { id ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Odebrat passkey?") },
            text = { Text("Na tom zařízení se pak do účtu nepřihlásíš.") },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    scope.launch { runCatching { Api.passkeyDelete(id) }; onChange() }
                }) { Text("Odebrat", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Zrušit") } },
        )
    }
}

private const val MAX = 2000

/** Bug report or idea, straight to the developer's Telegram (POST /api/report). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReportSheet(onClose: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var kind by remember { mutableStateOf("bug") }
    var text by remember { mutableStateOf("") }
    var state by remember { mutableStateOf("idle") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    ModalBottomSheet(onDismissRequest = { if (state != "busy") onClose() }, sheetState = sheet) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state == "sent") {
                Icon(Icons.Check, null, Modifier.size(48.dp).align(Alignment.CenterHorizontally), tint = Tones.green)
                Text("Díky!", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text("Přišlo to rovnou autorovi appky.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.align(Alignment.CenterHorizontally))
                Button(onClick = onClose, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Hotovo") }
                return@Column
            }
            Text("Nahlásit", style = MaterialTheme.typography.headlineMedium)
            Segmented(listOf("bug" to "Chybu", "idea" to "Nápad"), kind, { kind = it })
            OutlinedTextField(
                text, { if (it.length <= MAX) text = it },
                placeholder = { Text(if (kind == "bug") "Co se stalo a kde? Třeba: v Rozvrhu se u čtvrtka ukazuje špatná učebna." else "Co by ti v appce pomohlo?") },
                minLines = 5, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Spolu s textem se pošle tvoje škola a třída, verze appky a typ telefonu, ať se dá chyba najít." +
                    if (text.length > MAX - 200) " ${MAX - text.length} znaků zbývá." else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            Button(
                onClick = {
                    state = "busy"
                    error = null
                    scope.launch {
                        try {
                            Api.report(
                                kind, text.trim(),
                                mapOf(
                                    "version" to "android ${BuildConfig.VERSION_NAME}",
                                    "screen" to "nastavení",
                                    "layout" to "plocha",
                                    "display" to "nativní appka",
                                    "device" to "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
                                ),
                            )
                            state = "sent"
                        } catch (e: Exception) {
                            state = "idle"
                            error = when ((e as? ApiError)?.code) {
                                "rate_limited" -> "Moc hlášení najednou. Zkus to za minutu."
                                "not_configured" -> "Hlášení teď nejde poslat."
                                else -> "Nepodařilo se odeslat. Zkus to za chvíli."
                            }
                        }
                    }
                },
                enabled = state != "busy" && text.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (state == "busy") "Odesílám…" else "Odeslat") }
            TextButton(onClick = { scope.launch { sheet.hide() }.invokeOnCompletion { onClose() } }, enabled = state != "busy", modifier = Modifier.fillMaxWidth()) { Text("Zrušit") }
        }
    }
}
