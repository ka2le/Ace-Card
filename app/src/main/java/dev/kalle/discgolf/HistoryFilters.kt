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
    change: (List<String>) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val list = rememberScrollState()
    LaunchedEffect(search) { list.scrollTo(0) }
    val selectedNames = choices.filter { it.id in selected }.joinToString { it.name }
    Box(modifier) {
        Row(Modifier.fillMaxWidth().clip(Soft).background(if (selected.isEmpty()) Panel else DiscTop)
            .clickable(role = Role.Button) { expanded = true }
            .semantics { contentDescription = "Filter $title: ${selectedNames.ifBlank { "All" }}" }
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title + if (selected.isEmpty()) "" else " (${selected.size})", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Glyph(Mark.Chevron, Ink, Modifier.padding(start = 4.dp).size(16.dp))
        }
        DropdownMenu(expanded, { expanded = false }, Modifier.widthIn(min = 280.dp, max = 360.dp).heightIn(max = 420.dp),
            shape = Soft, containerColor = Plate) {
            Field(search, searchChange, "Search ${title.lowercase()}", Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            val matching = choices.filter { it.searchable.contains(search.trim(), ignoreCase = true) }
            Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(list)) {
                if (matching.isEmpty()) Text(if (choices.isEmpty()) "No ${title.lowercase()} in history" else "No matches", Modifier.padding(16.dp), color = Quiet)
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
                if (selected.isNotEmpty()) QuietAction("Clear ${title.lowercase()}") { change(emptyList()) }
                else Spacer(Modifier.weight(1f))
                QuietAction("Done") { expanded = false }
            }
        }
    }
}
