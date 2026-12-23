package com.gds.movil

import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.*
import com.google.gson.JsonParser

internal data class FilterSpec(
    val title: String, val hint: String,
    val category: String? = "Todos los estados", val hasDate: Boolean = true
)

internal val reportSpec = FilterSpec("reportes", "Folio, cliente o servicio")
internal val surveySpec = FilterSpec("Site Surveys", "Folio, cliente o proyecto")
private val moduleSpecs = mapOf(
    "levantamientos" to surveySpec,
    "cotizaciones" to FilterSpec("cotizaciones", "Folio, Site Survey o archivo"),
    "visitas" to FilterSpec("visitas", "Folio, reporte u hora"),
    "fotograficos" to FilterSpec("fotográficos", "Folio, cliente o servicio", null),
    "memorias" to FilterSpec("memorias", "Folio, cliente o proyecto", null),
    "notificaciones" to FilterSpec("notificaciones", "Título o mensaje", "Todos los niveles"),
    "usuarios" to FilterSpec("usuarios", "Nombre, usuario o perfil", hasDate = false)
)

internal fun indexModule(row: ModuleRow): FieldEntry<ModuleRow> {
    val fields = JsonParser.parseString(row.payload).asJsonObject
    fun value(key: String) = fields[key]?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    val category = when (row.module) {
        "visitas" -> value("estado_documentacion")
        "notificaciones" -> value("level")
        "usuarios" -> when (value("is_active")) {
            "true" -> "activo"
            "false" -> "inactivo"
            else -> ""
        }
        else -> value("status")
    }
    val date = when (row.module) {
        "cotizaciones", "notificaciones" -> value("created_at")
        "memorias" -> value("service_date")
        else -> value("fecha")
    }
    val text = fields.entrySet().filter { it.value.isJsonPrimitive }
        .joinToString(" ") { it.value.asString.replace('_', ' ') }
    return FieldEntry(row, row.id, category, date.take(10), searchable(text))
}

internal fun indexSalesQuote(quote: SalesQuote) = FieldEntry(
    quote, quote.id, quote.status.orEmpty(), quote.created.orEmpty().take(10),
    searchable(listOfNotNull(quote.survey, quote.client, quote.file, quoteLabel(quote.status)).joinToString(" "))
)

@Composable
internal fun salesList(quotes: List<SalesQuote>): LazyGridScope.() -> Unit {
    val results = rememberFieldResults(remember(quotes) { quotes.map(::indexSalesQuote) },
        FilterSpec("cotizaciones", "Folio, cliente, Site Survey o archivo"))
    return { fieldResults("ventas", results, "Sin cotizaciones descargadas para esta cuenta.") { SalesQuoteCard(it) } }
}

@Composable
internal fun panelList(
    module: String, records: List<ModuleRow>, reports: List<CachedReport>,
    empty: String = "Sin registros descargados para esta cuenta.",
    reportCard: @Composable (CachedReport) -> Unit,
    moduleCard: @Composable (ModuleRow) -> Unit
): LazyGridScope.() -> Unit {
    if (module == "Reportes") {
        val results = rememberFieldResults(remember(reports) { reports.map(::indexReport) }, reportSpec)
        return { fieldResults(module, results, empty, reportCard) }
    }
    val spec = moduleSpecs.getValue(module)
    val results = key(module) { rememberFieldResults(remember(records) { records.map(::indexModule) }, spec) }
    return { fieldResults(module, results, empty, moduleCard) }
}

internal fun queueEntry(event: String, report: Long, type: String, detail: String = "") =
    FieldEntry(event, report, type, "", searchable("$type $detail"))

@Composable
internal fun rememberQueueResults(vm: GdsViewModel): FieldResults<String> {
    val entries = remember(vm.closePending, vm.evidencePending, vm.servicePending, vm.pending) {
        buildList {
            vm.closePending.forEach { add(queueEntry(it.payload.event_id, it.reportId, "Cierre")) }
            vm.evidencePending.forEach {
                add(queueEntry(it.payload.event_id, it.reportId, "Evidencia", it.payload.description.orEmpty()))
            }
            vm.servicePending.forEach { add(queueEntry(it.eventId, it.reportId, "Formulario", it.problem)) }
            vm.pending.forEach { add(queueEntry(it.eventId, it.reportId, "Nota", it.note)) }
        }
    }
    return rememberFieldResults(entries, FilterSpec("cola", "Folio, tipo o texto", "Todos los tipos", false))
}
