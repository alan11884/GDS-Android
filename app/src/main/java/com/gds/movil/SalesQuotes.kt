package com.gds.movil

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonObject
import com.google.gson.JsonParser

internal data class SalesQuote(
    val id: Long,
    val survey: String?,
    val client: String?,
    val file: String?,
    val monto: String?,
    val obsProyectista: String?,
    val obsAdmin: String?,
    val cotizador: String?,
    val created: String?,
    val status: String?
)

internal data class SalesAptSurvey(
    val id: Long,
    val project: String,
    val client: String,
    val proyectista: String?,
    val cotizador: String?,
    val fecha: String?,
    val hasQuote: Boolean
)

private fun JsonObject.displayValue(key: String): String? =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }

@Composable
internal fun rememberSalesQuotes(rows: List<ModuleRow>): List<SalesQuote> = remember(rows) {
    val surveys = rows.asSequence().filter { it.module == "levantamientos" }.associate {
        val obj = JsonParser.parseString(it.payload).asJsonObject
        it.id to (obj.displayValue("cliente_nombre") to obj.displayValue("cotizador_nombre"))
    }
    rows.asSequence().filter { it.module == "cotizaciones" }.map { row ->
        val fields = JsonParser.parseString(row.payload).asJsonObject
        val survey = fields.displayValue("site_survey_id")
        val surveyInfo = survey?.toLongOrNull()?.let { surveys[it] }
        SalesQuote(
            id = row.id,
            survey = survey,
            client = surveyInfo?.first,
            file = fields.displayValue("archivo_nombre"),
            monto = fields.displayValue("monto"),
            obsProyectista = fields.displayValue("observaciones_proyectista"),
            obsAdmin = fields.displayValue("observaciones_admin"),
            cotizador = surveyInfo?.second,
            created = fields.displayValue("created_at"),
            status = fields.displayValue("status")
        )
    }.toList()
}

@Composable
internal fun rememberSalesAptSurveys(rows: List<ModuleRow>): List<SalesAptSurvey> = remember(rows) {
    val quotedSurveyIds = rows.asSequence()
        .filter { it.module == "cotizaciones" }
        .mapNotNull { JsonParser.parseString(it.payload).asJsonObject.displayValue("site_survey_id")?.toLongOrNull() }
        .toSet()

    rows.asSequence()
        .filter { it.module == "levantamientos" }
        .mapNotNull { row ->
            val fields = JsonParser.parseString(row.payload).asJsonObject
            if (fields.displayValue("status") != "apto") return@mapNotNull null
            val project = fields.displayValue("titulo_proyecto")
                ?: fields.displayValue("cliente_nombre")
                ?: "Levantamiento #${row.id}"
            val client = fields.displayValue("cliente_nombre") ?: "Sin cliente"
            SalesAptSurvey(
                id = row.id,
                project = project,
                client = client,
                proyectista = fields.displayValue("proyectista"),
                cotizador = fields.displayValue("cotizador_nombre"),
                fecha = fields.displayValue("fecha"),
                hasQuote = row.id in quotedSurveyIds
            )
        }
        .sortedWith(compareBy<SalesAptSurvey> { it.hasQuote }.thenBy { !it.cotizador.isNullOrBlank() }.thenByDescending { it.id })
        .toList()
}

internal fun quoteLabel(status: String?) = when (status) {
    "pendiente" -> "Pendiente de revisión"
    "validada_admin" -> "Aprobada"
    "validada_proyectista" -> "Aceptada por proyectista"
    "rechazada_proyectista" -> "Rechazada por proyectista"
    "rechazada_admin" -> "Rechazada por administración"
    else -> adminLabel(status)
}

private fun quoteColor(status: String?) = when (status) {
    "validada_admin" -> Emerald
    "validada_proyectista" -> Sky
    "pendiente" -> Gold
    "rechazada_admin", "rechazada_proyectista" -> Color(0xFFFB8795)
    else -> Lavender
}

@Composable
internal fun SalesQuoteCard(quote: SalesQuote) {
    CompactCard(header = {
        RecordHeader("Cotización #${quote.id}", quoteColor(quote.status)) {
            AdminTag(quoteLabel(quote.status), quoteColor(quote.status))
        }
    }) {
        quote.client?.let { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        val entries = buildList {
            quote.survey?.let { add(DetailEntry("site_survey_id", "Site Survey", "#$it", it)) }
            quote.monto?.let { add(DetailEntry("monto", "Monto", "$$it", it)) }
            quote.cotizador?.let { add(DetailEntry("cotizador_nombre", "Cotizador", it, it)) }
            quote.created?.let { add(DetailEntry("created_at", "Creación", formatRecordValue("created_at", it), it)) }
            quote.file?.let { add(DetailEntry("archivo_nombre", "Archivo", it, it)) }
            quote.obsProyectista?.let { add(DetailEntry("obs_proy", "Obs. proyectista", it, it)) }
            quote.obsAdmin?.let { add(DetailEntry("obs_adm", "Obs. admin", it, it)) }
        }
        if (entries.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            DetailFieldGrid(entries)
        }
        QuoteDownload09(quote.id)
    }
}

@Composable
internal fun SalesAptSurveyCard(survey: SalesAptSurvey) {
    val badgeColor = when {
        !survey.hasQuote && survey.cotizador.isNullOrBlank() -> Gold
        !survey.hasQuote -> Sky
        else -> Emerald
    }
    val badgeText = when {
        !survey.hasQuote && survey.cotizador.isNullOrBlank() -> "Sin asignar"
        !survey.hasQuote -> "Sin cotización"
        else -> "Con cotización"
    }
    CompactCard(header = {
        RecordHeader("Site Survey #${survey.id}", badgeColor) {
            AdminTag(badgeText, badgeColor)
        }
    }) {
        Text(survey.project, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        val entries = buildList {
            add(DetailEntry("cliente_nombre", "Cliente", survey.client, survey.client))
            survey.proyectista?.let { add(DetailEntry("proyectista", "Proyectista", it, it)) }
            add(DetailEntry("cotizador_nombre", "Cotizador", survey.cotizador ?: "Sin asignar", survey.cotizador ?: ""))
            survey.fecha?.let { add(DetailEntry("fecha", "Fecha", formatRecordValue("fecha", it), it)) }
        }
        Spacer(Modifier.height(4.dp))
        DetailFieldGrid(entries)
        Operations09(
            "levantamientos",
            survey.id,
            if (survey.cotizador.isNullOrBlank()) "Asignar cotizador" else "Reasignar cotizador"
        )
    }
}

@Composable
internal fun SalesDistribution(quotes: List<SalesQuote>) {
    val groups = remember(quotes) { quotes.groupingBy { it.status }.eachCount() }
    FormGroup("Cotizaciones comerciales", step = 2, fixed = true) {
        if (quotes.isEmpty()) {
            Text("Aún no hay cotizaciones descargadas.", style = MaterialTheme.typography.bodySmall, color = AdminMuted)
        } else {
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).height(9.dp).clip(RoundedCornerShape(5.dp))) {
                groups.forEach { (status, count) ->
                    Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(quoteColor(status)))
                }
            }
            groups.forEach { (status, count) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(9.dp).background(quoteColor(status), RoundedCornerShape(4.dp)))
                    Text(quoteLabel(status), Modifier.weight(1f), color = AdminMuted, style = MaterialTheme.typography.bodySmall)
                    Text(count.toString(), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun SalesQuotes(modifier: Modifier, rows: List<ModuleRow>) {
    val quotes = rememberSalesQuotes(rows)
    val aptSurveys = rememberSalesAptSurveys(rows)
    val pendingAssign = remember(aptSurveys) { aptSurveys.filter { !it.hasQuote } }

    var mode by rememberSaveable { mutableStateOf("cotizaciones") }
    var statusFilter by rememberSaveable { mutableStateOf("todas") }

    val filteredQuotes = remember(quotes, statusFilter) {
        when (statusFilter) {
            "pendiente" -> quotes.filter { it.status == "pendiente" }
            "proyectista" -> quotes.filter { it.status == "validada_proyectista" }
            "aprobada" -> quotes.filter { it.status == "validada_admin" }
            "rechazada" -> quotes.filter { it.status in listOf("rechazada_proyectista", "rechazada_admin") }
            else -> quotes
        }
    }

    val metrics = remember(quotes, aptSurveys, pendingAssign) {
        listOf(
            Triple("Sites aptos", aptSurveys.size, Sky),
            Triple("Sin cotizar", pendingAssign.size, Gold),
            Triple("Aprobadas", quotes.count { it.status == "validada_admin" }, Emerald)
        )
    }
    val renderQuotes = salesList(filteredQuotes)

    CompactGrid(modifier) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminHero("Gestión de Ventas y Cotizaciones", "${quotes.size} cotizaciones · ${pendingAssign.size} por cotizar", Emerald)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 310.dp * LocalDensity.current.fontScale) {
                        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val icons = listOf(Icons.AutoMirrored.Filled.List, Icons.Default.Refresh, Icons.Default.CheckCircle)
                            metrics.forEachIndexed { index, (label, count, color) ->
                                MetricTile(label, count, icons[index], color, Modifier.weight(1f).fillMaxHeight())
                            }
                        }
                    } else CompactCard {
                        metrics.forEach { (label, count, color) ->
                            Row {
                                Text(label, Modifier.weight(1f))
                                Text(count.toString(), fontWeight = FontWeight.Bold, color = color)
                            }
                        }
                    }
                }

                // Mode switcher
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = mode == "cotizaciones",
                        onClick = { mode = "cotizaciones" },
                        label = { Text("Cotizaciones (${quotes.size})") }
                    )
                    FilterChip(
                        selected = mode == "aptos",
                        onClick = { mode = "aptos" },
                        label = { Text("Aptos para asignar (${aptSurveys.size})") }
                    )
                }

                if (mode == "cotizaciones") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "todas" to "Todas",
                            "pendiente" to "Pendientes",
                            "proyectista" to "Por admin",
                            "aprobada" to "Aprobadas",
                            "rechazada" to "Rechazadas"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = statusFilter == key,
                                onClick = { statusFilter = key },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }
        if (mode == "aptos") {
            if (aptSurveys.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyRecords("No hay Site Surveys aptos para cotizar en este momento.")
                }
            } else {
                items(aptSurveys, key = { "apt_${it.id}" }) { survey ->
                    SalesAptSurveyCard(survey)
                }
            }
        } else {
            renderQuotes()
        }
    }
}
