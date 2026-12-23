package com.gds.movil

import androidx.compose.foundation.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun AdminHero(title: String, subtitle: String, accent: Color = Sky,
                       leading: (@Composable () -> Unit)? = null) {
    GdsHeader(title, subtitle, accent, leading = leading)
}

@Composable
private fun Metric(section: AdminSection, count: Int, navigate: (String) -> Unit) {
    MetricTile(section.title, count, section.icon, section.color, Modifier.fillMaxWidth()) {
        navigate(section.key)
    }
}

@Composable
private fun ReportDistribution(reports: List<CachedReport>) {
    val groups = remember(reports) { reports.groupingBy { it.status }.eachCount() }
    FormGroup("Servicios y reportes", step = 2, fixed = true) {
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).height(9.dp).clip(RoundedCornerShape(5.dp))) {
            groups.forEach { (key, count) ->
                Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(adminStatusColor(key)))
            }
        }
        groups.entries.chunked(if (LocalDensity.current.fontScale > 1.25f) 1 else 2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (key, count) ->
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(8.dp).background(adminStatusColor(key), RoundedCornerShape(4.dp)))
                        Text(count.toString(), fontWeight = FontWeight.Bold)
                        Text(adminLabel(key), color = AdminMuted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdminDashboard(modifier: Modifier, user: User, online: Boolean, reports: List<CachedReport>,
                            rows: List<ModuleRow>, pending: Int, navigate: (String) -> Unit,
                            openReport: (CachedReport) -> Unit) {
    val counts = remember(rows) { rows.groupingBy { it.module }.eachCount() }
    val sales = user.role == "admin_ventas"
    val quotes = if (sales) rememberSalesQuotes(rows) else emptyList()
    val aptSurveys = if (sales) rememberSalesAptSurveys(rows) else emptyList()
    val pendingAssign = remember(aptSurveys) { aptSurveys.filter { !it.hasQuote } }
    val metrics = if (sales) listOf("cotizaciones", "levantamientos", "Reportes", "visitas")
        else listOf("levantamientos", "cotizaciones", "Reportes", "usuarios")
    var feed by rememberSaveable(user.id, sales) { mutableStateOf(if (sales) "por_asignar" else "Reportes") }
    val renderList = if (sales && feed == "cotizaciones") salesList(quotes)
    else if (sales && feed == "por_asignar") null
    else panelList(feed, remember(rows, feed) { rows.filter { it.module == feed } }, reports,
        reportCard = { AdminReportCard(it) { openReport(it) } },
        moduleCard = { AdminRecord(it) })
    CompactGrid(modifier) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val roleLabel = if (sales) "Administrador de ventas" else "Administrador"
                AdminHero("Panel de Control Ejecutivo", "$roleLabel  ·  ${user.name}") { AdminAvatar(user, online) }
                SectionBar(if (sales) "Resumen comercial" else "Registros en el teléfono", 1)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val cols = (maxWidth.value / (155f * LocalDensity.current.fontScale)).toInt()
                    val perRow = if (cols >= 4) 4 else if (cols >= 2) 2 else 1
                    if (sales) {
                        val salesTiles = listOf(
                            Triple(AdminSection("levantamientos", "Sites aptos", Icons.Default.Place, Sky), aptSurveys.size, "levantamientos"),
                            Triple(AdminSection("cotizaciones", "Sin cotizar", Icons.Default.Refresh, Gold), pendingAssign.size, "cotizaciones"),
                            Triple(adminSections.getValue("cotizaciones"), quotes.size, "cotizaciones"),
                            Triple(AdminSection("cotizaciones", "Aprobadas", Icons.Default.CheckCircle, Emerald), quotes.count { it.status == "validada_admin" }, "cotizaciones")
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            salesTiles.chunked(perRow).forEach { pair ->
                                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pair.forEach { (sec, total, dest) ->
                                        Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) {
                                            Metric(sec, total) { navigate(dest) }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            metrics.chunked(perRow).forEach { pair ->
                                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pair.forEach { key ->
                                        Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) {
                                            Metric(adminSections.getValue(key),
                                                if (key == "Reportes") reports.size else counts[key] ?: 0, navigate)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (sales) SalesDistribution(quotes)
                else if (reports.isNotEmpty()) ReportDistribution(reports)
                Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                    .background(sectionFill).border(1.dp, sectionBorder, MaterialTheme.shapes.small).clickable(role = Role.Button) { navigate("Cola") }
                    .heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Operaciones en cola", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Text(pending.toString(), color = if (pending > 0) Gold else Emerald, fontWeight = FontWeight.Bold)
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 10.dp).size(18.dp), tint = Sky)
                }
                SectionBar(if (sales) "Actividad comercial" else "Actividad operativa",
                    if (sales || reports.isNotEmpty()) 3 else 2)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (sales) {
                        listOf(
                            "por_asignar" to "Por asignar (${pendingAssign.size})",
                            "cotizaciones" to "Cotizaciones",
                            "levantamientos" to "Site Surveys",
                            "Reportes" to "Reportes"
                        ).forEach { (key, label) ->
                            FilterChip(selected = feed == key, onClick = { feed = key }, label = { Text(label) })
                        }
                    } else {
                        metrics.take(3).forEach { key ->
                            FilterChip(selected = feed == key, onClick = { feed = key },
                                label = { Text(adminSections.getValue(key).title) })
                        }
                    }
                }
            }
        }
        if (sales && feed == "por_asignar") {
            if (pendingAssign.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyRecords("No hay Site Surveys aptos pendientes de cotizar.")
                }
            } else {
                items(pendingAssign, key = { "dash_apt_${it.id}" }) { survey ->
                    SalesAptSurveyCard(survey)
                }
            }
        } else {
            renderList?.invoke(this)
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            OutlinedButton(
                onClick = { navigate(if (feed == "por_asignar") "cotizaciones" else feed) },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) { Text("Ver todos los registros") }
        }
    }
}
