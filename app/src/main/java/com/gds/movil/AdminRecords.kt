package com.gds.movil

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonParser
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun adminStatusColor(value: String?): Color = when (value?.lowercase()) {
    "en_progreso", "pendiente", "revision", "en_revision" -> Gold
    "completado", "validada_admin", "validado", "activo", "apto" -> Emerald
    "rechazado", "rechazada_admin", "cancelado", "inactivo" -> Color(0xFFFB8795)
    "asignado" -> Sky
    else -> Lavender
}

internal fun adminLabel(text: String?) = text?.replace('_', ' ')?.replaceFirstChar { it.uppercase() }
    ?.ifBlank { null } ?: "Sin estado"

@Composable
internal fun AdminTag(text: String, tint: Color) {
    Row(Modifier.background(tint.copy(alpha = .12f), RoundedCornerShape(9.dp))
        .padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(6.dp).background(tint, androidx.compose.foundation.shape.CircleShape))
        Text(text, color = tint, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun AdminReportCard(report: CachedReport, open: () -> Unit) {
    RecordSurface(open) {
        RecordHeader("#${report.id}") { AdminTag(adminLabel(report.status), adminStatusColor(report.status)) }
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(report.cliente ?: "Sin cliente", style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(listOfNotNull(report.tipoServicio ?: "Servicio", report.fecha).joinToString("  ·  "),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = AdminMuted)
                Icon(Icons.AutoMirrored.Filled.ArrowForward, "Abrir reporte", Modifier.size(19.dp), tint = Sky)
            }
        }
    }
}

internal val recordFieldNames = mapOf(
    "titulo_proyecto" to "Proyecto", "cliente_nombre" to "Cliente", "tecnico_nombre" to "Técnico",
    "proyectista" to "Proyectista", "cotizador_nombre" to "Cotizador",
    "soporte_materiales_status" to "Materiales",
    "updated_at" to "Actualización", "created_at" to "Creación", "archivo_nombre" to "Archivo",
    "site_survey_id" to "Levantamiento", "reporte_id" to "Reporte", "estado_documentacion" to "Documentación",
    "fecha" to "Fecha", "fecha_real" to "Fecha real",
    "hora_inicio" to "Inicio", "hora_fin" to "Fin",
    "hora_inicio_real" to "Inicio real", "hora_fin_real" to "Fin real",
    "cliente" to "Cliente", "servicio" to "Servicio", "introduccion" to "Introducción",
    "project_name" to "Proyecto", "client_name" to "Cliente",
    "service_type" to "Servicio", "service_date" to "Fecha", "objective" to "Objetivo",
    "title" to "Título", "body" to "Mensaje", "level" to "Nivel", "read_at" to "Lectura",
    "category_label" to "Módulo", "category" to "Categoría", "actor" to "Responsable",
    "name" to "Nombre", "username" to "Usuario", "role" to "Rol", "status" to "Estado",
    "is_active" to "Activo", "id" to "ID"
)

private val esLocale = Locale("es", "MX")
private val dateOnlyFmt = DateTimeFormatter.ofPattern("dd MMM yyyy", esLocale)
private val dateTimeFmt = DateTimeFormatter.ofPattern("dd MMM yyyy · HH:mm", esLocale)

internal val statusFieldKeys = setOf("status", "soporte_materiales_status", "estado_documentacion", "level")
internal val hiddenRecordKeys = setOf(
    "id", "cotizador_asignado_id", "is_read", "read_at", "link_url", "target_type", "target_id", "category", "photo"
)

internal fun formatRecordValue(key: String, raw: String): String {
    val value = raw.trim()
    if (value.isBlank()) return "—"
    if (key == "updated_at" || key == "created_at" || key == "read_at") {
        runCatching {
            return OffsetDateTime.parse(value).atZoneSameInstant(ZoneId.systemDefault()).format(dateTimeFmt)
        }
    }
    if (key == "fecha" || key == "fecha_real" || key == "service_date") {
        runCatching { return LocalDate.parse(value.substringBefore('T')).format(dateOnlyFmt) }
    }
    if (key.startsWith("hora_") && value.length >= 5) return value.take(5)
    if (value == "true") return "Sí"
    if (value == "false") return "No"
    if (key == "actor" && value.startsWith("{")) {
        runCatching {
            val obj = JsonParser.parseString(value).asJsonObject
            val name = obj.get("name")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
            val role = obj.get("role_label")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
            return listOf(name, role).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { value }
        }
    }
    if (key in statusFieldKeys) {
        return when (value.lowercase()) {
            "info" -> "Información"
            "success" -> "Éxito"
            "warning" -> "Atención"
            "danger" -> "Crítico"
            "apto" -> "Apto para cotizar"
            "en_progreso" -> "En progreso"
            "validada_proyectista" -> "Aceptada por proyectista"
            "rechazada_proyectista" -> "Rechazada por proyectista"
            "validada_admin" -> "Aprobada final"
            "rechazada_admin" -> "Rechazada por admin"
            else -> adminLabel(value)
        }
    }
    if (key == "role") {
        return when (value.lowercase()) {
            "admin" -> "Administrador"
            "admin_ventas" -> "Admin. de ventas"
            "almacen" -> "Almacén"
            "proyectistas", "proyectista" -> "Proyectista"
            "cotizadores" -> "Cotizador"
            "tecnicos", "tecnico" -> "Técnico"
            "soporte_tecnico" -> "Soporte técnico"
            else -> adminLabel(value)
        }
    }
    if (key == "site_survey_id" || key == "reporte_id") return "#$value"
    return value
}

internal data class DetailEntry(val key: String, val label: String, val value: String, val raw: String)

@Composable
internal fun DetailFieldGrid(entries: List<DetailEntry>) {
    if (entries.isEmpty()) return
    val tileShape = RoundedCornerShape(10.dp)
    val tileBg = Color.White.copy(alpha = 0.045f)
    val tileBorder = Color.White.copy(alpha = 0.08f)

    @Composable
    fun Tile(entry: DetailEntry, modifier: Modifier = Modifier) {
        Column(
            modifier.background(tileBg, tileShape).border(1.dp, tileBorder, tileShape)
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                entry.label.uppercase(esLocale),
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                letterSpacing = 0.6.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF8DA6C4)
            )
            if (entry.key in statusFieldKeys) {
                val tint = when (entry.raw.lowercase()) {
                    "warning" -> Gold
                    "danger" -> Color(0xFFFB8795)
                    "success" -> Emerald
                    "info" -> Sky
                    else -> adminStatusColor(entry.raw)
                }
                AdminTag(entry.value, tint)
            } else {
                val isEmpty = entry.value == "—" || entry.value == "Sin especificar" || entry.value == "Sin fecha"
                Text(
                    entry.value,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = if (isEmpty) FontWeight.Normal else FontWeight.Medium,
                    color = if (isEmpty) Color(0xFF8DA6C4) else Color(0xFFF1F5F9)
                )
            }
        }
    }

    val fullWidthKeys = setOf("body", "introduccion", "objective", "archivo_nombre", "actor")
    val (wide, compact) = entries.partition { it.key in fullWidthKeys || it.value.length > 26 }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        compact.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Tile(pair[0], Modifier.weight(1f))
                if (pair.size > 1) Tile(pair[1], Modifier.weight(1f))
            }
        }
        wide.forEach { entry ->
            Tile(entry, Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun AdminRecord(row: ModuleRow) {
    val values = remember(row.payload) {
        JsonParser.parseString(row.payload).asJsonObject.entrySet().filterNot { it.value.isJsonNull }
            .associate { (k, v) -> k to if (v.isJsonPrimitive) v.asString else v.toString() }
    }
    val heading = when (row.module) {
        "levantamientos" -> "titulo_proyecto"
        "cotizaciones" -> "archivo_nombre"
        "visitas" -> "fecha"
        "fotograficos" -> "cliente"
        "memorias" -> "project_name"
        "notificaciones" -> "title"
        "usuarios" -> "name"
        else -> null
    }
    val section = adminSections.getValue(row.module)
    val status = values["status"] ?: when (values["is_active"]) {
        "true" -> "activo"
        "false" -> "inactivo"
        else -> null
    }
    CompactCard(header = {
        RecordHeader("#${row.id}", section.color) {
            if (status != null) AdminTag(formatRecordValue("status", status), adminStatusColor(status))
        }
    }) {
        val title = values[heading]?.takeIf { it.isNotBlank() }
        if (row.module == "usuarios") {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                UserAvatar(
                    userId = row.id,
                    name = title ?: values["username"] ?: "Usuario",
                    hasPhotoHint = !values["photo"].isNullOrBlank(),
                    sizeDp = 46
                )
                Column(Modifier.weight(1f)) {
                    if (title != null) {
                        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.5.sp, lineHeight = 20.sp)
                    }
                    val sub = listOfNotNull(
                        values["role"]?.let { formatRecordValue("role", it) },
                        values["username"]?.let { "@$it" }
                    ).joinToString("  ·  ")
                    if (sub.isNotBlank()) {
                        Text(sub, fontSize = 12.5.sp, color = Color(0xFF8DA6C4))
                    }
                }
            }
        } else if (title != null) {
            Text(
                formatRecordValue(heading ?: "", title),
                fontWeight = FontWeight.Bold,
                fontSize = 15.5.sp,
                lineHeight = 20.sp
            )
        }
        val details = values.filterKeys {
            it !in hiddenRecordKeys && it != "status" && (it != heading || title == null) &&
                !(it == "is_active" && values["status"] == null && status != null)
        }.map { (key, value) ->
            DetailEntry(key, recordFieldNames[key] ?: adminLabel(key), formatRecordValue(key, value), value)
        }
        if (details.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            DetailFieldGrid(details)
        }
        ModuleActions09(row)
    }
}

@Composable
internal fun AdminRecords(modifier: Modifier, current: String, rows: List<ModuleRow>,
                          reports: List<CachedReport>, openReport: (CachedReport) -> Unit) {
    val isAdmin11 = LocalOperationsVm.current?.user?.role == "admin"
    val section = adminSections.getValue(current)
    val records = remember(rows, current) { rows.filter { it.module == current } }
    val count = if (current == "Reportes") reports.size else records.size
    key(current) {
        val renderList = panelList(current,
            records, reports,
            reportCard = { AdminReportCard(it) { openReport(it) } },
            moduleCard = { AdminRecord(it) })
        CompactGrid(modifier) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                AdminHero(section.title, "$count registros locales", section.color) {
                    if (current == "fotograficos") Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_evidence_gallery),
                        null, tint = section.color)
                    else Icon(section.icon, null, tint = section.color)
                }
            }

            if(current=="Reportes")item(span={GridItemSpan(maxLineSpan)}){Operations09("reportes",0L,"Nuevo servicio")}
            if(isAdmin11){
                val createLabel=when(current){"usuarios"->"Nuevo usuario";"levantamientos"->"Nuevo levantamiento";"fotograficos"->"Nuevo reporte fotográfico";"memorias"->"Nueva memoria técnica";"notificaciones"->"Marcar todas como leídas";else->null}
                if(createLabel!=null)item(span={GridItemSpan(maxLineSpan)}){Operations09(current,0L,createLabel)}
            }
            renderList()
        }
    }
}

@Composable
internal fun AdminReportDetails(report: CachedReport) {
    AdminHero(
        report.cliente ?: "Sin cliente",
        "#${report.id}  ·  ${adminLabel(report.status)}",
        adminStatusColor(report.status)
    )
    FormGroup("Datos del reporte", step = 1, fixed = true) {
        val entries = buildList {
            add(DetailEntry("status", "Estado", formatRecordValue("status", report.status ?: ""), report.status ?: ""))
            add(DetailEntry("tipo_servicio", "Servicio", report.tipoServicio?.ifBlank { null } ?: "Servicio", report.tipoServicio ?: ""))
            add(DetailEntry("fecha", "Fecha", report.fecha?.ifBlank { null }?.let { formatRecordValue("fecha", it) } ?: "Sin fecha", report.fecha ?: ""))
            add(DetailEntry("ciudad", "Ciudad", report.ciudad?.ifBlank { null } ?: "Sin especificar", report.ciudad ?: ""))
            report.clienteContacto?.takeIf { it.isNotBlank() }?.let {
                add(DetailEntry("cliente_contacto", "Preguntar por", it, it))
            }
            report.clienteTelefono?.takeIf { it.isNotBlank() }?.let {
                add(DetailEntry("cliente_telefono", "Teléfono", it, it))
            }
            add(DetailEntry("direccion", "Dirección", report.direccion?.ifBlank { null } ?: "Sin especificar", report.direccion ?: ""))
            report.instDescripcion?.takeIf { it.isNotBlank() }?.let {
                add(DetailEntry("inst_descripcion", "Qué se realizará", it, it))
            }
        }
        DetailFieldGrid(entries)
        ReportLocationAndContactActions(report)
        val notes = report.notas?.trim().orEmpty()
        val notesShape = RoundedCornerShape(10.dp)
        Column(
            Modifier.fillMaxWidth()
                .background(Color.White.copy(alpha = 0.045f), notesShape)
                .border(1.dp, Color.White.copy(alpha = 0.08f), notesShape)
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "NOTAS",
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                letterSpacing = 0.6.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF8DA6C4)
            )
            Text(
                notes.ifBlank { "Sin notas registradas" },
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = if (notes.isBlank()) FontWeight.Normal else FontWeight.Medium,
                color = if (notes.isBlank()) Color(0xFF8DA6C4) else Color(0xFFF1F5F9)
            )
        }
    }
}
