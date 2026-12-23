package com.gds.movil

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun HomeOverview(
    modifier: Modifier, user: User, reports: List<CachedReport>, pending: Int, busy: Boolean,
    showReports: () -> Unit, openReport: (CachedReport) -> Unit, logout: () -> Unit
) {
    val technician = user.role in listOf("tecnico", "tecnicos")
    ReportGrid(reports.take(4), modifier, openReport, header = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val shape = MaterialTheme.shapes.small
            Column(Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(Color(0xFF0B172A), Color(0xFF102A48))), shape)
                .border(1.dp, Color(0x4058A6FF), shape).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column {
                    Text("Hola, ${user.name}", fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp)
                    Text("Rol: ${user.role}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SummaryCount(reports.size, "Reportes locales", MaterialTheme.colorScheme.primary)
                    SummaryCount(pending, "En cola",
                        if (pending > 0) Color(0xFFFFD458) else Color(0xFF8FF0C4))
                }
            }
            GdsButton(onClick = showReports) {
                Text(if (technician) "Mis servicios" else "Consultar reportes")
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 8.dp).size(18.dp))
            }
        }
    }, footer = {
        OutlinedButton(onClick = logout, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp),
            shape = MaterialTheme.shapes.small) { Text("Cerrar sesión") }
    })
}

@Composable
private fun RowScope.SummaryCount(count: Int, label: String, color: Color) {
    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(count.toString(), fontSize = 23.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun ReportList(reports: List<CachedReport>, modifier: Modifier, openReport: (CachedReport) -> Unit) {
    ReportGrid(reports, modifier, openReport, header = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Reportes", style = MaterialTheme.typography.titleLarge)
            Text(reports.size.toString(), Modifier.background(MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.shapes.small).padding(9.dp, 2.dp), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge)
        }
    })
}

@Composable
private fun ReportGrid(
    reports: List<CachedReport>, modifier: Modifier, openReport: (CachedReport) -> Unit,
    header: @Composable () -> Unit, footer: (@Composable () -> Unit)? = null
) {
    val minWidth = 320.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    LazyVerticalGrid(columns = GridCells.Adaptive(minWidth), modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) { header() }
        if (reports.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("No hay reportes descargados para este usuario.", Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(reports, key = { it.id }) { report -> ReportCard(report) { openReport(report) } }
        if (footer != null) item(span = { GridItemSpan(maxLineSpan) }) { footer() }
    }
}
