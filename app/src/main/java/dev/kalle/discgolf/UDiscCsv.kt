package dev.kalle.discgolf

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import java.util.UUID

private fun udiscName(value: String) = value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
private fun udiscId(value: String) = "udisc-" + UUID.nameUUIDFromBytes(value.toByteArray(Charsets.UTF_8))

data class UDiscImportPlan(val before: Book, val after: Book, val rounds: List<Round>, val duplicates: Int, val problems: List<String>) {
    val newCourses = after.courses.filter { c -> before.courses.none { it.id == c.id } }
    val newPlayers = after.players.filter { p -> before.players.none { it.id == p.id } }
    val newLayouts = after.courses.flatMap { c ->
        val old = before.courses.firstOrNull { it.id == c.id }
        if (old == null) emptyList() else c.availableLayouts.filter { l -> old.availableLayouts.none { it.id == l.id } }.map { c.name to it }
    }
}

/** UDisc's personal scorecard export, with one Par row and one row per player per round.
 * No network requests or guessed pars/coordinates. The entire merge is staged before the book write.
 */
object UDiscCsv {
    const val MAX_BYTES = 8 * 1024 * 1024
    private data class CsvRow(val line: Int, val cells: List<String>)
    private data class Key(val course: String, val layout: String, val date: String)
    private data class Entry(val row: CsvRow, val course: String, val layout: String, val started: Long, val key: Key)
    private val dateFormats = listOf("uuuu-MM-dd HHmm", "uuuu-MM-dd HH:mm", "uuuu-MM-dd HH:mm:ss", "uuuu-MM-dd HHmmss")
        .map { DateTimeFormatter.ofPattern(it, Locale.ROOT).withResolverStyle(ResolverStyle.STRICT) }
    private val offsetFormats = listOf("uuuu-MM-dd HHmmXX", "uuuu-MM-dd HHmmXXX", "uuuu-MM-dd HH:mmXX", "uuuu-MM-dd HH:mmXXX")
        .map { DateTimeFormatter.ofPattern(it, Locale.ROOT).withResolverStyle(ResolverStyle.STRICT) }

    fun read(input: InputStream): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(out.size() + count <= MAX_BYTES) { uiText("CSV exceeds the 8 MB import limit. Export fewer rounds and try again.", "CSV-filen överskrider gränsen på 8 MB för import. Exportera färre rundor och försök igen.") }
            out.write(buffer, 0, count)
        }
        val bytes = out.toByteArray()
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
        } catch (e: java.nio.charset.CharacterCodingException) {
            throw IllegalArgumentException((if (AppLanguage.swedish) "CSV-filen använder inte UTF-8. Exportera den direkt från UDisc eller spara den som en CSV-fil i UTF-8. (${e.message})" else "This CSV is not UTF-8. Export it directly from UDisc or save it as UTF-8 CSV. (${e.message})"), e)
        }
    }

    fun plan(text: String, before: Book, zone: ZoneId = ZoneId.systemDefault()): UDiscImportPlan {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { uiText("CSV exceeds the 8 MB import limit.", "CSV-filen överskrider gränsen på 8 MB för import.") }
        val clean = text.removePrefix("\uFEFF")
        val delimiter = if (clean.lineSequence().firstOrNull().orEmpty().count { it == ';' } > clean.lineSequence().firstOrNull().orEmpty().count { it == ',' }) ';' else ','
        val rows = csv(clean, delimiter)
        require(rows.isNotEmpty()) { uiText("This CSV is empty. Choose a UDisc scorecard export.", "CSV-filen är tom. Välj ett exporterat scorekort från UDisc.") }
        fun header(value: String) = value.trim().lowercase(Locale.ROOT).replace(Regex("[ _-]"), "")
        val headers = rows.first().cells.dropLastWhile { it.isBlank() }.map(::header)
        require(headers.distinct().size == headers.size) { uiText("CSV has repeated column names.", "Flera kolumner i CSV-filen har samma namn.") }
        val dateColumn = if ("startdate" in headers) "startdate" else "date"
        val required = listOf("playername", "coursename", "layoutname", dateColumn, "total")
        require(headers.containsAll(required)) { uiText("Choose UDisc's round/scorecard CSV export. Required columns: PlayerName, CourseName, LayoutName, StartDate (or Date), Total and Hole1…", "Välj en CSV-fil med rundor eller scorekort från UDisc. Obligatoriska kolumner: PlayerName, CourseName, LayoutName, StartDate (eller Date), Total och Hole1…") }
        val holes = headers.mapIndexedNotNull { i, h -> Regex("hole(\\d+)").matchEntire(h)?.groupValues?.get(1)?.toIntOrNull()?.let { it to i } }.sortedBy { it.first }
        require(holes.size in 1..36 && holes.map { it.first } == (1..holes.size).toList()) { uiText("CSV must contain consecutive Hole1–HoleN columns, with 1–36 holes.", "CSV-filen måste innehålla kolumnerna Hole1–HoleN i följd, med 1–36 hål.") }
        fun CsvRow.value(column: String) = cells.getOrNull(headers.indexOf(column)).orEmpty().trim()
        fun CsvRow.values() = holes.map { cells[it.second].trim() }
        fun number(raw: String, range: IntRange, description: String): Int = raw.toIntOrNull()?.takeIf { it in range }
            ?: throw IllegalArgumentException((if (AppLanguage.swedish) "$description är ogiltigt ($raw)." else "$description is invalid ($raw)."))
        val problems = mutableListOf<String>()
        val entries = rows.drop(1).mapNotNull { source ->
            try {
                require(source.cells.size > required.maxOf { headers.indexOf(it) } && source.cells.drop(headers.size).all { it.isBlank() }) {
                    (if (AppLanguage.swedish) "Oväntat antal kolumner (${source.cells.size})." else "Unexpected column count (${source.cells.size}).")
                }
                val row = source.copy(cells = source.cells.take(headers.size).let { it + List((headers.size - it.size).coerceAtLeast(0)) { "" } })
                val course = row.value("coursename")
                val layout = row.value("layoutname").ifBlank { "Standard" }
                require(course.isNotBlank()) { uiText("Course name is missing.", "Banans namn saknas.") }
                val (started, canonical) = timestamp(row.value(dateColumn), zone)
                Entry(row, course, layout, started, Key(udiscName(course), udiscName(layout), canonical))
            } catch (e: IllegalArgumentException) { problems += (if (AppLanguage.swedish) "Rad ${source.line}: ${e.message}" else "Line ${source.line}: ${e.message}"); null }
        }
        val courses = before.courses.toMutableList()
        val players = before.players.toMutableList()
        val added = mutableListOf<Round>()
        val knownIds = before.rounds.map { it.id }.toMutableSet()
        before.active?.let { knownIds.add(it.id) }
        var duplicates = 0
        // New courses use their newest exported pars; older rounds retain their own snapshots.
        entries.groupBy { it.key }.values.sortedByDescending { it.first().started }.forEach { group ->
            val entry = group.first()
            val key = entry.key
            val roundId = udiscId("round\u0000${key.course}\u0000${key.layout}\u0000${key.date}")
            if (roundId in knownIds) { duplicates++; return@forEach }
            try {
                val parRows = group.filter { it.row.value("playername").equals("Par", ignoreCase = true) }
                val scoreRows = group.filterNot { it in parRows }.map { it.row }.distinctBy { it.cells }
                require(scoreRows.isNotEmpty()) { uiText("No player scores.", "Spelarresultat saknas.") }
                val matchingCourses = courses.filter { udiscName(it.name) == key.course }
                require(matchingCourses.size <= 1) { uiText("Several saved courses have this name. Rename them to distinguish them, then import again.", "Flera sparade banor har det här namnet. Ge dem olika namn och importera igen.") }
                val saved = matchingCourses.singleOrNull()
                val matchingLayouts = saved?.availableLayouts.orEmpty().filter { udiscName(it.name) == key.layout }
                require(matchingLayouts.size <= 1) { uiText("Several saved layouts have this name. Rename them to distinguish them, then import again.", "Flera sparade slingor har det här namnet. Ge dem olika namn och importera igen.") }
                val savedLayout = matchingLayouts.singleOrNull()
                val exportedPars = parRows.map { p ->
                    val cells = p.row.values()
                    val count = cells.indexOfLast { it.isNotBlank() && it != "0" } + 1
                    require(count > 0) { uiText("Par row has no hole pars.", "Raden Par saknar parvärden för hålen.") }
                    val pars = cells.take(count).mapIndexed { i, raw -> number(raw, 1..9, (if (AppLanguage.swedish) "Par för hål ${i + 1}" else "Par for hole ${i + 1}")) }
                    p.row.value("total").takeIf { it.isNotBlank() }?.let { require(number(it, 1..324, uiText("Par total", "Totalt par")) == pars.sum()) { uiText("Par total does not match the holes.", "Totalt par stämmer inte med hålens parvärden.") } }
                    pars
                }.distinct()
                require(exportedPars.size <= 1) { uiText("Conflicting par rows for this date and layout.", "Parraderna för samma datum och slinga skiljer sig åt.") }
                val pars = exportedPars.singleOrNull() ?: savedLayout?.takeIf { it.parsVerified }?.pars
                    ?: throw IllegalArgumentException(uiText("No per-hole pars. Include the Par row from UDisc, or first create and check this course/layout in Ace Card.", "Parvärden per hål saknas. Ta med raden Par från UDisc eller skapa och kontrollera banan och slingan i AceCard först."))
                require(pars.size <= holes.size) { uiText("The saved layout has more holes than this CSV. Include the correct Par row from UDisc.", "Den sparade slingan har fler hål än CSV-filen. Ta med rätt parrad från UDisc.") }
                val names = scoreRows.map { it.value("playername") }
                require(names.all { it.isNotBlank() }) { uiText("A player name is missing.", "Ett spelarnamn saknas.") }
                require(names.map(::udiscName).distinct().size == names.size) { uiText("Several players have the same name or conflicting scores. Give them distinct names in UDisc and export again.", "Flera spelare har samma namn eller motstridiga resultat. Ge dem olika namn i UDisc och exportera igen.") }
                val scores = scoreRows.map { row ->
                    val raw = row.values()
                    require(raw.drop(pars.size).all { it.isBlank() || it == "0" || it == "-" }) { (if (AppLanguage.swedish) "Det finns resultat efter slingans ${pars.size} hål." else "Scores extend beyond this layout's ${pars.size} holes.") }
                    val values = List(pars.size) { i ->
                        val v = raw.getOrElse(i) { "" }
                        if (v.isBlank() || v in listOf("-", "–", "—", "0")) null else number(v, 1..30, (if (AppLanguage.swedish) "Rad ${row.line}, hål ${i + 1}" else "Line ${row.line}, hole ${i + 1}"))
                    }
                    require(values.any { it != null }) { (if (AppLanguage.swedish) "${row.value("playername")} har inte spelat något hål." else "${row.value("playername")} has no played holes.") }
                    row.value("total").takeIf { it.isNotBlank() }?.let {
                        require(number(it, 1..1080, (if (AppLanguage.swedish) "Rad ${row.line}, totalt" else "Line ${row.line}, total")) == values.filterNotNull().sum()) {
                            (if (AppLanguage.swedish) "Rad ${row.line}: summan stämmer inte med hålresultaten. Markeringar för strukna hål kan inte återskapas. Rätta resultaten eller summan i CSV-filen och försök igen." else "Line ${row.line}: total differs from the hole scores; scratched-hole placeholders cannot be reconstructed. Correct the CSV scores/total and try again.")
                        }
                    }
                    values
                }
                val roster = names.map { name ->
                    val matches = players.filter { udiscName(it.name) == udiscName(name) }
                    require(matches.size <= 1) { (if (AppLanguage.swedish) "Flera sparade spelare heter $name. Ge dem olika namn och importera igen." else "Several saved players are named $name. Rename them to distinguish them, then import again.") }
                    matches.singleOrNull() ?: Player(name = name)
                }
                val ended = scoreRows.mapNotNull { row ->
                    row.value("enddate").takeIf { it.isNotBlank() }?.let { raw ->
                        timestamp(raw, zone).first.also { require(it >= entry.started) { uiText("End date is earlier than the start date.", "Slutdatum är före startdatum.") } }
                    }
                }.maxOrNull() ?: entry.started
                // All validation precedes mutations, so rejected rounds cannot leave empty courses/players.
                var course = saved ?: Course(name = entry.course, layout = entry.layout, pars = pars)
                val layout = savedLayout ?: CourseLayout(name = entry.layout, pars = pars,
                    id = if (saved == null) course.layoutId else newId())
                if (saved != null && savedLayout == null) {
                    course = saved.copy(layouts = saved.availableLayouts + layout)
                    courses[courses.indexOf(saved)] = course
                } else if (saved == null) courses += course
                roster.filter { p -> players.none { it.id == p.id } }.forEach { players += it }
                val snapshot = course.selectingLayout(layout.id).copy(pars = pars, parsVerified = true)
                val recorded = pars.indices.filter { i -> scores.all { it[i] != null } }.toSet()
                added += Round(id = roundId, course = snapshot, players = roster.map { it.id },
                    scores = roster.mapIndexed { i, p -> p.id to scores[i] }.toMap(), recorded = recorded,
                    hole = recorded.lastOrNull() ?: 0, started = entry.started,
                    finished = if (recorded.size == pars.size) ended else null, assumeCurrentPar = false)
                knownIds += roundId
            } catch (e: IllegalArgumentException) { problems += (if (AppLanguage.swedish) "${entry.course} · ${entry.layout} · ${entry.row.value(dateColumn)} (rad ${entry.row.line}): ${e.message}" else "${entry.course} · ${entry.layout} · ${entry.row.value(dateColumn)} (line ${entry.row.line}): ${e.message}") }
        }
        val after = if (added.isEmpty()) before else before.copy(courses = courses, players = players, rounds = (before.rounds + added).sortedBy { it.started })
        return UDiscImportPlan(before, after, added.sortedByDescending { it.started }, duplicates, problems)
    }

    private fun timestamp(value: String, zone: ZoneId): Pair<Long, String> {
        runCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull()?.let { return it.toEpochMilli() to it.toString() }
        offsetFormats.firstNotNullOfOrNull { runCatching { OffsetDateTime.parse(value, it).toInstant() }.getOrNull() }
            ?.let { return it.toEpochMilli() to it.toString() }
        val local = runCatching { LocalDateTime.parse(value) }.getOrNull()
            ?: dateFormats.firstNotNullOfOrNull { runCatching { LocalDateTime.parse(value, it) }.getOrNull() }
            ?: runCatching { LocalDate.parse(value).atStartOfDay() }.getOrNull()
            ?: throw IllegalArgumentException((if (AppLanguage.swedish) "Okänt datumformat för ”$value”. Använd ÅÅÅÅ-MM-DD ttmm med valfri tidszonsskillnad eller datum och tid i ISO-format." else "Unrecognized date '$value'. Expected YYYY-MM-DD HHmm with an optional timezone offset, or an ISO date/time."))
        return local.atZone(zone).toInstant().toEpochMilli() to local.toString()
    }

    /** RFC 4180 quoting, escaped quotes, CRLF and embedded newlines; diagnostics use physical lines. */
    private fun csv(text: String, delimiter: Char): List<CsvRow> {
        val rows = mutableListOf<CsvRow>()
        var cells = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var closed = false
        var line = 1
        var start = 1
        fun cell() {
            require(cells.size < 128) { (if (AppLanguage.swedish) "Rad $start har för många kolumner." else "Line $start has too many columns.") }
            cells += field.toString(); field.setLength(0); closed = false
        }
        fun row() {
            cell()
            if (cells.any { it.isNotBlank() }) rows += CsvRow(start, cells)
            require(rows.size <= 50000) { uiText("CSV exceeds the 50,000 row limit. Export fewer rounds.", "CSV-filen överskrider gränsen på 50 000 rader. Exportera färre rundor.") }
            cells = mutableListOf()
        }
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c == '"') {
                    if (text.getOrNull(i + 1) == '"') { field.append('"'); i++ }
                    else { quoted = false; closed = true }
                } else { field.append(c); if (c == '\n' || (c == '\r' && text.getOrNull(i + 1) != '\n')) line++ }
            } else when {
                c == delimiter -> cell()
                c == '\r' || c == '\n' -> {
                    row()
                    if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                    line++; start = line
                }
                c == '"' -> { require(field.isEmpty() && !closed) { (if (AppLanguage.swedish) "Oväntat citattecken på rad $line." else "Unexpected quote on line $line.") }; quoted = true }
                else -> { require(!closed || c.isWhitespace()) { (if (AppLanguage.swedish) "Oväntad text efter ett avslutande citattecken på rad $line." else "Unexpected text after a closing quote on line $line.") }; if (!closed) field.append(c) }
            }
            i++
        }
        require(!quoted) { (if (AppLanguage.swedish) "Ett fält på rad $start saknar avslutande citattecken. Exportera CSV-filen igen." else "Unclosed quoted field on line $start. Export the CSV again.") }
        if (field.isNotEmpty() || cells.isNotEmpty() || closed) row()
        return rows
    }
}
