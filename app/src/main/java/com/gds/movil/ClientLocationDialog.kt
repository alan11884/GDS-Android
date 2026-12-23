package com.gds.movil

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal fun openReportMapIntent(
    context: android.content.Context,
    lat: String?,
    lng: String?,
    address: String?,
    city: String?,
    label: String?
) {
    val cleanLat = lat?.trim().orEmpty()
    val cleanLng = lng?.trim().orEmpty()
    val uri = if (cleanLat.isNotBlank() && cleanLng.isNotBlank()) {
        val title = Uri.encode(label?.ifBlank { null } ?: "Ubicación del cliente")
        Uri.parse("geo:$cleanLat,$cleanLng?q=$cleanLat,$cleanLng($title)")
    } else {
        val query = listOfNotNull(address?.takeIf { it.isNotBlank() }, city?.takeIf { it.isNotBlank() })
            .joinToString(", ")
        Uri.parse("geo:0,0?q=${Uri.encode(query)}")
    }
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    }
}

@Composable
internal fun ReportLocationAndContactActions(report: CachedReport) {
    val context = LocalContext.current
    val hasCoords = !report.lat.isNullOrBlank() && !report.lng.isNullOrBlank()
    val hasAddress = !report.direccion.isNullOrBlank() || !report.ciudad.isNullOrBlank()
    val phone = report.clienteTelefono?.trim().orEmpty()

    if (hasCoords || hasAddress || phone.isNotBlank()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasCoords || hasAddress) {
                OutlinedButton(
                    onClick = {
                        openReportMapIntent(
                            context, report.lat, report.lng,
                            report.direccion, report.ciudad, report.cliente
                        )
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    shape = MaterialTheme.shapes.small
                ) {
                    Icon(Icons.Default.LocationOn, null, Modifier.size(18.dp), tint = Sky)
                    Spacer(Modifier.width(6.dp))
                    Text(if (hasCoords) "Ver en mapa" else "Buscar dirección")
                }
            }
            if (phone.isNotBlank()) {
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
                        }
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    shape = MaterialTheme.shapes.small
                ) {
                    Icon(Icons.Default.Phone, null, Modifier.size(18.dp), tint = Emerald)
                    Spacer(Modifier.width(6.dp))
                    Text("Llamar")
                }
            }
        }
    }
}

private class MapBridge(
    private val onReady: () -> Unit,
    private val onPick: (String, String) -> Unit
) {
    @JavascriptInterface
    fun ready() = onReady()

    @JavascriptInterface
    fun setCoords(lat: String, lng: String) {
        onPick(lat, lng)
    }
}

internal class ClientLocationEditor(
    val edit: (String, String) -> Unit,
    val select: (Map<String, String>) -> Unit,
    val mapSection: @Composable (Int) -> Unit
)

// Keep lookups alive when the map scrolls out of a lazy form.
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun clientLocationEditor(
    reportId: Long,
    values: Map<String, String>,
    editable: Boolean,
    lookup: MutableState<ClientLookup?>,
    syncAddress: Boolean = true,
    onChange: (Map<String, String>) -> Unit
): ClientLocationEditor {
    val context = LocalContext.current
    val latVal = values["lat"].orEmpty().trim()
    val lngVal = values["lng"].orEmpty().trim()
    val point = ClientPoint.parse(latVal, lngVal)
    val hasCoords = point != null
    val geocoder = remember(context) {
        if (android.location.Geocoder.isPresent()) ClientGeocoder(context) else null
    }
    var pending by lookup
    var warning by remember(reportId) { mutableStateOf("") }
    val update by rememberUpdatedState(onChange)

    fun changeCoordinates(coords: Map<String, String>, lookup: ClientLookup? = null) {
        pending = lookup
        warning = ""
        update(coords)
    }

    val pick by rememberUpdatedState<(String, String) -> Unit> { lat, lng ->
        val selected = ClientPoint.parse(lat, lng)
        if (editable && selected != null) {
            changeCoordinates(selected.coordinates(), ClientLookup.Reverse(selected))
        }
    }

    LaunchedEffect(pending, editable) {
        val request = pending ?: return@LaunchedEffect
        if (!editable) {
            pending = null
            return@LaunchedEffect
        }
        if (request is ClientLookup.Forward) delay(700)
        val result = try {
            withTimeoutOrNull(8000) { geocoder?.lookup(request) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        // A newer edit or tap can arrive before Compose cancels this effect.
        if (pending !== request) return@LaunchedEffect
        pending = null
        warning = when {
            result == null -> "Búsqueda no disponible. Revisa el pin y la dirección antes de guardar."
            request is ClientLookup.Forward && result.isEmpty() ->
                "No se encontró la dirección. Revisa la ciudad o marca el punto en el mapa."
            request is ClientLookup.Reverse && result.size < 2 ->
                "Se fijó el punto. Revisa y completa la dirección y la ciudad."
            else -> ""
        }
        if (!result.isNullOrEmpty()) {
            val changes = if (request is ClientLookup.Reverse && request.missingOnly)
                result.filterKeys { values[it].isNullOrBlank() } else result
            update(changes)
        }
    }

    fun selectClient(row: Map<String, String>) {
        if (!editable) return
        val fields = listOf("cliente", "cliente_contacto", "cliente_telefono", "direccion", "ciudad")
            .associateWith { row[it].orEmpty() }
        val saved = ClientPoint.parse(row["lat"].orEmpty(), row["lng"].orEmpty())
        val address = fields.getValue("direccion")
        val city = fields.getValue("ciudad")
        val lookup = when {
            saved == null -> clientQuery(address, city)?.let { ClientLookup.Forward(it, fillCity = city.isBlank()) }
            city.isBlank() || address.isBlank() -> ClientLookup.Reverse(saved, missingOnly = true)
            else -> null
        }
        changeCoordinates(fields + mapOf(
            "lat" to if (saved == null) "" else row.getValue("lat"),
            "lng" to if (saved == null) "" else row.getValue("lng")
        ), lookup)
        if (saved == null && lookup == null) warning = "Completa la dirección o selecciona el punto en el mapa."
    }

    val syncScript = "window.syncPin && window.syncPin(${point?.lat}, ${point?.lng}, $editable)"
    val currentScript by rememberUpdatedState(syncScript)

    fun editField(key: String, text: String) {
        val edit = mutableMapOf(key to text)
        if (key == "direccion" || key == "ciudad") {
            val next = values + edit
            if (syncAddress && text != values[key]) {
                edit["lat"] = ""
                edit["lng"] = ""
            }
            warning = ""
            pending = clientQuery(next["direccion"].orEmpty(), next["ciudad"].orEmpty())
                ?.let { ClientLookup.Forward(it, fillCity = syncAddress && next["ciudad"].isNullOrBlank()) }
        }
        onChange(edit)
    }

    return ClientLocationEditor(::editField, ::selectClient) { step ->
        FormGroup("Ubicación en mapa", step = step, fixed = true) {
            Text(
                when (pending) {
                    is ClientLookup.Forward -> "Buscando la dirección en el mapa…"
                    is ClientLookup.Reverse -> "Buscando dirección y ciudad del punto seleccionado…"
                    null -> warning.ifBlank { "Escribe la dirección y ciudad para ubicar el pin o toca el mapa para completar ambos campos." }
                },
                fontSize = 12.5.sp,
                color = if (warning.isEmpty()) Color(0xFF8DA6C4) else Color(0xFFFBBF24)
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.userAgentString += " GDS-Movil/1.0 (${ctx.packageName})"
                            addJavascriptInterface(
                                MapBridge(onReady = {
                                    post { if (isAttachedToWindow) evaluateJavascript(currentScript, null) }
                                }) { newLat, newLng ->
                                    post { if (isAttachedToWindow) pick(newLat, newLng) }
                                },
                                "AndroidMap"
                            )
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView, request: android.webkit.WebResourceRequest
                                ): Boolean {
                                    val url = request.url
                                    if (url.toString() == "file:///android_asset/map/index.html") return false
                                    if (url.scheme == "https" && url.host == "www.openstreetmap.org") {
                                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, url)) }
                                    }
                                    return true
                                }
                            }
                            loadUrl("file:///android_asset/map/index.html")
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { view ->
                        view.removeJavascriptInterface("AndroidMap")
                        view.destroy()
                    },
                    update = { view ->
                        if (view.tag != syncScript) {
                            view.tag = syncScript
                            view.evaluateJavascript(syncScript, null)
                        }
                    }
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    ReportInput("Latitud", latVal, editable, singleLine = true, maxLines = 1) {
                        changeCoordinates(mapOf("lat" to it))
                    }
                }
                Box(Modifier.weight(1f)) {
                    ReportInput("Longitud", lngVal, editable, singleLine = true, maxLines = 1) {
                        changeCoordinates(mapOf("lng" to it))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (syncAddress && reportId != 0L && !hasCoords) {
                    val query = clientQuery(values["direccion"].orEmpty(), values["ciudad"].orEmpty())
                    if (query != null) OutlinedButton(
                        onClick = {
                            warning = ""
                            pending = ClientLookup.Forward(query, fillCity = values["ciudad"].isNullOrBlank())
                        },
                        enabled = editable && pending == null,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Buscar dirección en el mapa") }
                } else if (hasCoords) {
                    OutlinedButton(
                        onClick = {
                            openReportMapIntent(
                                context, latVal, lngVal,
                                values["direccion"], values["ciudad"], values["cliente"]
                            )
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Icon(Icons.Default.LocationOn, null, Modifier.size(17.dp), tint = Sky)
                        Spacer(Modifier.width(5.dp))
                        Text("Abrir en Maps")
                    }
                    OutlinedButton(
                        onClick = { changeCoordinates(mapOf("lat" to "", "lng" to "")) },
                        enabled = editable,
                        modifier = Modifier.weight(0.8f).heightIn(min = 44.dp),
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) { Text("Quitar pin") }
                }
            }
        }
    }
}

@Composable
internal fun ClientLocationFields(
    location: ClientLocationEditor,
    schema: List<OpField09>,
    values: Map<String, String>,
    editable: Boolean,
    searchClients: suspend (String, String) -> List<Map<String, String>>,
    includeCommercial: Boolean
) {
    val byKey = remember(schema) { schema.associateBy { it.key } }

    @Composable
    fun Input(key: String, label: String, multiline: Boolean = false) {
        val f = byKey[key] ?: return
        val caption = if (f.required) "$label *" else label
        fun editField(text: String) = location.edit(key, text)
        if (key == "cliente" || key == "direccion") {
            ClientHistoryInput(key, caption, values[key].orEmpty(), editable,
                searchClients, location.select, ::editField)
        } else {
            ReportInput(caption, values[key].orEmpty(), editable,
                singleLine = !multiline, maxLines = if (multiline) 4 else 1, change = ::editField)
        }
    }

    FormGroup("Cliente y persona de contacto", step = 1, fixed = true) {
        Input("cliente", "Cliente / Empresa")
        Input("cliente_contacto", "Preguntar por (Contacto)")
        Input("cliente_telefono", "Teléfono del cliente")
        Input("direccion", "Dirección del servicio", multiline = true)
        Input("ciudad", "Ciudad / Municipio")
    }

    location.mapSection(2)

    if (includeCommercial) {
        FormGroup("Alcance y datos comerciales", step = 3, fixed = true) {
            Input("inst_descripcion", "Qué se realizará (alcance general)", multiline = true)
            Input("forma_pago", "Forma de pago (solo ventas/admin)")
            Input("notas", "Indicaciones / notas para el técnico", multiline = true)
        }
    }
}


@Composable
internal fun ClientLocationDialog(
    searchClients: suspend (String, String) -> List<Map<String, String>>,
    reportId: Long,
    schema: List<OpField09>,
    values: Map<String, String>,
    loading: Boolean,
    attempted: Boolean,
    canSubmit: Boolean,
    error: String,
    onChange: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit
) {
    val lookup = remember(reportId) { mutableStateOf<ClientLookup?>(null) }

    Dialog(
        onDismissRequest = { if (!loading) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnBackPress = !loading)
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
                    IconButton(onClick = onDismiss, enabled = !loading) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color(0xFFF1F5F9))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Datos del cliente · #$reportId",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF1F5F9)
                        )
                        Text(
                            "Contacto, ubicación en mapa y alcance para el técnico",
                            fontSize = 12.5.sp,
                            color = Color(0xFF8DA6C4)
                        )
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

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

                    val editable = !loading && !attempted
                    val location = clientLocationEditor(reportId, values, editable, lookup,
                        syncAddress = false, onChange = onChange)
                    ClientLocationFields(location, schema, values, editable, searchClients, includeCommercial = true)

                    Spacer(Modifier.height(12.dp))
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
                        enabled = !loading,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.small
                    ) { Text("Cancelar") }
                    Button(
                        onClick = onSubmit,
                        enabled = canSubmit && lookup.value == null,
                        modifier = Modifier.weight(1.4f).heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1565C0),
                            contentColor = Color.White,
                            disabledContainerColor = Color(0xFF1A3150),
                            disabledContentColor = Color(0xFF8DA6C4)
                        )
                    ) {
                        Text(if (lookup.value != null) "Ubicando…" else if (attempted) "Reintentar" else "Guardar datos", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
