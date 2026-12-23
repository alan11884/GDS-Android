package com.gds.movil

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.google.gson.JsonParser

private val quoteBlue = Color(0xFF7DB8F7)
internal val followUpStates = setOf("pendiente", "validada_proyectista", "rechazada_proyectista")

private data class QuoteSummary(
    val ready: Int, val pending: List<ModuleRow>, val total: Int, val approved: Int, val followUp: Int
)

// A missing local quote does not establish whether a proposal exists on the server.
private fun summarizeDownloads(rows: List<ModuleRow>): QuoteSummary {
    val ready = mutableListOf<ModuleRow>()
    val linked = mutableSetOf<Long>()
    var total = 0
    var approved = 0
    var followUp = 0
    for (row in rows) {
        if (row.module != "levantamientos" && row.module != "cotizaciones") continue
        val data = JsonParser.parseString(row.payload).asJsonObject
        val status = data["status"]?.takeIf { it.isJsonPrimitive }?.asString
        if (row.module == "levantamientos") {
            if (status == "apto") ready.add(row)
        } else {
            total++
            data["site_survey_id"]?.takeIf { it.isJsonPrimitive }?.asString?.toLongOrNull()?.let { linked.add(it) }
            if (status == "validada_admin") approved++
            if (status in followUpStates) followUp++
        }
    }
    return QuoteSummary(ready.size, ready.filterNot { it.id in linked }, total, approved, followUp)
}

@Composable
internal fun QuoteHero(title: String, subtitle: String, action: (() -> Unit)? = null) {
    GdsHeader(title, subtitle, role = if (action == null) "Cotizador" else null) {
        if (action != null) GdsButton(onClick = action) {
            Text("Ver cotizaciones")
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 8.dp).size(18.dp))
        }
    }
}

private data class QuoteMetric(val label: String, val count: Int, val icon: ImageVector, val color: Color)

@Composable
private fun QuoteMetrics(summary: QuoteSummary, home: Boolean) {
    val metrics = buildList {
        if (home) {
            add(QuoteMetric("Aptos para cotizar", summary.ready, Icons.Default.Check, quoteBlue))
            add(QuoteMetric("Sin propuesta local", summary.pending.size, Icons.Default.DateRange, Gold))
        }
        add(QuoteMetric(if (home) "Cotizaciones" else "Total", summary.total, Icons.AutoMirrored.Filled.List, quoteBlue))
        add(QuoteMetric("Aprobadas", summary.approved, Icons.Default.CheckCircle, Emerald))
        if (!home) add(QuoteMetric("Seguimiento", summary.followUp, Icons.Default.Refresh, Gold))
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val cols = when {
            !home && maxWidth >= 306.dp * scale -> 3
            !home -> 1
            maxWidth >= 640.dp * scale -> 4
            maxWidth >= 284.dp * scale -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            metrics.chunked(cols).forEach { line ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    line.forEach { metric ->
                        MetricTile(metric.label, metric.count, metric.icon, metric.color,
                            Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
internal fun QuotePanel(modifier: Modifier, current: String, rows: List<ModuleRow>,
                        reports: List<CachedReport>, navigate: (String) -> Unit, openReport: (CachedReport) -> Unit) {
    val section = operationalSections.firstOrNull { it.key == current } ?: return
    val summary = remember(rows) { summarizeDownloads(rows) }
    val records = remember(current, rows) { rows.filter { it.module == current } }
    val count = if (current == "Reportes") reports.size else records.size
    key(current) {
        val renderList = panelList(if (current == "Inicio") "levantamientos" else current,
            if (current == "Inicio") summary.pending else records, reports,
            empty = if (current == "Inicio") "Sin pendientes visibles en el teléfono." else "Sin registros descargados para esta cuenta.",
            reportCard = { report ->
                PanelRecordRow(current, report.cliente ?: "Reporte técnico",
                    listOfNotNull("#${report.id}", report.tipoServicio, report.fecha).joinToString("  ·  "),
                    report.status, open = { openReport(report) }, quoting = true)
            },
            moduleCard = { PanelRecord(it, quoting = true) })
        CompactGrid(modifier) {
            if (current == "Inicio") {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuoteHero("Panel de Cotizador", "Resumen de levantamientos y propuestas descargados en este teléfono.") {
                            navigate("cotizaciones")
                        }
                        SectionBar("Resumen de cotizaciones", 1)
                        QuoteMetrics(summary, home = true)
                        SectionBar("Pendientes de cotización", 2) { AdminTag(summary.pending.size.toString(), Gold) }
                    }
                }
                renderList()
                item(span = { GridItemSpan(maxLineSpan) }) {
                    OutlinedButton(onClick = { navigate("levantamientos") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(10.dp)) {
                        Text("Ver todos los Site Surveys")
                    }
                }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    if (current == "cotizaciones") Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuoteHero("Mis cotizaciones", "Presupuestos y propuestas disponibles en el teléfono")
                        QuoteMetrics(summary, home = false)
                    } else QuoteHero(section.title, "$count registros locales")
                }
                renderList()
            }
        }
    }
}
