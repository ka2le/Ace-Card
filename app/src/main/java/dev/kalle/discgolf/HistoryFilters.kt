package dev.kalle.discgolf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Anchored like the layout picker; choices toggle immediately and the menu stays open. */
@Composable fun HistoryFilter(title: String, choices: List<HistoryChoice>, selected: List<String>, search: String, searchChange: (String) -> Unit, modifier: Modifier = Modifier,
    together: Boolean? = null, onOpen: () -> Unit = {}, onClear: () -> Unit = {},
    change: (List<String>) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val list = rememberScrollState()
    LaunchedEffect(search) { list.scrollTo(0) }
    val selectedNames = choices.filter { it.id in selected }.joinToString { it.name }
    Box(modifier) {
        Row(Modifier.fillMaxWidth().clip(Soft).background(if (selected.isEmpty()) Panel else DiscTop)
            .clickable(role = Role.Button) { onOpen(); expanded = true }
            .semantics { contentDescription = (if (AppLanguage.swedish) "Filtrera ${title.lowercase()}: ${selectedNames.ifBlank { "Alla" }}" else "Filter $title: ${selectedNames.ifBlank { "All" }}") }
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (selected.isEmpty() || (together != null && selected.size > 1)) title else "$title (${selected.size})",
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                if (together != null && selected.size > 1) Text(
                    if (together) uiText("All ${selected.size}", "Alla ${selected.size}") else uiText("Any of ${selected.size}", "Någon av ${selected.size}"),
                    fontSize = 15.sp)
            }
            Glyph(Mark.Chevron, Ink, Modifier.padding(start = 4.dp).size(16.dp))
        }
        DropdownMenu(expanded, { expanded = false }, Modifier.widthIn(min = 280.dp, max = 360.dp).heightIn(max = 420.dp),
            shape = Soft, containerColor = Plate) {
            SearchField(search, searchChange, (if (AppLanguage.swedish) "Sök ${title.lowercase()}" else "Search ${title.lowercase()}"), Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 4.dp))
            val matching = choices.filter { it.searchable.contains(search.trim(), ignoreCase = true) }
            Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(list)) {
                if (matching.isEmpty()) Text(if (choices.isEmpty()) (if (AppLanguage.swedish) "Inga ${title.lowercase()} i historiken" else "No ${title.lowercase()} in history") else uiText("No matches", "Inga träffar"), Modifier.padding(16.dp), color = Quiet)
                matching.forEach { choice ->
                    val checked = choice.id in selected
                    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                        change(if (checked) selected - choice.id else selected + choice.id)
                    }.heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked, onCheckedChange = null)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(choice.name, fontSize = 18.sp)
                            if (choice.detail.isNotBlank()) Text(choice.detail, fontSize = 14.sp, color = Quiet)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                if (selected.isNotEmpty()) QuietAction((if (AppLanguage.swedish) "Rensa valet av ${title.lowercase()}" else "Clear ${title.lowercase()}")) { onClear(); change(emptyList()) }
                else Spacer(Modifier.weight(1f))
                QuietAction(uiText("Done", "Klar")) { expanded = false }
            }
        }
    }
}
