package io.github.oondraa.openstudent.ui

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.oondraa.openstudent.data.Api
import io.github.oondraa.openstudent.data.ApiError
import io.github.oondraa.openstudent.data.NoPasskey
import io.github.oondraa.openstudent.data.PasskeyCancelled
import io.github.oondraa.openstudent.data.Passkeys
import io.github.oondraa.openstudent.ui.theme.Accent
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The first screen. No e-mail, no password, no school login: "Začít" makes an anonymous account on this phone and
 * the school picker follows. A student who already has the app elsewhere signs in with the passkey made there.
 */
@Composable
fun LoginScreen(onSignedIn: (Offset) -> Unit) {
    var startCenter by remember { mutableStateOf(Offset.Zero) }
    var passkeyCenter by remember { mutableStateOf(Offset.Zero) }
    var state by remember { mutableStateOf("idle") }
    var error by remember { mutableStateOf<String?>(null) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val activity = LocalContext.current as Activity

    suspend fun fail(msg: String) {
        state = "idle"
        error = msg
        // A failed try shakes the buttons, even when the message stays the same.
        for (x in listOf(14f, -12f, 8f, -5f, 0f)) shake.animateTo(x, spring(stiffness = 4000f))
    }

    fun start() {
        if (state != "idle") return
        state = "start"
        error = null
        scope.launch {
            try {
                Api.startAnonymous()
                onSignedIn(startCenter)
            } catch (e: Exception) {
                fail(if ((e as? ApiError)?.code == "rate_limited") "Moc pokusů najednou. Zkus to za minutku." else "Server teď neodpovídá. Zkus to za chvíli.")
            }
        }
    }

    fun passkey() {
        if (state != "idle") return
        state = "passkey"
        error = null
        scope.launch {
            try {
                Passkeys.signIn(activity)
                onSignedIn(passkeyCenter)
            } catch (e: PasskeyCancelled) {
                state = "idle"
            } catch (e: NoPasskey) {
                fail("V telefonu není passkey OpenŠtudentu. Přidej ho v Nastavení na zařízení, kde appku máš.")
            } catch (e: Exception) {
                fail(
                    if ((e as? ApiError)?.code == "passkey_failed") "Tenhle passkey neznáme. Možná patří ke smazanému účtu."
                    else "Přihlášení passkeyem se nepovedlo. Zkus to znovu.",
                )
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Light)) { append("Open") }
                    withStyle(SpanStyle(color = Accent, fontWeight = FontWeight.Black)) { append("Študent") }
                },
                style = MaterialTheme.typography.displaySmall,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Rozvrh, obědy, volné učebny a testy. Pro všechny školy v Hradci Králové.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))

            Column(Modifier.offset { IntOffset(shake.value.dp.roundToPx(), 0) }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = ::start,
                    enabled = state != "passkey",
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(56.dp).onGloballyPositioned { startCenter = it.boundsInRoot().center },
                ) {
                    if (state == "start") CircularProgressIndicator(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.5.dp)
                    else Text("Začít", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    "Bez e-mailu a bez hesla. Vybereš si školu a třídu a hned to jede.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                TextButton(
                    onClick = ::passkey,
                    enabled = state == "idle",
                    modifier = Modifier.fillMaxWidth().onGloballyPositioned { passkeyCenter = it.boundsInRoot().center },
                ) {
                    Text(if (state == "passkey") "Čekám na passkey…" else "Už mám OpenŠtudent na jiném zařízení")
                }
                AnimatedVisibility(error != null) {
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "Rozvrhy bereme z veřejných rozvrhů škol. Účet je jen v tomhle telefonu; v Nastavení si přidáš passkey a otevřeš ho i jinde. Neoficiální aplikace, není spojená se žádnou školou.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
