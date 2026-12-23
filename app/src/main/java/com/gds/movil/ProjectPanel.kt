package com.gds.movil

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonParser

private val projectBlue = Color(0xFF8EC5FF)

internal val projectSections = listOf(
    adminSections.getValue("levantamientos").copy(key = "Inicio", title = "Mis Site Surveys"),
    *listOf("cotizaciones", "Reportes", "visitas", "fotograficos", "memorias",
        "notificaciones", "Cola", "Conexión").map { adminSections.getValue(it) }.toTypedArray()
)

@Composable
internal fun ProjectBanner(title: String, subtitle: String, count: Int? = null,
                           content: (@Composable () -> Unit)? = null) {
    GdsHeader(title, subtitle, role = "Proyectista", trailing = {
        if (count != null) Text(count.toString(), Modifier.background(Night.copy(alpha = .7f),
            MaterialTheme.shapes.small).padding(12.dp, 8.dp),
            style = MaterialTheme.typography.titleLarge, color = Sky)
    }, content = content)
}

@Composable
private fun ProjectMetrics(counts: Map<String, Int>, reports: Int, navigate: (String) -> Unit) {
    val keys = listOf("visitas", "cotizaciones", "Reportes")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 302.dp * LocalDensity.current.fontScale
        @Composable
        fun Metric(key: String, modifier: Modifier) {
            val section = adminSections.getValue(key)
            val number = if (key == "Reportes") reports else counts[key] ?: 0
            val tile = modifier.clip(RoundedCornerShape(12.dp)).background(Night.copy(alpha = .55f))
                .clickable(role = Role.Button) { navigate(key) }.heightIn(min = 48.dp).padding(6.dp)
            if (stacked) {
                Row(tile, verticalAlignment = Alignment.CenterVertically) {
                    Text(section.title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Text(number.toString(), fontWeight = FontWeight.Bold, color = projectBlue)
                }
            } else {
                Column(tile, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(number.toString(), fontWeight = FontWeight.ExtraBold, color = projectBlue, fontSize = 18.sp)
                    Text(section.title, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)
                }
            }
        }
        if (stacked) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            keys.forEach { Metric(it, Modifier.fillMaxWidth()) }
        } else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            keys.forEach { Metric(it, Modifier.weight(if (it == "cotizaciones") 1.25f else 1f)) }
        }
    }
}

@Composable
internal fun PanelRecordRow(key: String, title: String, meta: String, status: String?,
                            open: (() -> Unit)? = null, quoting: Boolean = false,
                            support: Boolean = false,
                            details: (@Composable () -> Unit)? = null) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val section = adminSections.getValue(key)
    val shape = MaterialTheme.shapes.medium
    Column(Modifier.fillMaxWidth().clip(shape).background(sectionFill)
        .border(1.dp, if (expanded) section.color.copy(alpha = .6f) else sectionBorder, shape)) {
        Row(Modifier.fillMaxWidth().background(sectionHeader).heightIn(min = 56.dp)
            .semantics { if (details != null) stateDescription = if (expanded) "Expandido" else "Contraído" }
            .clickable(role = Role.Button) { if (open != null) open() else expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val icon = Modifier.size(36.dp).background(section.color.copy(alpha = .13f),
                MaterialTheme.shapes.extraSmall).padding(8.dp)
            if (key == "fotograficos") Icon(painterResource(R.drawable.ic_evidence_gallery), null, icon, tint = section.color)
            else Icon(section.icon, null, icon, tint = section.color)
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                Text(meta, fontSize = 13.sp, lineHeight = 18.sp, color = Color(0xFFAAC1DA),
                    maxLines = if (expanded) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
                if (!status.isNullOrBlank()) {
                    val tint = if (quoting && status.startsWith("rechazada_")) Color(0xFFF87171)
                        else adminStatusColor(status)
                    val label = if (!quoting) adminLabel(status) else when (status) {
                        "apto" -> "Apto para cotizar"
                        "validada_admin" -> "Aprobada"
                        "pendiente" -> "Pendiente de revisión"
                        "validada_proyectista" -> "Aceptada por proyectista"
                        "rechazada_proyectista" -> "Rechazada por proyectista"
                        "rechazada_admin" -> "Rechazada por administración"
                        else -> adminLabel(status)
                    }
                    AdminTag(if (support && key == "levantamientos") "Levantamiento · $label" else label, tint)
                }
            }
            if (open != null) Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp), tint = projectBlue)
            else Icon(Icons.Default.ArrowDropDown, null, Modifier.rotate(if (expanded) 180f else 0f), tint = projectBlue)
        }
        if (expanded && details != null) Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            .padding(top = 2.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            details()
        }
    }
}

@Composable
internal fun PanelRecord(row: ModuleRow, quoting: Boolean = false, support: Boolean = false) {
    val values = remember(row.payload) {
        JsonParser.parseString(row.payload).asJsonObject.entrySet().filterNot { it.value.isJsonNull }
            .associate { (key, v) -> key to if (v.isJsonPrimitive) v.asString else v.toString() }
    }
    val headingKey = when (row.module) {
        "levantamientos" -> if (!values["titulo_proyecto"].isNullOrBlank()) "titulo_proyecto" else "cliente_nombre"
        "cotizaciones" -> "archivo_nombre"
        "visitas" -> "reporte_id"
        "fotograficos" -> "cliente"
        "memorias" -> "project_name"
        "notificaciones" -> "title"
        else -> null
    }
    val title = when (row.module) {
        "levantamientos" -> values["titulo_proyecto"]?.ifBlank { null } ?: values["cliente_nombre"]
        "cotizaciones" -> values["archivo_nombre"]
        "visitas" -> values["reporte_id"]?.let { "Visita · reporte #$it" }
        "fotograficos" -> values["cliente"]
        "memorias" -> values["project_name"]
        "notificaciones" -> values["title"]
        else -> null
    }
    val dateMeta = (values["fecha"] ?: values["service_date"] ?: values["created_at"])?.let {
        formatRecordValue(if (values["fecha"] != null || values["service_date"] != null) "fecha" else "created_at", it)
    }
    val meta = listOfNotNull(
        "#${row.id}",
        values["cliente_nombre"]?.takeUnless { it == title },
        values["client_name"],
        values["site_survey_id"]?.let { "Site Survey #$it" },
        dateMeta,
        values["hora_inicio"]?.take(5)
    ).joinToString("  ·  ")
    val headerStatusKey = when {
        values["status"] != null -> "status"
        values["estado_documentacion"] != null -> "estado_documentacion"
        values["level"] != null -> "level"
        else -> null
    }
    val redundantKeys = buildSet {
        addAll(hiddenRecordKeys)
        if (headingKey != null && !title.isNullOrBlank()) add(headingKey)
        if (headerStatusKey != null) add(headerStatusKey)
        if (values["cliente_nombre"] != null && values["cliente_nombre"] != title) add("cliente_nombre")
        if (values["client_name"] != null) add("client_name")
        if (values["fecha"] != null) add("fecha")
        if (values["service_date"] != null) add("service_date")
    }
    val entries = remember(values, redundantKeys) {
        values.filterKeys { it !in redundantKeys }.map { (key, value) ->
            DetailEntry(key, recordFieldNames[key] ?: adminLabel(key), formatRecordValue(key, value), value)
        }
    }
    PanelRecordRow(row.module, title?.takeIf { it.isNotBlank() } ?: adminSections.getValue(row.module).title,
        meta, headerStatusKey?.let { values[it] },
        quoting = quoting, support = support) {
        if (entries.isNotEmpty()) {
            DetailFieldGrid(entries)
        }
        ModuleActions09(row)
    }
}

@Composable
internal fun ProjectPanel(modifier: Modifier, current: String, rows: List<ModuleRow>,
                          reports: List<CachedReport>, navigate: (String) -> Unit,
                          openReport: (CachedReport) -> Unit) {
    val home = current == "Inicio"
    val section = projectSections.first { it.key == current }
    val records = remember(rows, current) { rows.filter { it.module == if (home) "levantamientos" else current } }
    val count = if (current == "Reportes") reports.size else records.size
    key(current) {
        val renderList = panelList(if (home) "levantamientos" else current,
            records, reports,
            reportCard = { report ->
                PanelRecordRow(current, report.cliente ?: "Reporte técnico",
                    listOfNotNull("#${report.id}", report.tipoServicio, report.fecha).joinToString("  ·  "),
                    report.status, open = { openReport(report) })
            },
            moduleCard = { PanelRecord(it) })
        CompactGrid(modifier) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (home) {
                    val counts = remember(rows) { rows.groupingBy { it.module }.eachCount() }
                    ProjectBanner(section.title, "Levantamientos disponibles en el teléfono", count) {
                        SectionBar("Resumen", 1)
                        ProjectMetrics(counts, reports.size, navigate)
                    }
                } else ProjectBanner(section.title, "Registros en el teléfono", count)
            }
            if (home) item(span = { GridItemSpan(maxLineSpan) }) { SectionBar("Levantamientos", 2) { AdminTag(count.toString(), Sky) } }
            if(home)item(span={GridItemSpan(maxLineSpan)}){Operations09("levantamientos",0L,"Nuevo levantamiento")}
            if(current=="memorias")item(span={GridItemSpan(maxLineSpan)}){Operations09("memorias",0L,"Nueva memoria técnica")}
            renderList()
        }
    }
}
