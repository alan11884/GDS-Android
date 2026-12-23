package com.gds.movil

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class FieldMetric(val label: String, val number: Int, val icon: ImageVector, val color: Color)

@Composable
private fun FieldMetrics(metrics: List<FieldMetric>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = when {
            width >= 680.dp -> 4
            width >= 286.dp -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            metrics.chunked(columns).forEach { group ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.forEach { item ->
                        MetricTile(item.label, item.number, item.icon, item.color,
                            Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
internal fun FieldHeading(title: String, icon: ImageVector, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun FieldSection(title: String, step: Int, link: String, viewAll: () -> Unit) {
    SectionBar(title, step) {
        TextButton(onClick = viewAll, contentPadding = PaddingValues(horizontal = 4.dp)) { Text(link) }
    }
}

@Composable
private fun FieldReport(report: CachedReport, open: (CachedReport) -> Unit) {
    val status = report.status
    val stacked = LocalDensity.current.fontScale > 1.25f || (status?.length ?: 0) > 14
    val color = adminStatusColor(status)
    val label = when (status) {
        "asignado" -> "Asignado"
        "en_progreso" -> "En progreso"
        "completado" -> "Completado"
        "cancelado" -> "Cancelado"
        else -> adminLabel(status)
    }
    RecordSurface({ open(report) }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(report.cliente ?: "Reporte técnico", Modifier.weight(1f),
                    fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!stacked) AdminTag(label, color)
            }
            if (stacked) AdminTag(label, color)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("#${report.id}", color = Sky, style = MaterialTheme.typography.labelLarge)
                Text(listOfNotNull(report.tipoServicio ?: "Servicio", report.fecha).joinToString(" · "),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = AdminMuted,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Icon(Icons.AutoMirrored.Filled.ArrowForward, "Abrir servicio", Modifier.size(18.dp), tint = Sky)
            }
        }
    }
}

@Composable
internal fun TechnicianPanel(modifier: Modifier, current: String, rows: List<ModuleRow>,
                             reports: List<CachedReport>, navigate: (String) -> Unit,
                             openReport: (CachedReport) -> Unit) {
    val section = operationalSections.firstOrNull { it.key == current } ?: return
    val home = current == "Inicio"
    val records = remember(rows, current) {
        val source = if (home) "levantamientos" else current
        rows.filter { it.module == source }.let{list->if(source=="visitas")list.sortedBy{row->runCatching{val j=com.google.gson.JsonParser.parseString(row.payload).asJsonObject; (j["fecha"]?.takeUnless{it.isJsonNull}?.asString ?: "9999")+" "+(j["hora_inicio"]?.takeUnless{it.isJsonNull}?.asString ?: "")}.getOrDefault("9999")} else list}
    }
    val pending = remember(reports) {
        reports.filter { it.status == "asignado" || it.status == "en_progreso" }
    }
    val completed = remember(reports) { reports.count { it.status == "completado" } }
    val ongoing = remember(pending) { pending.count { it.status == "en_progreso" } }
    key(current) {
        val reportResults = if (home || current == "Reportes") {
            val source = if (home) pending else reports
            rememberFieldResults(remember(source) { source.map(::indexReport) }, reportSpec)
        } else null
        val surveyResults = if (home || current == "levantamientos") {
            rememberFieldResults(remember(records) { records.map(::indexSurvey) }, surveySpec)
        } else null
        CompactGrid(modifier) {
            if (home) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DashboardHeader("Panel de técnico", "Servicios y reportes disponibles en el teléfono.") {
                            navigate("Reportes")
                        }
                        SectionBar("Resumen de servicios", 1)
                        FieldMetrics(listOf(
                            FieldMetric("Servicios asignados", records.size, Icons.AutoMirrored.Filled.List, Sky),
                            FieldMetric("Reportes pendientes", pending.size, Icons.Default.DateRange, Gold),
                            FieldMetric("En progreso", ongoing, Icons.Default.LocationOn, Lavender),
                            FieldMetric("Completados", completed, Icons.Default.CheckCircle, Emerald)
                        ))
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    FieldSection("Reportes pendientes", 2, "Ir a reportes") { navigate("Reportes") }
                }
                fieldResults("pending", requireNotNull(reportResults), "Sin reportes pendientes en este teléfono.") {
                    FieldReport(it, openReport)
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    FieldSection("Servicios asignados", 3, "Ir a Sites") { navigate("levantamientos") }
                }
                fieldResults("assigned", requireNotNull(surveyResults), "Sin levantamientos descargados.") { PanelRecord(it) }
            } else {
                val reportList = current == "Reportes"
                val count = if (reportList) reports.size else records.size
                item(span = { GridItemSpan(maxLineSpan) }) {
                    if (reportList) DashboardHeader("Mis reportes",
                        "$count en total  ·  ${pending.size} pendientes  ·  $completed completados")
                    else DashboardHeader(section.title,
                        if (count == 1) "1 registro en el teléfono" else "$count registros en el teléfono")
                }
                if(current=="levantamientos")item(span={GridItemSpan(maxLineSpan)}){CreateSurvey10()}
                when {
                    reportResults != null -> fieldResults("report", reportResults, "Sin reportes descargados.") {
                        FieldReport(it, openReport)
                    }
                    surveyResults != null -> fieldResults("survey", surveyResults, "Sin levantamientos descargados.") {
                        PanelRecord(it)
                    }
                    count == 0 -> item(span = { GridItemSpan(maxLineSpan) }) {
                        EmptyRecords("Sin registros descargados para esta cuenta.")
                    }
                    else -> items(records, key = { it.id }) { row ->
                        PanelRecord(row)
                        if(current=="visitas"){
                            val id=runCatching{com.google.gson.JsonParser.parseString(row.payload).asJsonObject["reporte_id"].asLong}.getOrNull()
                            val report=reports.firstOrNull{it.id==id}
                            if(report!=null)TextButton(onClick={openReport(report)}){Text("Abrir servicio #${report.id}")}
                        }
                    }
                }
            }
        }
    }
}
