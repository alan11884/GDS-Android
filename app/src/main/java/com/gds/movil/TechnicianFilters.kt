package com.gds.movil

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.gson.JsonParser
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private const val PREVIEW_SIZE = 5
private val dateFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val marks = Regex("\\p{M}+")
internal fun searchable(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace(marks, "").lowercase()

internal data class FieldEntry<T>(val record: T, val id: Long, val status: String,
                                 val date: String, val text: String)

internal fun indexReport(report: CachedReport) = FieldEntry(
    report, report.id, report.status.orEmpty(), report.fecha.orEmpty().take(10),
    searchable(listOfNotNull(report.cliente, report.tipoServicio).joinToString(" "))
)

internal fun indexSurvey(row: ModuleRow): FieldEntry<ModuleRow> {
    val fields = JsonParser.parseString(row.payload).asJsonObject
    fun value(key: String) = fields[key]?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    return FieldEntry(row, row.id, value("status"), value("fecha").take(10),
        searchable(value("cliente_nombre") + " " + value("titulo_proyecto")))
}

internal data class FieldFilter(val search: String = "", val status: String? = null, val date: String = "") {
    val active get() = search.isNotBlank() || status != null || date.isNotEmpty()

    fun <T> matches(entries: List<FieldEntry<T>>): List<FieldEntry<T>> {
        if (!active) return entries
        val term = searchable(search.trim())
        return entries.filter {
            (status == null || status == it.status) && (date.isEmpty() || date == it.date) &&
                (term.isEmpty() || it.text.contains(term) ||
                    if (term.startsWith("#")) it.id.toString() == term.drop(1)
                    else it.id.toString().contains(term))
        }
    }
}

internal fun <T> visibleEntries(entries: List<T>, expanded: Boolean) =
    if (expanded) entries else entries.take(PREVIEW_SIZE)

private fun dateLabel(date: String) = if (date.isBlank()) "Cualquier fecha"
    else LocalDate.parse(date).format(dateFormat)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FieldFilterDialog(spec: FilterSpec, options: List<String>, filter: FieldFilter,
                              dismiss: () -> Unit, apply: (FieldFilter) -> Unit) {
    var query by rememberSaveable { mutableStateOf(filter.search) }
    var status by rememberSaveable { mutableStateOf(filter.status) }
    var date by rememberSaveable { mutableStateOf(filter.date) }
    var menu by remember { mutableStateOf(false) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { SectionBar("Filtrar ${spec.title}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ReportInput(spec.hint, query, true, singleLine = true, icon = Icons.Default.Search) { query = it }
                if (spec.category != null) Box {
                    OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.small) {
                        Text(status?.let { adminLabel(it) } ?: spec.category, Modifier.weight(1f))
                        Icon(Icons.Default.ArrowDropDown, null)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(spec.category) }, onClick = { status = null; menu = false })
                        options.forEach { option ->
                            DropdownMenuItem(text = { Text(adminLabel(option)) }, onClick = { status = option; menu = false })
                        }
                    }
                }
                if (spec.hasDate) OutlinedButton(onClick = { calendar = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.small) {
                    Text(dateLabel(date), Modifier.weight(1f))
                    Icon(Icons.Default.DateRange, null)
                }
                if (date.isNotEmpty()) TextButton(onClick = { date = "" }) { Text("Quitar fecha") }
                TextButton(onClick = { apply(FieldFilter()) }) { Text("Limpiar filtros") }
            }
        },
        confirmButton = { Button(onClick = { apply(FieldFilter(query.trim(), status, date)) }) { Text("Aplicar") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancelar") } }
    )
    if (calendar) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = date.takeIf { it.isNotEmpty() }
            ?.let { LocalDate.parse(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() })
        DatePickerDialog(onDismissRequest = { calendar = false }, confirmButton = {
            TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                picker.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }
                calendar = false
            }) { Text("Aceptar") }
        }, dismissButton = { TextButton(onClick = { calendar = false }) { Text("Cancelar") } }) {
            DatePicker(state = picker)
        }
    }
}

internal class FieldResults<T>(
    val matches: List<FieldEntry<T>>, val expanded: Boolean, val filter: FieldFilter,
    val edit: () -> Unit, val clear: () -> Unit, val toggle: () -> Unit
)

@Composable
internal fun <T> rememberFieldResults(entries: List<FieldEntry<T>>, spec: FilterSpec): FieldResults<T> {
    var search by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var date by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val filter = FieldFilter(search, status, date)
    val matches = remember(entries, filter) { filter.matches(entries) }
    fun applyFilter(next: FieldFilter) {
        search = next.search
        status = next.status
        date = next.date
        expanded = false
        editing = false
    }
    if (editing) {
        val options = remember(entries) { entries.map { it.status }.distinct().sorted() }
        FieldFilterDialog(spec, options, filter, { editing = false }, ::applyFilter)
    }
    return FieldResults(matches, expanded, filter, { editing = true },
        { applyFilter(FieldFilter()) }, { expanded = !expanded })
}

internal fun <T> LazyGridScope.fieldResults(
    prefix: String, results: FieldResults<T>, empty: String, render: @Composable (T) -> Unit
) {
    fieldControls(prefix, results, empty)
    items(visibleEntries(results.matches, results.expanded), key = { "$prefix-${it.id}" }) { render(it.record) }
    fieldToggle(prefix, results)
}

internal fun LazyGridScope.fieldControls(prefix: String, results: FieldResults<*>, empty: String) {
    val count = results.matches.size
    val visible = visibleEntries(results.matches, results.expanded)
    item(key = "$prefix-controls", span = { GridItemSpan(maxLineSpan) }) {
        Column(Modifier.fillMaxWidth().background(sectionHeader, MaterialTheme.shapes.small)
            .border(1.dp, sectionBorder, MaterialTheme.shapes.small).padding(start = 11.dp, end = 5.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${visible.size} de $count", Modifier.weight(1f),
                    color = AdminMuted, style = MaterialTheme.typography.labelLarge)
                if (results.expanded && count > PREVIEW_SIZE) {
                    TextButton(onClick = results.toggle) { Text("Ver menos") }
                }
                FilledTonalButton(onClick = results.edit, shape = MaterialTheme.shapes.small,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (results.filter.active) Sky else MaterialTheme.colorScheme.primaryContainer,
                        contentColor = if (results.filter.active) Night else Sky)) {
                    Icon(Icons.Default.Search, null, Modifier.size(19.dp))
                    Text("Filtros", Modifier.padding(start = 5.dp))
                }
            }
            if (results.filter.active) Row(verticalAlignment = Alignment.CenterVertically) {
                val description = with(results.filter) {
                    listOfNotNull(search.takeIf { it.isNotBlank() }, status?.let { adminLabel(it) },
                        date.takeIf { it.isNotBlank() }?.let { dateLabel(it) }).joinToString(" · ")
                }
                Text(description, Modifier.weight(1f), color = Sky, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                IconButton(onClick = results.clear) { Icon(Icons.Default.Close, "Limpiar filtros") }
            }
        }
    }
    if (count == 0) item(key = "$prefix-empty", span = { GridItemSpan(maxLineSpan) }) {
        EmptyRecords(if (results.filter.active) "Sin coincidencias. Cambia o limpia los filtros." else empty)
    }
}

internal fun LazyGridScope.fieldToggle(prefix: String, results: FieldResults<*>) {
    val count = results.matches.size
    if (count > PREVIEW_SIZE) item(key = "$prefix-toggle", span = { GridItemSpan(maxLineSpan) }) {
        FilledTonalButton(onClick = results.toggle, shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(if (results.expanded) "Mostrar solo $PREVIEW_SIZE" else "Ver más (${count - PREVIEW_SIZE})")
            Icon(if (results.expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
        }
    }
}
