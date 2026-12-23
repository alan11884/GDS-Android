package com.gds.movil

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

private enum class SurveyPart(val title: String, val shortTitle: String, val keys: List<String>) {
    CLIENT("Datos del cliente y proyecto", "Cliente y proyecto", listOf(
        "titulo_proyecto", "cliente_nombre", "cliente_direccion", "cliente_telefono", "cliente_contacto", "ciudad")),
    TIME("Control de tiempo", "Horario", listOf("fecha", "hora_inicio", "hora_fin")),
    LOCATION("Ubicación GPS", "Ubicación", listOf("lat", "lng", "latitud", "longitud")),
    TEAM("Asignación de personal", "Personal", listOf(
        "proyectista", "proyectistas", "tecnico", "tecnicos", "cotizador", "cotizadores",
        "asistentes_levantamiento", "personal_ejecucion")),
    DETAILS("Descripción detallada", "Descripción", listOf("descripcion")),
    PROPOSAL("Propuestas técnicas", "Propuestas", listOf("materiales_sugeridos", "servicios_propuestos")),
    SIGNOFF("Finalización", "Finalización", listOf("elaboro", "elaboro_nombre")),
    OTHER("Datos adicionales", "Otros datos", emptyList())
}

private val surveyHints = mapOf(
    "titulo_proyecto" to "Ej. Instalación de alarma en almacén",
    "cliente_nombre" to "Nombre o razón social",
    "cliente_direccion" to "Dirección exacta del sitio",
    "cliente_telefono" to "+52 228 123 4567",
    "cliente_contacto" to "Persona de contacto",
    "ciudad" to "Ej. Xalapa, Ver.",
    "fecha" to "AAAA-MM-DD", "hora_inicio" to "HH:mm", "hora_fin" to "HH:mm",
    "descripcion" to "Propósito, alcance y detalles técnicos del levantamiento",
    "materiales_sugeridos" to "Equipos, cables, conectores y accesorios",
    "servicios_propuestos" to "Instalación, configuración y puesta en marcha"
)

// Preserve every field supplied by Django, including unfamiliar keys and role-specific options.
private fun surveySections(schema: List<OpField09>) = schema.groupBy { field ->
    SurveyPart.entries.firstOrNull { field.key in it.keys }
        ?: if (field.multiple || field.key.startsWith("proyectista_") ||
            field.key.startsWith("tecnico_") || field.key.startsWith("cotizador_")) SurveyPart.TEAM
        else SurveyPart.OTHER
}.toSortedMap().map { (section, fields) ->
    section to fields.sortedBy { section.keys.indexOf(it.key).let { i -> if (i < 0) Int.MAX_VALUE else i } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SurveyDate(label: String, value: String, enabled: Boolean, change: (String) -> Unit) {
    var calendar by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ReportLabel(label)
        OutlinedTextField(value, change, enabled = enabled, singleLine = true,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            shape = MaterialTheme.shapes.small, colors = fieldColors(),
            placeholder = { Text("AAAA-MM-DD") },
            trailingIcon = {
                IconButton(onClick = { calendar = true }, enabled = enabled) {
                    Icon(Icons.Default.DateRange, "Seleccionar fecha")
                }
            })
    }
    if (calendar && enabled) {
        val initial = remember(value) {
            runCatching { LocalDate.parse(value) }.getOrNull()?.takeIf { it.year in 1900..2100 }
                ?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        }
        val picker = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(onDismissRequest = { calendar = false }, confirmButton = {
            TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                picker.selectedDateMillis?.let {
                    change(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString())
                }
                calendar = false
            }) { Text("Aceptar") }
        }, dismissButton = {
            TextButton(onClick = { calendar = false }) { Text("Cancelar") }
        }) { DatePicker(state = picker) }
    }
}

@Composable
private fun SurveyInput(field: OpField09, value: String, enabled: Boolean, change: (String) -> Unit) {
    val label = field.label + if (field.required) " *" else ""
    when {
        field.multiple -> {
            val selected = value.split(',').filter(String::isNotBlank).toSet()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { ReportLabel(label) }
                AdminTag(selected.size.toString(), Sky)
            }
            if (field.options.isEmpty()) Text("Sin personal disponible.", color = AdminMuted)
            field.options.forEach { option ->
                val checked = option.value in selected
                Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                    .background(if (checked) MaterialTheme.colorScheme.primaryContainer else Night)
                    .toggleable(checked, enabled, Role.Checkbox) { add ->
                        change((if (add) selected + option.value else selected - option.value).joinToString(","))
                    }.heightIn(min = 48.dp).padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Checkbox(checked, onCheckedChange = null, enabled = enabled)
                    Text(option.label, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        field.options.isNotEmpty() -> {
            var show by remember(field.key) { mutableStateOf(false) }
            ReportLabel(label)
            Box {
                OutlinedButton(onClick = { show = true }, enabled = enabled,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = MaterialTheme.shapes.small) {
                    Text(field.options.firstOrNull { it.value == value }?.label ?: "Seleccionar", Modifier.weight(1f))
                    Icon(Icons.Default.ArrowDropDown, null)
                }
                DropdownMenu(expanded = show && enabled, onDismissRequest = { show = false }) {
                    field.options.forEach { option ->
                        DropdownMenuItem(text = { Text(option.label) }, onClick = { change(option.value); show = false })
                    }
                }
            }
        }
        field.key == "fecha" -> SurveyDate(label, value, enabled, change)
        field.key == "hora_inicio" || field.key == "hora_fin" -> {
            val start = field.key == "hora_inicio"
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                ReportInput(label, value, enabled, "HH:mm", singleLine = true, change = change)
                FilledTonalButton(
                    onClick = { change(LocalTime.now().withSecond(0).withNano(0).toString()) },
                    enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.small, contentPadding = PaddingValues(horizontal = 5.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (start) Color(0xFF123735) else Color(0xFF193357),
                        contentColor = if (start) Emerald else Sky)
                ) { Text(if (start) "Marcar inicio" else "Marcar fin") }
            }
        }
        else -> {
            val lines = when (field.key) {
                "descripcion" -> 4
                "materiales_sugeridos", "servicios_propuestos" -> 3
                else -> 1
            }
            val hidden = field.key == "password"
            ReportInput(label, value, enabled, surveyHints[field.key].orEmpty(), lines = lines,
                maxLines = if (hidden) 1 else 4, singleLine = hidden,
                icon = when (field.key) {
                    "cliente_direccion" -> Icons.Default.Place
                    "cliente_nombre" -> Icons.Default.Person
                    else -> null
                },
                transform = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
                change = change)
        }
    }
}

@Composable
private fun SurveySection(index: Int, part: SurveyPart, schema: List<OpField09>,
                          clients: CreationClients?, location: ClientLocationEditor?,
                          values: Map<String, String>, enabled: Boolean, change: (String, String) -> Unit,
                          refine: ((String) -> Unit)? = null, aiAvailable: Boolean = false) {
    val required = schema.filter { it.required }
    val missing = required.count { values[it.key].isNullOrBlank() }
    val shape = MaterialTheme.shapes.medium
    Column(Modifier.fillMaxWidth().clip(shape).background(sectionFill).border(1.dp, sectionBorder, shape)) {
        SectionHeading(part.title, index + 1, muted = true) {
            when {
                required.isEmpty() -> Text("Opcional", color = Sky, style = MaterialTheme.typography.labelMedium)
                missing == 0 -> Icon(Icons.Default.CheckCircle, "Campos obligatorios completos", tint = Emerald)
                else -> Text("${required.size - missing}/${required.size}", color = Sky, fontWeight = FontWeight.Bold)
            }
        }
        HorizontalDivider(color = sectionBorder)
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            @Composable
            fun Input(field: OpField09) {
                if (location != null && clients != null && field.key in listOf("cliente_nombre", "cliente_direccion")) {
                    val lookup = if (field.key == "cliente_nombre") "cliente" else "direccion"
                    val label = field.label + if (field.required) " *" else ""
                    ClientHistoryInput(lookup, label, values[field.key].orEmpty(), enabled,
                        clients.search, location.select) { change(field.key, it) }
                } else {
                    SurveyInput(field, values[field.key].orEmpty(), enabled) { change(field.key, it) }
                }
                if (refine != null && field.key in surveyAiLabels) {
                    OutlinedButton(onClick = { refine(field.key) },
                        enabled = aiAvailable && !values[field.key].isNullOrBlank(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.small) {
                        Icon(Icons.Default.Edit, null, Modifier.size(18.dp))
                        Text("Refinar con IA", Modifier.padding(start = 7.dp))
                    }
                }
            }
            val byKey = schema.associateBy { it.key }
            schema.forEach { field ->
                when (field.key) {
                    "hora_inicio", "cliente_telefono" -> {
                        val next = byKey[if (field.key == "hora_inicio") "hora_fin" else "cliente_contacto"]
                        if (next == null) Input(field) else FieldPair({ Input(field) }, { Input(next) })
                    }
                    "hora_fin" -> if ("hora_inicio" !in byKey) Input(field)
                    "cliente_contacto" -> if ("cliente_telefono" !in byKey) Input(field)
                    else -> Input(field)
                }
            }
        }
    }
}

@Composable
internal fun SiteSurveyDialog(
    clients: CreationClients?,
    schema: List<OpField09>, values: Map<String, String>, loading: Boolean, attempted: Boolean,
    canSubmit: Boolean, message: String, draft: Boolean = false,
    change: (String, String) -> Unit, close: () -> Unit, submit: () -> Unit,
    title121: String, surveyId121: Long = 0L, local121: Boolean = false,
    online121: Boolean = true, conflict121: Boolean = false, draftError121: Boolean = false, recovered121: Boolean = false,
    evidence: SurveyEvidenceDraft? = null,
    saveLocal: (() -> Unit)? = null, hasChanges: Boolean = false,
    onAi121: (Map<String,String>) -> Unit = {}, onDiscard121: () -> Unit = {}
) {
    val creating = surveyId121 == 0L
    val formFields = remember(schema, creating) {
        if (!creating) schema else schema.map { field ->
            if (field.key in listOf("titulo_proyecto", "cliente_nombre", "fecha")) field.copy(required = true)
            else field
        }
    }
    val hasMap = clients != null && (creating || formFields.any { it.key == "lat" } && formFields.any { it.key == "lng" })
    val sections = remember(formFields, hasMap) {
        val groups = surveySections(formFields)
        if (!hasMap) groups else groups.filterNot { it.first == SurveyPart.LOCATION }.toMutableList().apply {
            val afterClient = indexOfFirst { it.first == SurveyPart.CLIENT } + 1
            add(afterClient, SurveyPart.LOCATION to emptyList())
        }
    }
    val lookup = remember(surveyId121) { mutableStateOf<ClientLookup?>(null) }
    val location = if (hasMap) {
        val mapped = values + mapOf(
            "cliente" to values["cliente_nombre"].orEmpty(),
            "direccion" to values["cliente_direccion"].orEmpty()
        )
        clientLocationEditor(surveyId121, mapped, !loading && !attempted, lookup) { changes ->
            clients.applyFields(changes.mapKeys { (key, _) ->
                when (key) {
                    "cliente" -> "cliente_nombre"
                    "direccion" -> "cliente_direccion"
                    else -> key
                }
            })
        }
    } else null
    val locating = lookup.value != null
    val readyToSave = canSubmit && !locating
    fun editSurvey(key: String, text: String) {
        if (location != null && (key == "cliente_direccion" || key == "ciudad")) {
            location.edit(if (key == "ciudad") key else "direccion", text)
        } else change(key, text)
    }
    var assistant by remember(surveyId121) { mutableStateOf<String?>(null) }
    var discard121 by remember(surveyId121){mutableStateOf(false)}
    var photoEditor by androidx.compose.runtime.saveable.rememberSaveable(surveyId121) { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val canAdd = evidence != null && !loading && !attempted && !conflict121
    val aiEnabled121=local121&&!loading&&!attempted&&!conflict121&&!draftError121
    val required = remember(formFields) { formFields.filter { it.required } }
    val tracked = required.ifEmpty { schema }
    val filled = tracked.count { !values[it.key].isNullOrBlank() }
    val progress = filled.toFloat() / tracked.size.coerceAtLeast(1)
    var askClose by remember { mutableStateOf(false) }
    var explainMissing by remember { mutableStateOf(false) }
    val missing = required.firstOrNull { values[it.key].isNullOrBlank() }
    val saveTitle = if (surveyId121 == 0L) "Guardar Site Survey" else "Guardar cambios"
    val requestClose: () -> Unit = {
        if (!loading) {
            if (saveLocal != null && hasChanges) askClose = true else close()
        }
    }
    Dialog(onDismissRequest = requestClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val list = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val focus = LocalFocusManager.current
        var menu by remember { mutableStateOf(false) }
        BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF050B14))
            .safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            val short = maxHeight < 380.dp
            val locateMissing: () -> Unit = {
                explainMissing = true
                focus.clearFocus()
                val index = sections.indexOfFirst { (_, group) -> group.any { it.key == missing?.key } }
                if (index >= 0) scope.launch { list.scrollToItem(index) }
            }
            val showLabel = maxWidth >= 340.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.2f
            val showRing = maxWidth >= 460.dp && showLabel
            Column(Modifier.widthIn(max = 780.dp).fillMaxSize()) {
                Row(Modifier.fillMaxWidth().background(sectionHeader).padding(start = 14.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(title121, style = MaterialTheme.typography.titleMedium,
                            maxLines = if (creating || short) 1 else 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        if (locating) {
                            Text("Ubicando…", color = Sky, style = MaterialTheme.typography.bodySmall)
                        } else if (creating && explainMissing && missing != null && !attempted) {
                            Text("Falta completar · ${missing.label}", color = Gold,
                                style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        } else if (!short) Text(if (required.isEmpty()) "$filled de ${tracked.size} campos"
                            else "$filled de ${required.size} obligatorios", color = AdminMuted,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (showRing) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(progress = { progress }, color = if (progress == 1f) Emerald else Sky,
                            trackColor = Edge, modifier = Modifier.size(46.dp), strokeWidth = 3.dp)
                        Text("${(100 * progress).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    SurveySaveButton(Modifier, "Guardar", loading, attempted, readyToSave, missing,
                        online121, evidence, submit, locateMissing, compact = true)
                    IconButton(onClick = requestClose, enabled = !loading) { Icon(Icons.Default.Close, "Cerrar") }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                else HorizontalDivider(color = sectionBorder)
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(sections, key = { _, group -> group.first.name }) { index, (part, fields) ->
                        if (index == 0) {
                            if (local121) {
                                val status = when {
                                    evidence?.serverId != null -> "Levantamiento #${evidence.serverId} guardado"
                                    draftError121 -> "Error al guardar el borrador"
                                    conflict121 -> "Hay una versión más reciente en el servidor"
                                    attempted -> "Envío pendiente de confirmación"
                                    recovered121 -> "Borrador recuperado"
                                    !online121 -> "Trabajo sin conexión"
                                    else -> "Borrador local"
                                }
                                val detail = when {
                                    evidence?.serverId != null -> "Fotos pendientes de envío: ${evidence.photos.size}"
                                    draftError121 -> "Vuelve a intentarlo antes de cerrar."
                                    conflict121 && !attempted -> "Descarta el borrador solo si quieres recuperar la versión del servidor."
                                    attempted -> "Reintenta el mismo envío cuando tengas conexión."
                                    !online121 -> "Los cambios se conservan en este teléfono. Conéctate para enviarlos."
                                    else -> "Los cambios se guardan en el teléfono hasta que confirmes el envío."
                                }
                                SurveyNotice(status, detail,
                                    if (draftError121 || conflict121 || !online121 || attempted) Gold else Emerald) {
                                    IconButton(onClick = { discard121 = true }, enabled = !loading && !attempted) {
                                        Icon(Icons.Default.Delete, "Descartar borrador local", tint = AdminMuted)
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                SurveyAction("Asistente de levantamiento · IA", aiEnabled121) { assistant = "" }
                                if (!online121) Text("La IA necesita conexión.", color = AdminMuted,
                                    style = MaterialTheme.typography.bodySmall)
                                if (evidence != null) OutlinedButton(onClick = { photoEditor = true },
                                    enabled = canAdd, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    shape = MaterialTheme.shapes.small) {
                                    Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_evidence_camera), null)
                                    Text("Añadir foto anotada · ${evidence.photos.size}", Modifier.padding(start = 8.dp))
                                }
                            } else Text(if (draft) "Se guardará como borrador de tu autoría para revisión."
                                else "Levantamiento técnico y requerimientos de infraestructura del cliente",
                                style = MaterialTheme.typography.bodySmall, color = AdminMuted)
                            Spacer(Modifier.height(9.dp))
                        }
                        if (part == SurveyPart.LOCATION && location != null) {
                            location.mapSection(index + 1)
                        } else SurveySection(index, part, fields, clients?.takeIf { online121 }, location,
                            values, !loading && !attempted, ::editSurvey,
                            refine = if (local121) { key -> assistant = key } else null,
                            aiAvailable = aiEnabled121 && online121)
                        if (local121 && evidence == null && index == sections.lastIndex) {
                            Spacer(Modifier.height(10.dp))
                            SurveyNotice("Evidencias y documento Word",
                                "Desde el levantamiento guardado puedes consultar archivos, anotar fotos y exportar el documento con sus evidencias.")
                        }
                    }
                    if (evidence != null) {
                        item(key = "draft-evidence") {
                            FormGroup("Evidencia fotográfica", step = sections.size + 1, fixed = true) {
                                Text(if (evidence.serverId == null) "Las copias anotadas se guardan en el teléfono y se envían cuando el servidor asigna el folio."
                                    else "El levantamiento #${evidence.serverId} ya está guardado. Solo se muestran las copias sin confirmar.",
                                    style = MaterialTheme.typography.bodySmall, color = AdminMuted)
                                if (!attempted) SurveyAction("Añadir foto anotada", canAdd) { photoEditor = true }
                            }
                        }
                        itemsIndexed(evidence.photos, key = { _, photo -> photo.event }) { index, photo ->
                            PendingSurveyPhoto(evidence, photo, index, !loading && (!attempted || evidence.serverId != null))
                        }
                    }
                }
                HorizontalDivider(color = sectionBorder)
                Column(Modifier.fillMaxWidth().background(sectionHeader).padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (!creating && explainMissing && missing != null && !attempted) {
                        Text("Falta completar: ${missing.label}", color = Gold, style = MaterialTheme.typography.bodySmall,
                            maxLines = 2)
                    } else if (!online121 && !attempted && !short && saveLocal != null) {
                        Text("Sin conexión. Guarda un borrador para enviarlo después.", color = Gold, style = MaterialTheme.typography.bodySmall)
                    }
                    if (message.isNotBlank() || (attempted && !loading)) {
                        Column(Modifier.heightIn(max = if (short) 42.dp else 92.dp).verticalScroll(rememberScrollState())) {
                            if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                            if (attempted && !loading) Text("Si no hubo confirmación, reintenta la misma solicitud.",
                                color = Gold, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box {
                            OutlinedButton(onClick = { menu = true }, enabled = sections.isNotEmpty(),
                                shape = MaterialTheme.shapes.small, contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier.heightIn(min = 50.dp)) {
                                Icon(Icons.Default.Menu, "Navegación rápida")
                                if (showLabel)
                                    Text("Secciones", Modifier.padding(start = 6.dp))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (local121) DropdownMenuItem(text = { Text("Asistente de IA") },
                                    enabled = aiEnabled121, onClick = { menu = false; assistant = "" })
                                if (evidence != null) DropdownMenuItem(
                                    text = { Text("Evidencias (${evidence.photos.size})") },
                                    onClick = {
                                        menu = false
                                        focus.clearFocus()
                                        scope.launch { list.scrollToItem(sections.size) }
                                    })
                                sections.forEachIndexed { i, (part, fields) ->
                                    DropdownMenuItem(text = { Text("${i+1}. ${part.shortTitle}") },
                                        trailingIcon = {
                                            if (fields.any { it.required && values[it.key].isNullOrBlank() })
                                                Text("*", color = Gold, fontWeight = FontWeight.Bold)
                                            else if (fields.any { !values[it.key].isNullOrBlank() })
                                                Icon(Icons.Default.Check, "Capturado", tint = Emerald)
                                        }, onClick = {
                                            menu = false
                                            focus.clearFocus()
                                            scope.launch { list.scrollToItem(i) }
                                        })
                                }
                            }
                        }
                        if (saveLocal != null && !short) {
                            OutlinedButton(onClick = saveLocal, enabled = hasChanges && !loading && !locating,
                                modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                shape = MaterialTheme.shapes.small, contentPadding = PaddingValues(6.dp)) {
                                Text("Guardar borrador")
                            }
                        }
                        if (saveLocal == null || short) {
                            SurveySaveButton(Modifier.weight(1f), saveTitle, loading, attempted, readyToSave, missing,
                                online121, evidence, submit, locateMissing)
                        }
                    }
                    if (saveLocal != null && !short) {
                        SurveySaveButton(Modifier.fillMaxWidth(), saveTitle, loading, attempted, readyToSave, missing,
                            online121, evidence, submit, locateMissing)
                    }
                }
            }
        }
    }
    if (askClose && saveLocal != null) AlertDialog(
        onDismissRequest = { askClose = false },
        title = { Text("¿Cómo quieres guardar el Site Survey?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (!online121) "Sin conexión. Se guardará como borrador en este teléfono."
                    else if (missing != null) "Falta completar: ${missing.label}. Se guardará como borrador local hasta completarlo."
                    else "Puedes enviarlo como borrador al servidor para que el administrador lo vea.")
                GdsButton(enabled = readyToSave, onClick = { askClose = false; submit() }) { Text(saveTitle) }
                OutlinedButton(enabled = !locating, onClick = { askClose = false; saveLocal() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Guardar borrador y salir") }
            }
        },
        confirmButton = { TextButton(onClick = { askClose = false }) { Text("Seguir editando") } }
    )
    if (photoEditor && canAdd) {
        val context = androidx.compose.ui.platform.LocalContext.current
        SurveyWorkspace("Añadir foto anotada", "Nuevo Site Survey", canClose = !adding,
            close = { photoEditor = false }) {
            SurveyPhoto121(0L, "", !adding, emptyList(), stage = { bytes, description ->
                adding = true
                try {
                    evidence.add(bytes, description)
                    photoEditor = false
                    android.widget.Toast.makeText(context, "Imagen guardada en el borrador", android.widget.Toast.LENGTH_SHORT).show()
                } finally { adding = false }
            }, onUploaded = {})
        }
    }
    assistant?.let { target ->
        SurveyWorkspace("Asistente de levantamiento", "Genera propuestas o mejora un texto del formulario",
            close = { assistant = null }) {
            SurveyAi121(surveyId121, values, aiEnabled121, target, onApply = onAi121)
            SurveyAction("Volver al formulario", true) { assistant = null }
        }
    }
    if(discard121&&local121)AlertDialog(
        onDismissRequest={discard121=false},
        title={Text("¿Descartar el borrador local?")},
        text={Text("Se perderán los cambios locales que no se hayan confirmado en Django.")},
        confirmButton={TextButton(onClick={onDiscard121();discard121=false}){Text("Descartar")}},
        dismissButton={TextButton(onClick={discard121=false}){Text("Conservar")}}
    )
}

@Composable
private fun SurveySaveButton(
    modifier: Modifier, title: String, loading: Boolean, attempted: Boolean, canSubmit: Boolean,
    missing: OpField09?, online: Boolean, evidence: SurveyEvidenceDraft?,
    submit: () -> Unit, locateMissing: () -> Unit, compact: Boolean = false
) {
    val locate = online && !loading && !attempted && missing != null
    val action = if (locate) locateMissing else submit
    val enabled = !loading && (canSubmit || locate)
    if (compact) {
        Button(onClick = action, enabled = enabled, modifier = modifier.heightIn(min = 48.dp),
            shape = MaterialTheme.shapes.small, contentPadding = PaddingValues(horizontal = 12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1565C0), contentColor = Color.White,
                disabledContainerColor = Color(0xFF284669), disabledContentColor = Color(0xFFD1E4FF))) {
            Text(when {
                loading -> "Guardando…"
                attempted -> "Reintentar"
                else -> title
            }, fontWeight = FontWeight.Bold)
        }
    } else GdsButton(onClick = action, enabled = enabled, modifier = modifier) {
        Text(when {
            loading && evidence?.serverId != null -> "Enviando fotos…"
            loading -> "Guardando…"
            evidence?.serverId != null && evidence.photos.isNotEmpty() -> "Reintentar fotos"
            attempted -> "Reintentar"
            else -> title
        })
    }
}
