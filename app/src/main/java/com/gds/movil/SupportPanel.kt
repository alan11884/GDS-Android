package com.gds.movil

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

@Composable
internal fun SupportHero(title: String, subtitle: String, action: (() -> Unit)? = null) {
    GdsHeader(title, subtitle, role = if (action == null) "Soporte técnico" else null) {
        if (action != null) GdsButton(onClick = action) {
            Text("Ver levantamientos")
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 8.dp).size(18.dp))
        }
    }
}

private data class SupportMetric(val destination: String, val title: String, val count: Int)

@Composable
private fun SupportMetrics(metrics: List<SupportMetric>, navigate: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = when {
            maxWidth >= 740.dp * scale -> 4
            maxWidth >= 304.dp * scale -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            metrics.chunked(columns).forEach { group ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.forEach { metric ->
                        val section = adminSections.getValue(metric.destination)
                        MetricTile(metric.title, metric.count, section.icon, section.color,
                            Modifier.weight(1f).fillMaxHeight()) { navigate(metric.destination) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportHeading(title: String, step: Int, more: (() -> Unit)? = null) {
    SectionBar(title, step) {
        if (more != null) TextButton(onClick = more) { Text("Ver todos") }
    }
}

@Composable
private fun SupportReport(report: CachedReport, open: (CachedReport) -> Unit) {
    PanelRecordRow("Reportes", report.cliente ?: "Reporte técnico",
        listOfNotNull("#${report.id}", report.tipoServicio, report.fecha).joinToString("  ·  "),
        report.status, open = { open(report) }, support = true)
}

@Composable
internal fun SupportPanel(modifier: Modifier, current: String, rows: List<ModuleRow>,
                          reports: List<CachedReport>, queued: Int, navigate: (String) -> Unit,
                          openReport: (CachedReport) -> Unit) {
    val section = operationalSections.firstOrNull { it.key == current } ?: return
    val home = current == "Inicio"
    val records = remember(current, rows) {
        val module = if (home) "levantamientos" else current
        rows.filter { it.module == module }
    }
    key(current) {
        if (home) {
            val open = remember(reports) {
                reports.filter { it.status == "asignado" || it.status == "en_progreso" }
            }
            val visits = remember(rows) { rows.count { it.module == "visitas" } }
            val metrics = listOf(
                SupportMetric("levantamientos", "Site Surveys", records.size),
                SupportMetric("Reportes", "Reportes abiertos", open.size),
                SupportMetric("visitas", "Visitas", visits),
                SupportMetric("Cola", "En cola", queued)
            )
            val surveys = rememberFieldResults(remember(records) { records.map(::indexModule) }, surveySpec)
            val services = rememberFieldResults(remember(open) { open.map(::indexReport) }, reportSpec)
            CompactGrid(modifier) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        SupportHero("Panel de soporte técnico", "Levantamientos y servicios disponibles en el teléfono.") {
                            navigate("levantamientos")
                        }
                        SectionBar("Resumen de servicios", 1)
                        SupportMetrics(metrics, navigate)
                        SupportHeading("Levantamientos", 2) { navigate("levantamientos") }
                    }
                }
                fieldResults("survey", surveys, "Sin levantamientos descargados.") { PanelRecord(it, support = true) }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SupportHeading("Reportes abiertos", 3) { navigate("Reportes") }
                }
                fieldResults("report", services, "Sin reportes asignados o en progreso en este teléfono.") {
                    SupportReport(it, openReport)
                }
            }
        } else {
            val count = if (current == "Reportes") reports.size else records.size
            val renderList = panelList(current,
                records, reports,
                reportCard = { SupportReport(it, openReport) },
                moduleCard = { PanelRecord(it, support = true) })
            CompactGrid(modifier) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SupportHero(section.title, if (count == 1) "1 registro local" else "$count registros locales")
                }
                renderList()
            }
        }
    }
}
