package com.gds.movil

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.File

private data class MemorySectionDef(val title: String, val keys: List<String>)

private data class TableSchemaDef(
    val key: String,
    val title: String,
    val columns: List<String>,
    val fallback: List<List<String>>
)

private data class ContentBlockItem(
    val title: String = "",
    val subtitle: String = "",
    val body: String = ""
)

private val memoryContentSections = listOf(
    MemorySectionDef(
        "Portada y datos del cliente",
        listOf(
            "project_name", "report_id", "service_date", "service_type",
            "client_name", "client_address", "client_city", "client_phone", "client_contact",
            "prepared_by", "reviewed_by"
        )
    ),
    MemorySectionDef(
        "Categorías y apartados del documento",
        listOf("service_categories", "active_sections")
    ),
    MemorySectionDef(
        "Contexto, objetivo y alcance",
        listOf("client_context", "objective", "audience", "limitations")
    ),
    MemorySectionDef(
        "Solución, arquitectura y seguridad",
        listOf(
            "solution_overview", "architecture", "physical_connectivity",
            "technologies", "network_services", "security_notes",
            "equipment_inventory", "credentials_notes", "annexes"
        )
    )
)

private val memoryTableSchemas = listOf(
    TableSchemaDef(
        "vlan_table", "VLANs / Segmentos IP",
        listOf("VLAN", "Área", "Red", "Prefijo", "Asignación"),
        listOf(listOf("10", "Datos", "192.168.10.0", "/24", "DHCP"))
    ),
    TableSchemaDef(
        "equipment_table", "Equipos de red / Inventario",
        listOf("Equipo", "Hostname", "IP gestión", "Usuario", "Notas"),
        listOf(listOf("Router", "RTR-CORE-01", "192.168.1.1", "admin", "Borde de red"))
    ),
    TableSchemaDef(
        "wireless_table", "Wireless / SSIDs",
        listOf("VLAN", "Red", "SSID", "Seguridad", "Control de tráfico"),
        listOf(listOf("20", "192.168.20.0", "GDS-STAFF", "WPA2/WPA3", "20/10 Mbps"))
    ),
    TableSchemaDef(
        "camera_table", "Cámaras instaladas",
        listOf("Cámara", "IP", "Usuario", "Serie", "Modelo", "Ubicación"),
        listOf(listOf("Cam 1", "192.168.50.101", "admin", "SN-0001", "DS-2CD", "Acceso principal"))
    ),
    TableSchemaDef(
        "phone_table", "Telefonía / Extensiones",
        listOf("Extensión", "IP", "Usuario", "Serie", "Modelo", "Ubicación"),
        listOf(listOf("1001", "192.168.40.101", "Recepción", "SN-0001", "GRP2602P", "Recepción"))
    ),
    TableSchemaDef(
        "links_table", "Enlaces / Puertos / Fibra",
        listOf("Origen", "Equipo origen", "Puerto origen", "Destino", "Equipo destino", "Puerto destino"),
        listOf(listOf("MDF", "Core / Router", "Gi1/0/1", "IDF 1", "SW-IDF-01", "Gi1/0/24"))
    )
)

private val memoryTableKeys = memoryTableSchemas.map { it.key }

private val memoryFieldLabels = mapOf(
    "project_name" to "Nombre del proyecto",
    "report_id" to "Vincular a un reporte",
    "service_date" to "Fecha del servicio (AAAA-MM-DD)",
    "service_type" to "Tipo de servicio",
    "client_name" to "Cliente",
    "client_address" to "Dirección",
    "client_city" to "Ciudad",
    "client_phone" to "Teléfono",
    "client_contact" to "Contacto",
    "prepared_by" to "Elaboró",
    "reviewed_by" to "Revisó",
    "service_categories" to "Categorías de servicio",
    "active_sections" to "Apartados incluidos en el Word",
    "client_context" to "Contexto del cliente",
    "objective" to "Objetivo",
    "audience" to "Audiencia",
    "limitations" to "Limitaciones y exclusiones",
    "solution_overview" to "Resumen de la solución",
    "architecture" to "Arquitectura de la solución",
    "physical_connectivity" to "Conectividad física",
    "technologies" to "Tecnologías y configuración",
    "network_services" to "Servicios de red",
    "security_notes" to "Seguridad y administración",
    "equipment_inventory" to "Inventario de equipos",
    "credentials_notes" to "Notas de credenciales / accesos",
    "annexes" to "Anexos"
)

private val memoryMultilineKeys = setOf(
    "client_address", "client_context", "objective", "limitations",
    "solution_overview", "architecture", "physical_connectivity",
    "technologies", "network_services", "security_notes",
    "equipment_inventory", "credentials_notes", "annexes"
)

private val memoryAiRefinableKeys = setOf(
    "client_context", "objective", "limitations", "solution_overview",
    "architecture", "physical_connectivity", "technologies", "network_services",
    "security_notes", "equipment_inventory", "credentials_notes", "annexes"
)

private val memoryPhotoSections = listOf(
    "annex" to "Anexos (final del documento)",
    "intro" to "Introducción / contexto",
    "architecture" to "Arquitectura de la solución",
    "physical" to "Conectividad física",
    "technologies" to "Tecnologías / configuración",
    "security" to "Seguridad / administración",
    "materials" to "Materiales / equipos"
)

private fun parsePipeTable(raw: String, columnCount: Int): List<List<String>> {
    if (raw.isBlank()) return emptyList()
    return raw.lines()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .map { line ->
            val parts = if (line.contains("|")) line.split("|") else line.split(",")
            List(columnCount) { idx -> parts.getOrNull(idx)?.trim().orEmpty() }
        }
}

private fun serializePipeTable(rows: List<List<String>>): String {
    return rows
        .filter { row -> row.any { it.isNotBlank() } }
        .joinToString("\n") { row -> row.joinToString(" | ") { it.replace("\n", " ").trim() } }
}

private fun parseContentBlocks(raw: String): List<ContentBlockItem> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val arr = JsonParser.parseString(raw).asJsonArray
        arr.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val o = el.asJsonObject
            ContentBlockItem(
                title = o.get("title")?.takeUnless { it.isJsonNull }?.asString.orEmpty(),
                subtitle = o.get("subtitle")?.takeUnless { it.isJsonNull }?.asString.orEmpty(),
                body = o.get("body")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
            )
        }
    }.getOrDefault(emptyList())
}

private fun encodeMemoryBitmap(bitmap: Bitmap): String {
    val scale = minOf(1f, 1400f / maxOf(bitmap.width, bitmap.height))
    val small = if (scale < 1f) {
        Bitmap.createScaledBitmap(
            bitmap,
            maxOf(1, (bitmap.width * scale).toInt()),
            maxOf(1, (bitmap.height * scale).toInt()),
            true
        )
    } else bitmap
    val bytes = ByteArrayOutputStream()
    check(small.compress(Bitmap.CompressFormat.JPEG, 82, bytes))
    val raw = bytes.toByteArray()
    require(raw.size <= 1_300_000) { "La imagen excede el tamaño permitido." }
    return Base64.encodeToString(raw, Base64.NO_WRAP)
}

private fun loadMemoryBitmap(context: android.content.Context, uri: Uri): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    require(bounds.outWidth > 0 && bounds.outHeight > 0)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
    return requireNotNull(
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    )
}

@Composable
internal fun MemoryFullFormDialog(
    memoryId: Long,
    isCreate: Boolean,
    schema: List<OpField09>,
    values: Map<String, String>,
    otherActions: List<OpAction09>,
    loading: Boolean,
    attempted: Boolean,
    canSubmit: Boolean,
    error: String,
    onChange: (String, String) -> Unit,
    onSelectOtherAction: (OpAction09) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit
) {
    val vm = LocalOperationsVm.current
    val context = LocalContext.current
    var tab by rememberSaveable(memoryId) { mutableIntStateOf(0) }

    // AI state
    var aiBusy by remember(memoryId) { mutableStateOf(false) }
    var aiMsg by remember(memoryId) { mutableStateOf("") }
    var aiOk by remember(memoryId) { mutableStateOf(false) }
    var aiHint by remember(memoryId) { mutableStateOf("") }

    // Photo upload state
    var photoPreview by remember(memoryId) { mutableStateOf<Bitmap?>(null) }
    var photoDesc by remember(memoryId) { mutableStateOf("") }
    var photoSection by remember(memoryId) { mutableStateOf("annex") }
    var showSectionMenu by remember(memoryId) { mutableStateOf(false) }
    var cameraPath by rememberSaveable(memoryId) { mutableStateOf<String?>(null) }
    var photoBusy by remember(memoryId) { mutableStateOf(false) }
    var photoMsg by remember(memoryId) { mutableStateOf("") }
    var photoOk by remember(memoryId) { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = cameraPath?.let { File(it) }
        try {
            if (ok && file != null) {
                photoPreview = loadMemoryBitmap(context, Uri.fromFile(file))
                photoMsg = ""
            }
        } catch (_: Exception) {
            photoOk = false
            photoMsg = "No se pudo leer la fotografía capturada."
        } finally {
            file?.delete()
            cameraPath = null
        }
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                photoPreview = loadMemoryBitmap(context, uri)
                photoMsg = ""
            } catch (_: Exception) {
                photoOk = false
                photoMsg = "No se pudo leer la imagen."
            }
        }
    }

    val byKey = remember(schema) { schema.associateBy { it.key } }
    val knownKeys = remember {
        (memoryContentSections.flatMap { it.keys } + memoryTableKeys + "content_blocks_json").toSet()
    }
    val extraFields = remember(schema) { schema.filter { it.key !in knownKeys } }
    val busy = loading || photoBusy || aiBusy

    fun refineFieldWithAi(key: String, text: String, applyResult: (String) -> Unit) {
        val controller = vm ?: return
        if (text.isBlank()) {
            aiOk = false
            aiMsg = "Escribe primero un borrador en este campo para refinarlo con IA."
            return
        }
        aiBusy = true; aiMsg = ""
        controller.memoryAi(memoryId, mapOf("mode" to "refine", "text" to text)) { res ->
            aiBusy = false
            res.fold({ obj ->
                val refined = obj.get("refined_text")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
                val warn = obj.get("warning")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
                if (refined.isNotBlank()) applyResult(refined)
                aiOk = true
                aiMsg = warn.ifBlank { "Texto refinado con IA." }
            }, { e ->
                aiOk = false
                aiMsg = e.message ?: "No se pudo conectar con el asistente IA."
            })
        }
    }

    @Composable
    fun RenderField(f: OpField09) {
        val value = values[f.key].orEmpty()
        val baseLabel = memoryFieldLabels[f.key] ?: f.label
        val caption = if (f.required) "$baseLabel *" else baseLabel
        if (f.multiple) {
            ReportLabel(caption)
            val selectedIds = value.split(',').filter { it.isNotBlank() }.toSet()
            if (f.options.isEmpty()) Text("Sin opciones disponibles.", color = Color(0xFF8DA6C4))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                f.options.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pair.forEach { option ->
                            val selected = option.value in selectedIds
                            val chipShape = RoundedCornerShape(10.dp)
                            Row(
                                Modifier
                                    .weight(1f)
                                    .clip(chipShape)
                                    .background(if (selected) Sky.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.04f))
                                    .border(1.dp, if (selected) Sky else Color.White.copy(alpha = 0.12f), chipShape)
                                    .clickable(enabled = !busy && !attempted) {
                                        val next = if (selected) selectedIds - option.value else selectedIds + option.value
                                        onChange(f.key, next.joinToString(","))
                                    }
                                    .padding(horizontal = 9.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (selected) {
                                    Icon(Icons.Default.Check, null, Modifier.size(15.dp), tint = Sky)
                                }
                                Text(
                                    option.label,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) Color.White else Color(0xFFCBD5E1)
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else if (f.options.isNotEmpty()) {
            var show by remember(f.key) { mutableStateOf(false) }
            ReportLabel(caption)
            Box {
                OutlinedButton(
                    onClick = { show = true },
                    enabled = !busy && !attempted,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(f.options.firstOrNull { it.value == value }?.label ?: "Seleccionar")
                }
                DropdownMenu(expanded = show, onDismissRequest = { show = false }) {
                    f.options.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = { onChange(f.key, option.value); show = false }
                        )
                    }
                }
            }
        } else {
            val isMultiline = f.key in memoryMultilineKeys
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ReportInput(
                    label = caption,
                    value = value,
                    enabled = !busy && !attempted,
                    singleLine = !isMultiline,
                    maxLines = if (isMultiline) 7 else 1
                ) { next -> onChange(f.key, next) }
                if (f.key in memoryAiRefinableKeys && vm != null && vm.online) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(
                            onClick = { refineFieldWithAi(f.key, value) { refined -> onChange(f.key, refined) } },
                            enabled = !busy && !attempted && value.isNotBlank()
                        ) {
                            Icon(Icons.Default.Edit, null, Modifier.size(15.dp), tint = Sky)
                            Spacer(Modifier.width(4.dp))
                            Text("Refinar con IA", fontSize = 12.sp, color = Sky)
                        }
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnBackPress = !busy)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Night) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                // Header
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0E1B2E))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onDismiss, enabled = !busy) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color(0xFFF1F5F9))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (isCreate) "Nueva memoria técnica" else "Memoria técnica #$memoryId",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF1F5F9)
                        )
                        Text(
                            if (isCreate) "IA, contenido, tablas y secciones" else "IA, contenido, tablas, fotos y Word",
                            fontSize = 12.5.sp,
                            color = Color(0xFF8DA6C4)
                        )
                    }
                }

                TabRow(
                    selectedTabIndex = tab,
                    containerColor = Color(0xFF0E1B2E),
                    contentColor = Sky
                ) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Contenido") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Tablas") })
                    if (!isCreate) {
                        Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Fotos / Word") })
                    }
                }

                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (error.isNotBlank()) {
                        Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (aiMsg.isNotBlank()) {
                        Text(
                            aiMsg,
                            color = if (aiOk) Emerald else MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    when (tab) {
                        0 -> {
                            // AI Autofill Box
                            if (vm != null && vm.online) {
                                FormGroup("Asistente IA y Autocompletado", step = 0, initiallyOpen = false) {
                                    Text(
                                        "Genera borradores técnicos y tablas sugeridas según las categorías elegidas y el reporte vinculado.",
                                        fontSize = 12.5.sp,
                                        color = Color(0xFF8DA6C4)
                                    )
                                    ReportInput(
                                        label = "Resumen o nota para que la IA redacte la solución (opcional)",
                                        value = aiHint,
                                        enabled = !busy && !attempted,
                                        singleLine = false,
                                        maxLines = 3
                                    ) { aiHint = it }
                                    GdsButton(
                                        onClick = {
                                            aiBusy = true; aiMsg = ""
                                            val payload = mapOf(
                                                "mode" to "autofill",
                                                "service_categories" to values["service_categories"].orEmpty(),
                                                "report_id" to values["report_id"].orEmpty(),
                                                "context_hint" to aiHint.trim()
                                            )
                                            vm.memoryAi(memoryId, payload) { res ->
                                                aiBusy = false
                                                res.fold({ obj ->
                                                    obj.getAsJsonObject("fields")?.entrySet()?.forEach { (k, v) ->
                                                        if (!v.isJsonNull && v.asString.isNotBlank() && values[k].isNullOrBlank()) {
                                                            onChange(k, v.asString)
                                                        }
                                                    }
                                                    obj.getAsJsonObject("tables")?.entrySet()?.forEach { (k, v) ->
                                                        if (!v.isJsonNull && v.asString.isNotBlank() && values[k].isNullOrBlank()) {
                                                            onChange(k, v.asString)
                                                        }
                                                    }
                                                    val warn = obj.get("warning")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
                                                    aiOk = true
                                                    aiMsg = warn.ifBlank { "Secciones y tablas vacías autocompletadas." }
                                                }, { e ->
                                                    aiOk = false
                                                    aiMsg = e.message ?: "Error al autocompletar con IA."
                                                })
                                            }
                                        },
                                        enabled = !busy && !attempted
                                    ) {
                                        Text("Autocompletar memoria con IA", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            var stepIndex = 1
                            memoryContentSections.forEach { sec ->
                                val secFields = sec.keys.mapNotNull { byKey[it] }
                                if (secFields.isNotEmpty()) {
                                    FormGroup(sec.title, step = stepIndex, fixed = true) {
                                        secFields.forEach { RenderField(it) }
                                    }
                                    stepIndex++
                                }
                            }

                            // Custom Content Blocks (secciones personalizadas)
                            if (byKey.containsKey("content_blocks_json")) {
                                val blocks = remember(values["content_blocks_json"]) {
                                    parseContentBlocks(values["content_blocks_json"].orEmpty())
                                }
                                fun updateBlocks(next: List<ContentBlockItem>) {
                                    onChange("content_blocks_json", Gson().toJson(next))
                                }
                                FormGroup("Secciones personalizadas (${blocks.size})", step = stepIndex, fixed = true) {
                                    Text(
                                        "Agrega apartados extra con título, subtítulo y contenido técnico para el documento Word.",
                                        fontSize = 12.5.sp,
                                        color = Color(0xFF8DA6C4)
                                    )
                                    blocks.forEachIndexed { idx, block ->
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color.White.copy(alpha = 0.04f))
                                                .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    "Sección extra #${idx + 1}",
                                                    Modifier.weight(1f),
                                                    fontWeight = FontWeight.Bold,
                                                    color = Sky
                                                )
                                                IconButton(
                                                    onClick = { updateBlocks(blocks.toMutableList().apply { removeAt(idx) }) },
                                                    enabled = !busy && !attempted
                                                ) {
                                                    Icon(Icons.Default.Delete, "Eliminar sección", tint = MaterialTheme.colorScheme.error)
                                                }
                                            }
                                            ReportInput("Título de sección", block.title, !busy && !attempted, singleLine = true, maxLines = 1) { t ->
                                                updateBlocks(blocks.toMutableList().apply { set(idx, block.copy(title = t)) })
                                            }
                                            ReportInput("Subtítulo (opcional)", block.subtitle, !busy && !attempted, singleLine = true, maxLines = 1) { s ->
                                                updateBlocks(blocks.toMutableList().apply { set(idx, block.copy(subtitle = s)) })
                                            }
                                            ReportInput("Contenido", block.body, !busy && !attempted, singleLine = false, maxLines = 6) { b ->
                                                updateBlocks(blocks.toMutableList().apply { set(idx, block.copy(body = b)) })
                                            }
                                            if (vm != null && vm.online) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                                    TextButton(
                                                        onClick = {
                                                            refineFieldWithAi("block_$idx", block.body) { refined ->
                                                                updateBlocks(blocks.toMutableList().apply { set(idx, block.copy(body = refined)) })
                                                            }
                                                        },
                                                        enabled = !busy && !attempted && block.body.isNotBlank()
                                                    ) {
                                                        Icon(Icons.Default.Edit, null, Modifier.size(15.dp), tint = Sky)
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("Refinar con IA", fontSize = 12.sp, color = Sky)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { updateBlocks(blocks + ContentBlockItem()) },
                                        enabled = !busy && !attempted,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Agregar sección personalizada")
                                    }
                                }
                                stepIndex++
                            }

                            if (extraFields.isNotEmpty()) {
                                FormGroup("Campos adicionales", step = stepIndex, fixed = true) {
                                    extraFields.forEach { RenderField(it) }
                                }
                            }
                        }

                        1 -> {
                            memoryTableSchemas.forEachIndexed { tIdx, schemaDef ->
                                if (byKey.containsKey(schemaDef.key)) {
                                    val raw = values[schemaDef.key].orEmpty()
                                    val rows = remember(raw, schemaDef.key) {
                                        parsePipeTable(raw, schemaDef.columns.size)
                                    }
                                    fun saveRows(next: List<List<String>>) {
                                        onChange(schemaDef.key, serializePipeTable(next))
                                    }
                                    FormGroup(
                                        "${schemaDef.title} (${rows.size})",
                                        step = tIdx + 1,
                                        initiallyOpen = rows.isNotEmpty() || tIdx == 0
                                    ) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedButton(
                                                onClick = {
                                                    if (rows.isEmpty()) saveRows(schemaDef.fallback)
                                                    else saveRows(rows + schemaDef.fallback)
                                                },
                                                enabled = !busy && !attempted,
                                                modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                                                shape = MaterialTheme.shapes.small,
                                                contentPadding = PaddingValues(horizontal = 8.dp)
                                            ) { Text("Sugerir", fontSize = 12.5.sp) }
                                            OutlinedButton(
                                                onClick = { saveRows(rows + listOf(List(schemaDef.columns.size) { "" })) },
                                                enabled = !busy && !attempted,
                                                modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                                                shape = MaterialTheme.shapes.small,
                                                contentPadding = PaddingValues(horizontal = 8.dp)
                                            ) { Text("+ Fila", fontSize = 12.5.sp) }
                                            if (rows.isNotEmpty()) {
                                                OutlinedButton(
                                                    onClick = { saveRows(emptyList()) },
                                                    enabled = !busy && !attempted,
                                                    modifier = Modifier.weight(0.9f).heightIn(min = 42.dp),
                                                    shape = MaterialTheme.shapes.small,
                                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                                ) { Text("Limpiar", fontSize = 12.5.sp) }
                                            }
                                        }

                                        if (rows.isEmpty()) {
                                            Text(
                                                "Sin filas. Pulsa Sugerir o + Fila para agregar.",
                                                fontSize = 12.5.sp,
                                                color = Color(0xFF8DA6C4)
                                            )
                                        } else {
                                            val hScroll = rememberScrollState()
                                            val colWidth = 128.dp
                                            val tableShape = RoundedCornerShape(10.dp)
                                            Column(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .clip(tableShape)
                                                    .border(1.dp, Color.White.copy(alpha = 0.14f), tableShape)
                                                    .horizontalScroll(hScroll)
                                            ) {
                                                // Table Header
                                                Row(
                                                    Modifier
                                                        .background(Color(0xFF102542))
                                                        .padding(vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        "#",
                                                        Modifier.width(34.dp).padding(horizontal = 8.dp),
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Sky
                                                    )
                                                    schemaDef.columns.forEach { colLabel ->
                                                        Text(
                                                            colLabel.uppercase(),
                                                            Modifier.width(colWidth).padding(horizontal = 8.dp),
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            letterSpacing = 0.4.sp,
                                                            color = Color(0xFF93C5FD),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Spacer(Modifier.width(40.dp))
                                                }
                                                HorizontalDivider(color = Color.White.copy(alpha = 0.14f))

                                                // Table Rows
                                                rows.forEachIndexed { rIdx, rowCells ->
                                                    val rowBg = if (rIdx % 2 == 0) Color.White.copy(alpha = 0.025f) else Color.White.copy(alpha = 0.055f)
                                                    Row(
                                                        Modifier
                                                            .background(rowBg)
                                                            .padding(vertical = 5.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            "${rIdx + 1}",
                                                            Modifier.width(34.dp).padding(horizontal = 8.dp),
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = Color(0xFF8DA6C4)
                                                        )
                                                        schemaDef.columns.forEachIndexed { cIdx, colLabel ->
                                                            val cellVal = rowCells.getOrNull(cIdx).orEmpty()
                                                            Box(
                                                                Modifier
                                                                    .width(colWidth)
                                                                    .padding(horizontal = 4.dp)
                                                                    .clip(RoundedCornerShape(6.dp))
                                                                    .background(Color(0xFF07111F))
                                                                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(6.dp))
                                                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                                                            ) {
                                                                if (cellVal.isEmpty()) {
                                                                    Text(
                                                                        colLabel,
                                                                        fontSize = 12.5.sp,
                                                                        color = Color(0xFF4B6482),
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                }
                                                                BasicTextField(
                                                                    value = cellVal,
                                                                    onValueChange = { nextVal ->
                                                                        val nextRow = rowCells.toMutableList().apply {
                                                                            while (size <= cIdx) add("")
                                                                            set(cIdx, nextVal)
                                                                        }
                                                                        saveRows(rows.toMutableList().apply { set(rIdx, nextRow) })
                                                                    },
                                                                    enabled = !busy && !attempted,
                                                                    singleLine = true,
                                                                    textStyle = TextStyle(
                                                                        color = Color(0xFFF1F5F9),
                                                                        fontSize = 13.sp,
                                                                        fontWeight = FontWeight.Medium
                                                                    ),
                                                                    cursorBrush = SolidColor(Sky),
                                                                    modifier = Modifier.fillMaxWidth()
                                                                )
                                                            }
                                                        }
                                                        IconButton(
                                                            onClick = { saveRows(rows.toMutableList().apply { removeAt(rIdx) }) },
                                                            enabled = !busy && !attempted,
                                                            modifier = Modifier.width(40.dp).height(34.dp)
                                                        ) {
                                                            Icon(
                                                                Icons.Default.Delete,
                                                                "Quitar fila",
                                                                tint = MaterialTheme.colorScheme.error,
                                                                modifier = Modifier.size(17.dp)
                                                            )
                                                        }
                                                    }
                                                    if (rIdx < rows.lastIndex) {
                                                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                                                    }
                                                }
                                            }
                                            Text(
                                                "Desliza horizontalmente para ver todas las columnas",
                                                fontSize = 11.5.sp,
                                                color = Color(0xFF647D9B)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        2 -> {
                            if (photoMsg.isNotBlank()) {
                                Text(
                                    photoMsg,
                                    color = if (photoOk) Emerald else MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            FormGroup("Agregar fotografía a la memoria", step = 1, fixed = true) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            try {
                                                val dir = File(context.cacheDir, "mobile_camera").apply { mkdirs() }
                                                val file = File.createTempFile("memory_${memoryId}_", ".jpg", dir)
                                                cameraPath = file.absolutePath
                                                cameraLauncher.launch(
                                                    FileProvider.getUriForFile(context, context.packageName + ".camera", file)
                                                )
                                            } catch (_: Exception) {
                                                cameraPath?.let { File(it).delete() }
                                                cameraPath = null
                                                photoOk = false
                                                photoMsg = "Cámara no disponible."
                                            }
                                        },
                                        enabled = !busy && vm != null && vm.online,
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Icon(painterResource(R.drawable.ic_evidence_camera), null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Cámara")
                                    }
                                    OutlinedButton(
                                        onClick = { galleryLauncher.launch("image/*") },
                                        enabled = !busy && vm != null && vm.online,
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Icon(painterResource(R.drawable.ic_evidence_gallery), null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Galería")
                                    }
                                }

                                photoPreview?.let { bmp ->
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Vista previa",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(190.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF020812))
                                    )
                                    ReportLabel("Sección en el documento")
                                    Box {
                                        OutlinedButton(
                                            onClick = { showSectionMenu = true },
                                            enabled = !busy,
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                            shape = MaterialTheme.shapes.small
                                        ) {
                                            Text(memoryPhotoSections.firstOrNull { it.first == photoSection }?.second ?: "Anexos")
                                        }
                                        DropdownMenu(expanded = showSectionMenu, onDismissRequest = { showSectionMenu = false }) {
                                            memoryPhotoSections.forEach { (key, label) ->
                                                DropdownMenuItem(
                                                    text = { Text(label) },
                                                    onClick = { photoSection = key; showSectionMenu = false }
                                                )
                                            }
                                        }
                                    }
                                    ReportInput(
                                        label = "Descripción de la imagen",
                                        value = photoDesc,
                                        enabled = !busy,
                                        singleLine = false,
                                        maxLines = 3
                                    ) { photoDesc = it }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { photoPreview = null; photoDesc = "" },
                                            enabled = !busy,
                                            modifier = Modifier.weight(0.8f).heightIn(min = 48.dp),
                                            shape = MaterialTheme.shapes.small
                                        ) { Text("Descartar") }
                                        GdsButton(
                                            onClick = {
                                                val controller = vm ?: return@GdsButton
                                                try {
                                                    val encoded = encodeMemoryBitmap(bmp)
                                                    photoBusy = true; photoMsg = ""
                                                    controller.uploadMemoryPhoto(memoryId, encoded, photoDesc.trim(), photoSection) { res ->
                                                        photoBusy = false
                                                        res.fold({
                                                            photoOk = true
                                                            photoMsg = "Fotografía agregada a la memoria #$memoryId."
                                                            photoPreview = null; photoDesc = ""
                                                        }, { e ->
                                                            photoOk = false
                                                            photoMsg = e.message ?: "No se pudo subir la imagen."
                                                        })
                                                    }
                                                } catch (e: Exception) {
                                                    photoOk = false
                                                    photoMsg = e.localizedMessage ?: "Imagen inválida."
                                                }
                                            },
                                            enabled = !busy && vm != null && vm.online,
                                            modifier = Modifier.weight(1.2f)
                                        ) { Text("Subir imagen", fontWeight = FontWeight.Bold) }
                                    }
                                }
                            }

                            FormGroup("Exportar y acciones", step = 2, fixed = true) {
                                AdminWord11("memorias", memoryId)
                                otherActions.forEach { opt ->
                                    OutlinedButton(
                                        onClick = { onSelectOtherAction(opt) },
                                        enabled = !busy,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                        shape = MaterialTheme.shapes.small,
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                    ) { Text(opt.label) }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                }

                // Bottom bar
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0E1B2E))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !busy,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.small
                    ) { Text(if (tab == 2) "Cerrar" else "Cancelar") }
                    if (tab != 2) {
                        Button(
                            onClick = onSubmit,
                            enabled = canSubmit && !busy,
                            modifier = Modifier.weight(1.4f).heightIn(min = 48.dp),
                            shape = MaterialTheme.shapes.small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF1565C0),
                                contentColor = Color.White,
                                disabledContainerColor = Color(0xFF1A3150),
                                disabledContentColor = Color(0xFF8DA6C4)
                            )
                        ) {
                            Text(
                                when {
                                    attempted -> "Reintentar"
                                    isCreate -> "Crear memoria"
                                    else -> "Guardar cambios"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
