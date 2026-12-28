package com.gds.movil

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File

private data class ReportSectionDef(
    val title: String,
    val keys: List<String>
)

private val reportFormSections = listOf(
    ReportSectionDef(
        "Datos del cliente",
        listOf("cliente", "direccion", "ciudad", "cliente_telefono", "cliente_contacto")
    ),
    ReportSectionDef(
        "Servicio y referencia",
        listOf("tipo_servicio", "tipo", "cotizacion_numero", "forma_pago", "inst_especificacion", "inst_descripcion", "descripcion")
    ),
    ReportSectionDef(
        "Programación de visita y personal",
        listOf("proyectista", "tecnico", "vehicle_id", "conductor_id", "fecha", "inicio", "fin", "colaboradores", "plazo")
    ),
    ReportSectionDef(
        "Falla y solución",
        listOf("falla_comun", "falla_otro", "solucion", "materiales_extras")
    ),
    ReportSectionDef(
        "Validación y notas",
        listOf("validado_por", "validado_ref", "notas")
    )
)

private val reportFieldLabels = mapOf(
    "cliente" to "Cliente",
    "direccion" to "Dirección",
    "ciudad" to "Ciudad",
    "cliente_telefono" to "Teléfono del cliente",
    "cliente_contacto" to "Contacto del cliente",
    "tipo_servicio" to "Tipo de servicio",
    "tipo" to "Tipo de servicio",
    "cotizacion_numero" to "N.º de cotización",
    "forma_pago" to "Forma de pago",
    "inst_especificacion" to "Especificación técnica",
    "inst_descripcion" to "Descripción de la instalación",
    "descripcion" to "Descripción del servicio",
    "proyectista" to "Proyectista asignado",
    "tecnico" to "Personal técnico",
    "fecha" to "Fecha prevista (AAAA-MM-DD)",
    "inicio" to "Hora de inicio (HH:mm)",
    "fin" to "Hora de fin (HH:mm)",
    "colaboradores" to "Colaboradores externos",
    "plazo" to "Fecha límite de entrega (SLA)",
    "falla_comun" to "Falla común",
    "falla_otro" to "Otra falla",
    "solucion" to "Solución aplicada",
    "materiales_extras" to "Materiales extras",
    "validado_por" to "Validado por",
    "validado_ref" to "Referencia de validación",
    "notas" to "Notas adicionales"
)

private val multilineReportKeys = setOf(
    "direccion", "inst_especificacion", "inst_descripcion", "descripcion", "colaboradores", "solucion", "materiales_extras", "notas"
)

private fun encodeReportBitmap(bitmap: Bitmap, signature: Boolean = false): String {
    val scale = minOf(1f, 1200f / maxOf(bitmap.width, bitmap.height))
    val small = if (scale < 1f) {
        Bitmap.createScaledBitmap(
            bitmap,
            maxOf(1, (bitmap.width * scale).toInt()),
            maxOf(1, (bitmap.height * scale).toInt()),
            true
        )
    } else bitmap
    val bytes = ByteArrayOutputStream()
    check(small.compress(if (signature) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 78, bytes))
    val raw = bytes.toByteArray()
    require(raw.size <= 900_000) { "Imagen demasiado grande" }
    return Base64.encodeToString(raw, Base64.NO_WRAP)
}

internal fun OpField09.isTransportField() =
    key == "vehicle_id" || key == "conductor_id" || key.startsWith("conductor_id_")

@Composable
internal fun TransportSelector(field: OpField09, value: String, enabled: Boolean, select: (String) -> Unit) {
    var open by remember(field.key) { mutableStateOf(false) }
    val vehicle = field.key == "vehicle_id"
    val current = field.options.firstOrNull { it.value == value }
    val clearLabel = if (vehicle) "Sin vehículo" else "Sin conductor"
    ReportLabel(field.label + " (opcional)")
    OutlinedButton(
        onClick = { open = true },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.small
    ) {
        Text(current?.label ?: if (value.isEmpty()) clearLabel else "Asignación actual #$value")
    }
    if (open && enabled) {
        var query by remember { mutableStateOf("") }
        val results = field.options.filter { it.value.isNotEmpty() && it.label.contains(query.trim(), true) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(field.label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        label = { Text(if (vehicle) "Nombre o placas" else "Nombre o usuario") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (results.isEmpty()) Text(if (query.isBlank()) "Sin opciones disponibles" else "Sin coincidencias")
                    LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(results, key = { it.value }) { option ->
                            TextButton(
                                onClick = { select(option.value); open = false },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text(option.label, Modifier.weight(1f))
                                RadioButton(selected = option.value == value, onClick = null)
                            }
                        }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancelar") } },
            confirmButton = { TextButton(onClick = { select(""); open = false }) { Text(clearLabel) } }
        )
    }
}

private fun loadReportBitmap(context: android.content.Context, uri: Uri): Bitmap {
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
private fun AssignTechnicians(
    field: OpField09, caption: String, value: String, enabled: Boolean, change: (String) -> Unit
) {
    val ids = value.split(',').filter(String::isNotBlank).toSet()
    var expanded by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    ReportLabel(caption)
    if (field.options.isEmpty()) {
        Text("No hay técnicos disponibles.", color = Color(0xFFFBBF24))
        return
    }
    val names = field.options.filter { it.value in ids }.joinToString { it.label }
    if (names.isNotEmpty()) Text(names, color = Color.White, style = MaterialTheme.typography.bodyMedium)
    OutlinedButton(
        onClick = { expanded = !expanded; filter = "" },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small
    ) {
        Text(when {
            expanded -> "Cerrar lista (${ids.size})"
            ids.isEmpty() -> "Seleccionar técnicos"
            else -> "Cambiar selección (${ids.size})"
        })
    }
    if (expanded) {
        if (ids.size >= 20) Text("Máximo de 20 técnicos por visita.", color = Color(0xFFFBBF24))
        if (field.options.size > 5) {
            ReportInput("Buscar técnico", filter, enabled, singleLine = true) { filter = it }
        }
        val visible = field.options.filter { it.label.contains(filter.trim(), ignoreCase = true) }
        if (visible.isEmpty()) Text("Sin coincidencias", color = Color(0xFFBAD1EA))
        Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
            visible.forEach { option ->
                val checked = option.value in ids
                val selectable = enabled && (checked || ids.size < 20)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(checked, selectable, role = androidx.compose.ui.semantics.Role.Checkbox) { selected ->
                            val next = if (selected) ids + option.value else ids - option.value
                            change(next.joinToString(","))
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked, onCheckedChange = null, enabled = selectable)
                    Text(option.label, Modifier.padding(start = 10.dp), color = Color.White)
                }
            }
        }
    }
}

@Composable
internal fun FullReportFormDialog(
    clients: CreationClients?,
    reportId: Long,
    title: String,
    subtitle: String,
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
    var tab by rememberSaveable(reportId) { mutableIntStateOf(0) }

    // Evidence state
    var photoDesc by remember(reportId) { mutableStateOf("") }
    var photoPreview by remember(reportId) { mutableStateOf<Bitmap?>(null) }
    var cameraPath by rememberSaveable(reportId) { mutableStateOf<String?>(null) }
    var evidenceBusy by remember(reportId) { mutableStateOf(false) }
    var evidenceMsg by remember(reportId) { mutableStateOf("") }
    var evidenceOk by remember(reportId) { mutableStateOf(false) }

    val strokes = remember(reportId) { mutableStateListOf<List<Offset>>() }
    var canvasWidth by remember(reportId) { mutableStateOf(1f) }
    var canvasHeight by remember(reportId) { mutableStateOf(1f) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = cameraPath?.let { File(it) }
        try {
            if (ok && file != null) photoPreview = loadReportBitmap(context, Uri.fromFile(file))
        } catch (_: Exception) {
            evidenceOk = false
            evidenceMsg = "No se pudo leer la fotografía."
        } finally {
            file?.delete()
            cameraPath = null
        }
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                photoPreview = loadReportBitmap(context, uri)
                evidenceMsg = ""
            } catch (_: Exception) {
                evidenceOk = false
                evidenceMsg = "No se pudo leer la imagen seleccionada."
            }
        }
    }

    val byKey = remember(schema) { schema.associateBy { it.key } }
    val groupedKeys = remember(reportFormSections) { reportFormSections.flatMap { it.keys }.toSet() }
    val isCreate = reportId <= 0L
    val adminForm = vm?.user?.role == "admin"
    val adminCreate = isCreate && adminForm
    val lookup = remember(reportId) { mutableStateOf<ClientLookup?>(null) }
    // Keep the active lookup alive while the admin switches to evidence or management.
    val location = if (clients != null && vm?.user?.role == "admin" &&
        (isCreate || ("lat" in byKey && "lng" in byKey))) {
        clientLocationEditor(reportId, values, !loading && !attempted, lookup, onChange = clients.applyFields)
    } else null
    val extraFields = remember(schema, location != null) {
        schema.filter { it.key !in groupedKeys && !it.isTransportField() && (location == null || it.key !in setOf("lat", "lng")) }
    }
    val busy = loading || evidenceBusy
    var showMissing by remember(reportId) { mutableStateOf(false) }
    val missing = if (adminForm) schema.filter {
        (it.required || it.key == "cliente") && values[it.key].isNullOrBlank()
    } else emptyList()
    val pendingEvidence = adminForm && !isCreate && (photoPreview != null || strokes.any { it.size > 1 })
    val adminReady = !busy && !pendingEvidence && lookup.value == null && (canSubmit || missing.isNotEmpty())
    fun saveService() {
        if (busy || pendingEvidence || lookup.value != null) return
        if (missing.isNotEmpty()) showMissing = true
        else if (canSubmit) onSubmit()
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
                            title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF1F5F9)
                        )
                        if (adminForm) {
                            val status = when {
                                loading -> if (isCreate) "Guardando servicio…" else "Guardando cambios…"
                                evidenceBusy -> "Enviando evidencia…"
                                pendingEvidence -> "Envía o descarta lo pendiente en Evidencias"
                                lookup.value != null -> "Ubicando al cliente…"
                                missing.isNotEmpty() -> "Falta completar · " + (reportFieldLabels[missing.first().key] ?: missing.first().label)
                                vm?.online == false -> "Sin conexión al servidor"
                                vm?.busy == true -> "Sincronizando…"
                                attempted -> "Pendiente de confirmación"
                                else -> if (isCreate) "Listo para guardar" else "Datos del reporte"
                            }
                            Text(status, fontSize = 12.sp, color = Color(0xFFBAD1EA))
                        } else if (subtitle.isNotBlank()) {
                            Text(subtitle, fontSize = 12.5.sp, color = Color(0xFF8DA6C4))
                        }
                    }
                    if (adminForm) {
                        Button(
                            onClick = ::saveService,
                            enabled = adminReady,
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            shape = MaterialTheme.shapes.small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF1565C0), contentColor = Color.White,
                                disabledContainerColor = Color(0xFF284669), disabledContentColor = Color(0xFFD1E4FF)
                            )
                        ) {
                            Text(if (attempted && !loading) "Reintentar" else "Guardar", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (showMissing && missing.isNotEmpty()) {
                    AlertDialog(
                        onDismissRequest = { showMissing = false },
                        title = { Text("Completa estos datos para guardar") },
                        text = {
                            Text(missing.joinToString("\n") { "• " + (reportFieldLabels[it.key] ?: it.label) },
                                modifier = Modifier.verticalScroll(rememberScrollState()))
                        },
                        confirmButton = {
                            TextButton(onClick = { showMissing = false }) { Text("Continuar captura") }
                        }
                    )
                }

                // Tabs
                if (!isCreate) {
                    TabRow(
                        selectedTabIndex = tab,
                        containerColor = Color(0xFF0E1B2E),
                        contentColor = Sky
                    ) {
                        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Datos") })
                        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Evidencias") })
                        Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Gestión (${otherActions.size})") })
                    }
                }

                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }

                // Content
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

                    when (tab) {
                        0 -> {
                            @Composable
                            fun RenderField(f: OpField09) {
                                val value = values[f.key].orEmpty()
                                val baseLabel = reportFieldLabels[f.key] ?: f.label
                                val caption = if (f.required) "$baseLabel *" else baseLabel
                                if (clients != null && (f.key == "cliente" || f.key == "direccion")) {
                                    ClientHistoryInput(f.key, caption, value, !loading && !attempted,
                                        clients.search, { clients.select(it, survey = false) }) { onChange(f.key, it) }
                                } else if (f.isTransportField()) {
                                    TransportSelector(f, value, !loading && !attempted) { onChange(f.key, it) }
                                } else if (adminCreate && f.key == "tecnico" && f.multiple) {
                                    AssignTechnicians(f, caption, value, !loading && !attempted) { onChange(f.key, it) }
                                } else if (f.multiple) {
                                    ReportLabel(caption)
                                    val selectedIds = value.split(',').filter { it.isNotBlank() }.toSet()
                                    if (f.options.isEmpty()) Text("Sin opciones disponibles.", color = Color(0xFF8DA6C4))
                                    f.options.forEach { option ->
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(
                                                checked = option.value in selectedIds,
                                                onCheckedChange = { checked ->
                                                    val next = if (checked) selectedIds + option.value else selectedIds - option.value
                                                    onChange(f.key, next.joinToString(","))
                                                },
                                                enabled = !loading && !attempted
                                            )
                                            Text(option.label)
                                        }
                                    }
                                } else if (f.options.isNotEmpty()) {
                                    var show by remember(f.key) { mutableStateOf(false) }
                                    ReportLabel(caption)
                                    Box {
                                        OutlinedButton(
                                            onClick = { show = true },
                                            enabled = !loading && !attempted,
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
                                    val isMultiline = f.key in multilineReportKeys
                                    ReportInput(
                                        label = caption,
                                        value = value,
                                        enabled = !loading && !attempted,
                                        singleLine = !isMultiline,
                                        maxLines = if (isMultiline) 6 else 1
                                    ) { next -> onChange(f.key, next) }
                                }
                            }

                            if (location != null && clients != null) {
                                ClientLocationFields(location, schema, values, !loading && !attempted,
                                    clients.search, includeCommercial = false)
                            }
                            var stepIndex = if (location != null) 3 else 1
                            reportFormSections.forEach { section ->
                                if (location != null && "cliente" in section.keys) return@forEach
                                val sectionFields = section.keys.flatMap { key ->
                                    if (key == "conductor_id") schema.filter { it.key == key || it.key.startsWith("conductor_id_") }
                                    else listOfNotNull(byKey[key])
                                }
                                if (sectionFields.isNotEmpty()) {
                                    FormGroup(section.title, step = stepIndex, fixed = true) {
                                        sectionFields.forEach { field -> RenderField(field) }
                                    }
                                    stepIndex++
                                }
                            }
                            if (extraFields.isNotEmpty()) {
                                FormGroup("Otros datos", step = stepIndex, fixed = true) {
                                    extraFields.forEach { field -> RenderField(field) }
                                }
                            }
                        }

                        1 -> {
                            if (evidenceMsg.isNotBlank()) {
                                Text(
                                    evidenceMsg,
                                    color = if (evidenceOk) Color(0xFF8FF0C4) else MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            FormGroup("Fotografías de evidencia", step = 1, fixed = true) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            try {
                                                val dir = File(context.cacheDir, "mobile_camera").apply { mkdirs() }
                                                val file = File.createTempFile("report_${reportId}_", ".jpg", dir)
                                                cameraPath = file.absolutePath
                                                cameraLauncher.launch(
                                                    FileProvider.getUriForFile(context, context.packageName + ".camera", file)
                                                )
                                            } catch (_: Exception) {
                                                cameraPath?.let { File(it).delete() }
                                                cameraPath = null
                                                evidenceOk = false
                                                evidenceMsg = "Cámara no disponible en este dispositivo."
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
                                        contentDescription = "Vista previa de fotografía",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(190.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF020812))
                                    )
                                    ReportInput(
                                        label = "Descripción de la foto",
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
                                                    val encoded = encodeReportBitmap(bmp, false)
                                                    evidenceBusy = true; evidenceMsg = ""
                                                    controller.uploadAdminEvidence(reportId, "photo", photoDesc.trim(), encoded) { res ->
                                                        evidenceBusy = false
                                                        res.fold({
                                                            evidenceOk = true
                                                            evidenceMsg = "Fotografía subida correctamente al reporte #$reportId."
                                                            photoPreview = null; photoDesc = ""
                                                        }, { e ->
                                                            evidenceOk = false
                                                            evidenceMsg = e.message ?: "No se pudo subir la fotografía."
                                                        })
                                                    }
                                                } catch (e: Exception) {
                                                    evidenceOk = false
                                                    evidenceMsg = e.localizedMessage ?: "Error al procesar la imagen."
                                                }
                                            },
                                            enabled = !busy && vm != null && vm.online,
                                            modifier = Modifier.weight(1.2f)
                                        ) { Text("Subir foto", fontWeight = FontWeight.Bold) }
                                    }
                                }
                            }

                            FormGroup("Firma del cliente", step = 2, fixed = true) {
                                FieldHeading("Traza la firma dentro del recuadro", Icons.Default.Edit)
                                Canvas(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(180.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .semantics { contentDescription = "Área de firma del cliente" }
                                        .background(Color.White)
                                        .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                                        .onSizeChanged {
                                            canvasWidth = it.width.toFloat().coerceAtLeast(1f)
                                            canvasHeight = it.height.toFloat().coerceAtLeast(1f)
                                        }
                                        .pointerInput(reportId) {
                                            detectDragGestures(onDragStart = { p -> strokes.add(listOf(p)) }) { change, _ ->
                                                change.consume()
                                                if (strokes.isNotEmpty()) {
                                                    strokes[strokes.lastIndex] = strokes.last() + change.position
                                                }
                                            }
                                        }
                                ) {
                                    strokes.forEach { stroke ->
                                        stroke.zipWithNext().forEach { (a, b) ->
                                            drawLine(Color.Black, a, b, strokeWidth = 4f)
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { strokes.clear() },
                                        enabled = !busy,
                                        modifier = Modifier.weight(0.8f).heightIn(min = 48.dp),
                                        shape = MaterialTheme.shapes.small
                                    ) { Text("Limpiar") }
                                    GdsButton(
                                        onClick = {
                                            val controller = vm ?: return@GdsButton
                                            try {
                                                val img = Bitmap.createBitmap(1000, 400, Bitmap.Config.ARGB_8888)
                                                val c = android.graphics.Canvas(img)
                                                c.drawColor(android.graphics.Color.WHITE)
                                                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                                    color = android.graphics.Color.BLACK
                                                    strokeWidth = 4f
                                                    strokeCap = android.graphics.Paint.Cap.ROUND
                                                }
                                                strokes.forEach { line ->
                                                    line.zipWithNext().forEach { (a, b) ->
                                                        c.drawLine(
                                                            a.x / canvasWidth * 1000, a.y / canvasHeight * 400,
                                                            b.x / canvasWidth * 1000, b.y / canvasHeight * 400,
                                                            paint
                                                        )
                                                    }
                                                }
                                                val encoded = encodeReportBitmap(img, true)
                                                evidenceBusy = true; evidenceMsg = ""
                                                controller.uploadAdminEvidence(reportId, "signature", "", encoded) { res ->
                                                    evidenceBusy = false
                                                    res.fold({
                                                        evidenceOk = true
                                                        evidenceMsg = "Firma guardada correctamente en el reporte #$reportId."
                                                        strokes.clear()
                                                    }, { e ->
                                                        evidenceOk = false
                                                        evidenceMsg = e.message ?: "No se pudo guardar la firma."
                                                    })
                                                }
                                            } catch (e: Exception) {
                                                evidenceOk = false
                                                evidenceMsg = e.localizedMessage ?: "Error al procesar la firma."
                                            }
                                        },
                                        enabled = !busy && vm != null && vm.online && strokes.any { it.size > 1 },
                                        modifier = Modifier.weight(1.2f)
                                    ) { Text("Guardar firma", fontWeight = FontWeight.Bold) }
                                }
                            }
                        }

                        2 -> {
                            FormGroup("Personal, visitas, materiales y gastos", step = 1, fixed = true) {
                                if (otherActions.isEmpty()) {
                                    Text(
                                        "No hay acciones adicionales disponibles para el estado actual del reporte.",
                                        color = Color(0xFF8DA6C4)
                                    )
                                } else {
                                    otherActions.forEach { opt ->
                                        OutlinedButton(
                                            onClick = { onSelectOtherAction(opt) },
                                            enabled = !busy,
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                            shape = MaterialTheme.shapes.small
                                        ) {
                                            Text(opt.label)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (attempted && !loading && tab == 0) {
                        Text(
                            "Si no hubo confirmación, reintenta la misma solicitud o actualiza el registro.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF8DA6C4)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }

                // Bottom action bar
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
                        modifier = Modifier.weight(if (tab == 0) 1f else 1f).heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.small
                    ) { Text(if (tab == 0) "Cancelar" else "Cerrar") }
                    if (tab == 0) {
                        Button(
                            onClick = ::saveService,
                            enabled = if (adminForm) adminReady else canSubmit && lookup.value == null,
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
                                    lookup.value != null -> "Ubicando…"
                                    adminForm && loading -> "Guardando…"
                                    attempted -> "Reintentar"
                                    isCreate -> "Crear servicio"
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
