package dev.kalle.discgolf

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** Keep app language separate from the device locale, user data and export formats. */
internal object AppLanguage {
    private val svenska = Locale.forLanguageTag("sv-SE")
    var swedish by mutableStateOf(false)
        private set
    val locale: Locale get() = if (swedish) svenska else Locale.UK

    private fun prefs(context: Context) = context.getSharedPreferences("interface", Context.MODE_PRIVATE)
    fun restore(tag: String?) { swedish = tag == "sv" }
    private fun savedTag(context: Context) = prefs(context).getString("language", null)
    fun load(context: Context) { restore(savedTag(context)) }
    fun choose(context: Context, useSwedish: Boolean) {
        if (swedish == useSwedish) return
        prefs(context).edit().putString("language", if (useSwedish) "sv" else "en").apply()
        swedish = useSwedish
    }
}

internal fun uiText(english: String, svenska: String): String = if (AppLanguage.swedish) svenska else english

internal fun holeCount(n: Int) = uiText(if (n == 1) "1 hole" else "$n holes", "$n hål")
internal fun roundCount(n: Int) = if (n == 1) uiText("1 round", "1 runda") else uiText("$n rounds", "$n rundor")
internal fun playerSummary(rounds: Int, birdies: Int) = if (rounds == 0) uiText("No finished rounds", "Inga färdigspelade rundor")
    else "${roundCount(rounds)} · $birdies ${if (birdies == 1) "birdie" else "birdies"}"

internal fun Round.scoreDescription(name: String, player: String, at: Int): String {
    val strokes = score(player, at)
    val label = uiText("$name: $strokes strokes on hole ${at + 1}", "$name: $strokes kast på hål ${at + 1}")
    val estimate = if (scores[player]?.getOrNull(at) == null)
        uiText(", estimated, not recorded", ", uppskattat, inte registrerat") else ""
    return "$label, ${scoreName(strokes, course.pars[at])}$estimate"
}

/** Let Material use the same locale without recreating the activity or dropping edits. */
@Composable
internal fun LanguageContent(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val locale = AppLanguage.locale
    val localized = remember(context, configuration, locale) {
        ContextThemeWrapper(context, 0).apply {
            applyOverrideConfiguration(Configuration(configuration).apply { setLocale(locale) })
        }
    }
    CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        content = content
    )
}

@Composable
private fun LanguageChoice(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    FlowRow(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        listOf(false to "English", true to "Svenska").forEach { (sv, label) ->
            val selected = AppLanguage.swedish == sv
            Row(
                Modifier.selectable(selected, role = Role.RadioButton) { AppLanguage.choose(context, sv) }
                    .heightIn(min = 48.dp).padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected, onClick = null,
                    colors = RadioButtonDefaults.colors(selectedColor = Ink, unselectedColor = Quiet))
                Text(label, Modifier.padding(start = 8.dp), color = Ink, fontSize = 16.sp)
            }
        }
    }
}

@Composable
internal fun LanguageSetting(modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = if (expanded) uiText("Expanded", "Utökad") else uiText("Collapsed", "Minimerad") }
                .heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(uiText("App language", "Appspråk"), Modifier.weight(1f), color = Ink, fontSize = 16.sp)
            if (!expanded) Text(uiText("English", "Svenska"), color = Quiet, fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
            Glyph(Mark.Chevron, Quiet, Modifier.size(22.dp).rotate(if (expanded) 180f else 0f))
        }
        if (expanded) LanguageChoice()
    }
}

internal fun tabLabel(tab: String): String = when (tab) {
    "Courses" -> uiText(tab, "Banor")
    "Players" -> uiText(tab, "Spelare")
    "History" -> uiText(tab, "Historik")
    else -> tab
}

// Use localized names only for untouched catalog layouts. Matching and storage use original names.
internal val Course.displayLayout: String get() = layoutLabel(currentLayout)

internal fun Course.layoutLabel(option: CourseLayout): String {
    if (!AppLanguage.swedish || !bundled || option.id != "default") return option.name
    return when (id to option.name) {
        "uppland-sigtuna" to "Main", "uppland-sollentuna" to "Main" -> "Huvudslingan"
        "uppland-balsta" to "Blue 2024" -> "Blå 2024"
        "uppland-bro" to "Bro Main" -> "Bro huvudslinga"
        "uppland-angsjo" to "Main · 5a" -> "Huvudslingan · 5a"
        "uppland-jarva" to "Main 1–18 · short tees" -> "Huvudslingan 1–18 · korta utkast"
        "uppland-jarva" to "18 holes" -> "18 hål"
        "uppland-ultuna" to "Original · without X holes" -> "Original · utan X-hål"
        else -> option.name
    }
}

internal val ChatAccount.displayLabel: String
    get() = when {
        !AppLanguage.swedish -> label
        label.startsWith("ChatGPT account · ") -> "ChatGPT-konto · " + label.substringAfter(" · ")
        label.startsWith("Registration ") -> "Registrering " + label.removePrefix("Registration ")
        else -> label
    }

// Long-lived status messages can outlive a language change. Resolve them at display time.
// Only app-authored messages enter this function. Preserve raw diagnostics.
internal fun retainedMessage(message: String): String {
    if (!AppLanguage.swedish) return message
    return when (message) {
        "No browser available to sign in. Install or enable a browser, then try again." -> "Ingen webbläsare är tillgänglig för inloggning. Installera eller aktivera en webbläsare och försök igen."
        "Cannot open protected ChatGPT credentials" -> "Det går inte att öppna de skyddade inloggningsuppgifterna för ChatGPT"
        "Connection timed out; try again" -> "Anslutningen tog för lång tid. Försök igen."
        "DNS lookup failed; check the connection and try again" -> "DNS-uppslagningen misslyckades. Kontrollera anslutningen och försök igen."
        "Secure connection failed; check the connection and try again" -> "Den säkra anslutningen misslyckades. Kontrollera anslutningen och försök igen."
        "Cannot reach OpenAI; check the connection and try again" -> "Det går inte att nå OpenAI. Kontrollera anslutningen och försök igen."
        "Connection failed; try again" -> "Anslutningen misslyckades. Försök igen."
        "ChatGPT request failed" -> "Begäran till ChatGPT misslyckades"
        "Failed" -> "Misslyckades"
        "Stopped" -> "Stoppad"
        "Sign-in canceled" -> "Inloggningen avbröts"
        "Loading models…" -> "Läser in modeller…"
        "No models available" -> "Inga modeller tillgängliga"
        "Choose a model · GPT-6 Luna unavailable" -> "Välj en modell · GPT-6 Luna är inte tillgänglig"
        "Models loaded" -> "Modellerna har lästs in"
        "Sent" -> "Skickat"
        "Received" -> "Mottaget"
        "Completed" -> "Klart"
        "Continue in browser; return here after sign-in" -> "Fortsätt i webbläsaren och gå tillbaka hit efter inloggningen"
        "Authorization received · return to app to finish" -> "Godkännandet har tagits emot. Gå tillbaka till appen för att slutföra inloggningen."
        "Exchanging sign-in code" -> "Byter in inloggningskoden"
        "Verifying ChatGPT identity" -> "Verifierar ChatGPT-identiteten"
        "Signed in · refresh models" -> "Inloggad · uppdatera modellistan"
        "Signed in · ChatGPT plan permission not enabled" -> "Inloggad · åtkomst via ChatGPT-abonnemanget är inte aktiverad"
        "Sign-in timed out; try again" -> "Inloggningen tog för lång tid. Försök igen."
        "Signed out" -> "Utloggad"
        "Signed out locally · remote revocation unconfirmed; disconnect in ChatGPT settings" -> "Utloggad lokalt. Det gick inte att bekräfta att åtkomsten återkallades. Koppla från i ChatGPT-inställningarna."
        "Saved scores could not be opened. The original file is kept." -> "Det gick inte att öppna sparade resultat. Originalfilen finns kvar."
        "Could not save scores. Try again." -> "Det gick inte att spara resultaten. Försök igen."
        "The scorebook could not be transferred. Your current scores were kept." -> "Det gick inte att överföra resultatboken. Dina nuvarande resultat finns kvar."
        "Export snapshot is unavailable. Export again." -> "Exportkopian är inte tillgänglig. Exportera igen."
        "Could not write this file. Choose another destination." -> "Det gick inte att skriva filen. Välj en annan plats."
        "Scorebook exported." -> "Resultatboken har exporterats."
        "Could not open this scorebook. Choose the file again." -> "Det gick inte att öppna resultatboken. Välj filen igen."
        "Scores changed during review. Cancel and select the file again for a current review." -> "Resultaten ändrades under granskningen. Avbryt och välj filen igen för att se aktuella resultat."
        "Scores changed during review. Review the file again." -> "Resultaten ändrades under granskningen. Granska filen igen."
        "Scorebook restored." -> "Resultatboken har återställts."
        "Scorebook exceeds the 24 MB restore limit." -> "Resultatboken överskrider gränsen på 24 MB för återställning."
        "Invalid draft photo name." -> "Ogiltigt namn på en utkastbild."
        "A draft photo is missing. Remove or replace it before exporting." -> "En utkastbild saknas. Ta bort eller ersätt den före export."
        "A draft photo exceeds the 4 MB export limit." -> "En utkastbild överskrider gränsen på 4 MB för export."
        "Unsupported scorebook archive." -> "Resultatbokens arkivformat stöds inte."
        "Invalid scorebook number." -> "Ogiltigt tal i resultatboken."
        "Duplicate recorded holes." -> "Samma hål har registrerats flera gånger."
        "Invalid scorebook object." -> "Ogiltigt objekt i resultatboken."
        "Invalid scorebook list." -> "Ogiltig lista i resultatboken."
        "Invalid scorebook text." -> "Ogiltig text i resultatboken."
        "Invalid scorebook flag." -> "Ogiltig markering i resultatboken."
        "Invalid empty score." -> "Ogiltigt tomt resultat."
        "Draft photos do not match the scorebook." -> "Utkastbilderna matchar inte resultatboken."
        "A draft photo exceeds the 4 MB restore limit." -> "En utkastbild överskrider gränsen på 4 MB för återställning."
        "Invalid draft photo." -> "Ogiltig utkastbild."
        "Missing or duplicate scorebook identities." -> "Ett ID saknas eller förekommer flera gånger i resultatboken."
        "Missing course identity." -> "Banans ID saknas."
        "A saved course has no name." -> "En sparad bana saknar namn."
        "Invalid course pars." -> "Ogiltiga parvärden för banan."
        "Invalid layout pars." -> "Ogiltiga parvärden för slingan."
        "A round refers to an unknown player." -> "En runda hänvisar till en okänd spelare."
        "Invalid round hole." -> "Ogiltigt hål i rundan."
        "Invalid round scores." -> "Ogiltiga resultat i rundan."
        "A recorded hole is missing scores." -> "Ett registrerat hål saknar resultat."
        "A completed round has unplayed holes." -> "En färdigspelad runda har ospelade hål."
        "Invalid par changes." -> "Ogiltiga parändringar."
        "Invalid player-entry position." -> "Ogiltig startposition för spelaren."
        "Invalid joining players." -> "Ogiltiga nytillkomna spelare."
        "The active round is already finished." -> "Den pågående rundan är redan avslutad."
        "Invalid saved player selection." -> "Ogiltigt sparat spelarval."
        "Invalid draft photos." -> "Ogiltiga utkastbilder."
        "Scorebook exceeds the 24 MB export limit." -> "Resultatboken överskrider gränsen på 24 MB för export."
        else -> message
    }
}
