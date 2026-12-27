package com.gds.movil

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.gson.JsonArray
import com.google.gson.JsonObject

private fun JsonObject.str(key: String): String =
    get(key)?.takeUnless { it.isJsonNull }?.asString.orEmpty()

private fun JsonObject.num(key: String): Int =
    runCatching { get(key)?.takeUnless { it.isJsonNull }?.asInt ?: 0 }.getOrDefault(0)

@Composable
internal fun LiveMonitorPanel(
    modifier: Modifier,
    openReport: (Long) -> Unit
) {
    val vm = LocalOperationsVm.current ?: return
    var items by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("en_progreso") }
    var selectedMonitorId by remember { mutableStateOf<Long?>(null) }

    fun refresh() {
        if (!vm.online) return
        loading = true
        error = ""
        vm.loadLiveMonitorList { res ->
            loading = false
            res.fold({ obj ->
                val arr = obj.getAsJsonArray("results") ?: JsonArray()
                items = arr.mapNotNull { el -> if (el.isJsonObject) el.asJsonObject else null }
            }, { e ->
                error = e.message ?: "No se pudo cargar el monitoreo."
            })
        }
    }

    LaunchedEffect(vm.online) {
        if (vm.online) {
            refresh()
            while (true) {
                kotlinx.coroutines.delay(15_000)
                if (!vm.busy && !loading && vm.online) refresh()
            }
        }
    }

    val enProgreso = remember(items) { items.filter { it.str("status") == "en_progreso" } }
    val asignados = remember(items) { items.filter { it.str("status") == "asignado" } }
    val completados = remember(items) { items.filter { it.str("status") == "completado" } }
    val visible = remember(items, filter) {
        when (filter) {
            "en_progreso" -> enProgreso
            "asignado" -> asignados
            "completado" -> completados
            else -> items
        }
    }

    CompactGrid(modifier) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminHero(
                    "Monitoreo en Vivo",
                    "${enProgreso.size} en sitio · ${asignados.size} asignados · actualización automática",
                    Sky
                ) {
                    IconButton(onClick = { refresh() }, enabled = vm.online && !loading) {
                        Icon(Icons.Default.Refresh, "Actualizar monitoreo", tint = Color.White)
                    }
                }

                if (!vm.online) {
                    Text(
                        "Conéctate a internet para consultar el monitoreo en tiempo real.",
                        color = Gold,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "en_progreso" to "En sitio (${enProgreso.size})",
                        "asignado" to "Asignados (${asignados.size})",
                        "completado" to "Completados (${completados.size})",
                        "todos" to "Todos (${items.size})"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = filter == key,
                            onClick = { filter = key },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        if (visible.isEmpty() && !loading) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyRecords(
                    if (filter == "en_progreso") "No hay técnicos en sitio en este momento."
                    else "Sin servicios en esta categoría."
                )
            }
        } else {
            items(visible, key = { it.num("id") }) { item ->
                val reportId = item.num("id").toLong()
                val status = item.str("status")
                val ping = item.get("last_ping")?.takeIf { it.isJsonObject }?.asJsonObject
                val hasPing = ping != null && ping.str("lat").isNotBlank() && ping.str("lng").isNotBlank()
                val pingTime = ping?.let {
                    it.str("captured_at").ifBlank { it.str("created_at") }
                }.orEmpty()

                CompactCard(header = {
                    RecordHeader("#$reportId", adminStatusColor(status)) {
                        AdminTag(adminLabel(status), adminStatusColor(status))
                    }
                }) {
                    Text(
                        item.str("cliente").ifBlank { "Sin cliente" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    val entries = buildList {
                        item.str("tecnicos").takeIf { it.isNotBlank() }?.let {
                            add(DetailEntry("tecnicos", "Técnicos", it, it))
                        }
                        item.str("ciudad").takeIf { it.isNotBlank() }?.let {
                            add(DetailEntry("ciudad", "Ciudad", it, it))
                        }
                        item.str("ultima_actividad").takeIf { it.isNotBlank() }?.let {
                            add(DetailEntry("updated_at", "Últ. actividad", formatRecordValue("updated_at", it), it))
                        }
                        add(
                            DetailEntry(
                                "gps",
                                "Ubicación GPS",
                                if (hasPing) "${ping!!.str("lat")}, ${ping.str("lng")}" else "Sin pings GPS",
                                ""
                            )
                        )
                        if (pingTime.isNotBlank()) {
                            add(DetailEntry("created_at", "Último ping", formatRecordValue("created_at", pingTime), pingTime))
                        }
                        add(
                            DetailEntry(
                                "evidencias",
                                "Avance",
                                "${item.num("photos_count")} fotos · ${item.num("materials_count")} mat.",
                                ""
                            )
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    DetailFieldGrid(entries)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GdsButton(
                            onClick = { selectedMonitorId = reportId },
                            enabled = vm.online,
                            modifier = Modifier.weight(1.2f)
                        ) {
                            Icon(Icons.Default.LocationOn, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Mapa en vivo", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { openReport(reportId) },
                            modifier = Modifier.weight(0.9f).heightIn(min = 48.dp),
                            shape = MaterialTheme.shapes.small
                        ) { Text("Ver reporte") }
                    }
                }
            }
        }
    }

    selectedMonitorId?.let { targetId ->
        LiveMonitorDetailDialog(
            reportId = targetId,
            onDismiss = { selectedMonitorId = null }
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun LiveMonitorDetailDialog(
    reportId: Long,
    onDismiss: () -> Unit
) {
    val vm = LocalOperationsVm.current ?: return
    val mapContext = LocalContext.current
    var data by remember(reportId) { mutableStateOf<JsonObject?>(null) }
    var loading by remember(reportId) { mutableStateOf(false) }
    var error by remember(reportId) { mutableStateOf("") }
    var tab by rememberSaveable(reportId) { mutableIntStateOf(0) }

    fun refresh() {
        if (!vm.online) return
        loading = true
        error = ""
        vm.loadMonitor09(reportId) { res ->
            loading = false
            res.fold({ data = it }, { error = it.message ?: "No se pudo cargar el monitoreo." })
        }
    }

    LaunchedEffect(reportId, vm.online) {
        if (vm.online) {
            refresh()
            while (true) {
                kotlinx.coroutines.delay(15_000)
                if (!vm.busy && !loading && vm.online) refresh()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Night) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0E1B2E))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color(0xFFF1F5F9))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Monitoreo · Reporte #$reportId",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF1F5F9)
                        )
                        val cliente = data?.str("cliente").orEmpty()
                        Text(
                            cliente.ifBlank { "Seguimiento en tiempo real" },
                            fontSize = 12.5.sp,
                            color = Color(0xFF8DA6C4)
                        )
                    }
                    IconButton(onClick = { refresh() }, enabled = vm.online && !loading) {
                        Icon(Icons.Default.Refresh, "Actualizar", tint = Sky)
                    }
                }

                val photoCount = data?.num("photos_count") ?: 0
                TabRow(
                    selectedTabIndex = tab,
                    containerColor = Color(0xFF0E1B2E),
                    contentColor = Sky
                ) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Mapa", maxLines = 1) })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Detalles", maxLines = 1) })
                    Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Fotos ($photoCount)", maxLines = 1) })
                    Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Visitas", maxLines = 1) })
                }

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

                    data?.let { d ->
                        val pointsArr = d.getAsJsonArray("points")
                        val coords = remember(pointsArr) {
                            pointsArr?.toList()?.mapNotNull { el ->
                                runCatching {
                                    val o = el.asJsonObject
                                    o.get("lat").asDouble to o.get("lng").asDouble
                                }.getOrNull()
                            }.orEmpty()
                        }
                        val destLat = d.str("dest_lat").toDoubleOrNull()
                        val destLng = d.str("dest_lng").toDoubleOrNull()

                        when (tab) {
                            0 -> {
                                FormGroup("Estado y telemetría", step = 1, fixed = true) {
                                    val entries = buildList {
                                        add(DetailEntry("status", "Estado", formatRecordValue("status", d.str("status")), d.str("status")))
                                        d.str("personnel").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("tecnicos", "Personal", it, it))
                                        }
                                        d.str("last_activity").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("updated_at", "Últ. actividad", formatRecordValue("updated_at", it), it))
                                        }
                                        d.str("deadline").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("updated_at", "Entrega SLA", formatRecordValue("updated_at", it), it))
                                        }
                                        add(DetailEntry("points", "Puntos GPS", "${coords.size}", ""))
                                        add(DetailEntry("photos", "Fotografías", "${d.num("photos_count")}", ""))
                                    }
                                    DetailFieldGrid(entries)
                                }

                                FormGroup("Mapa en vivo y recorrido", step = 2, fixed = true) {
                                    val hasDest = destLat != null && destLng != null
                                    if (coords.isEmpty() && !hasDest) {
                                        Text(
                                            "Sin coordenadas GPS ni pin de destino registrados aún.",
                                            color = Color(0xFF8DA6C4)
                                        )
                                    } else {
                                        val centerLat = coords.lastOrNull()?.first ?: destLat ?: 19.4326
                                        val centerLng = coords.lastOrNull()?.second ?: destLng ?: -99.1332
                                        val routeJson = remember(coords) {
                                            coords.joinToString(",", "[", "]") { "[${it.first},${it.second}]" }
                                        }
                                        val destJs = if (hasDest) "[$destLat,$destLng]" else "null"
                                        val mapHtml = remember(routeJson, destJs) {
                                            """
                                            <!DOCTYPE html>
                                            <html>
                                            <head>
                                              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
                                              <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
                                              <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
                                              <style>html, body, #map { margin:0; padding:0; width:100%; height:100%; background:#0b172a; }</style>
                                            </head>
                                            <body>
                                              <div id="map"></div>
                                              <script>
                                                var route = $routeJson;
                                                var dest = $destJs;
                                                var map = L.map('map').setView([$centerLat, $centerLng], 15);
                                                L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19 }).addTo(map);
                                                var bounds = [];
                                                if (route.length > 0) {
                                                  var poly = L.polyline(route, { color: '#38bdf8', weight: 4 }).addTo(map);
                                                  bounds = bounds.concat(route);
                                                  var last = route[route.length - 1];
                                                  L.circleMarker(last, { radius: 8, color: '#ffffff', weight: 2, fillColor: '#22c55e', fillOpacity: 1 }).addTo(map).bindPopup('Última ubicación');
                                                }
                                                if (dest) {
                                                  L.marker(dest).addTo(map).bindPopup('Destino del cliente');
                                                  bounds.push(dest);
                                                }
                                                if (bounds.length > 1) { map.fitBounds(bounds, { padding: [26, 26] }); }
                                              </script>
                                            </body>
                                            </html>
                                            """.trimIndent()
                                        }

                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(280.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                                        ) {
                                            AndroidView(
                                                factory = { ctx ->
                                                    WebView(ctx).apply {
                                                        settings.javaScriptEnabled = true
                                                        settings.domStorageEnabled = true
                                                        loadDataWithBaseURL("https://unpkg.com/", mapHtml, "text/html", "UTF-8", null)
                                                    }
                                                },
                                                update = { webView ->
                                                    webView.loadDataWithBaseURL("https://unpkg.com/", mapHtml, "text/html", "UTF-8", null)
                                                },
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }

                                        if (coords.isNotEmpty()) {
                                            val last = coords.last()
                                            val lastObj = pointsArr!![pointsArr.size() - 1].asJsonObject
                                            val lastTime = lastObj.str("captured_at").ifBlank { lastObj.str("created_at") }
                                            Text(
                                                "Último punto: ${last.first}, ${last.second}" +
                                                    if (lastTime.isNotBlank()) " · ${formatRecordValue("created_at", lastTime)}" else "",
                                                fontSize = 12.5.sp,
                                                color = Color(0xFF8DA6C4)
                                            )
                                            OutlinedButton(
                                                onClick = {
                                                    openReportMapIntent(
                                                        mapContext,
                                                        last.first.toString(),
                                                        last.second.toString(),
                                                        d.str("direccion"),
                                                        d.str("ciudad"),
                                                        "Técnico · #${reportId}"
                                                    )
                                                },
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                                shape = MaterialTheme.shapes.small
                                            ) {
                                                Icon(Icons.Default.LocationOn, null, Modifier.size(18.dp), tint = Sky)
                                                Spacer(Modifier.width(6.dp))
                                                Text("Abrir ubicación en Maps")
                                            }
                                        }
                                    }
                                }
                            }

                            1 -> {
                                FormGroup("Cliente y contacto", step = 1, fixed = true) {
                                    val clientEntries = buildList {
                                        add(DetailEntry("cliente", "Cliente", d.str("cliente").ifBlank { "Sin especificar" }, d.str("cliente")))
                                        d.str("cliente_contacto").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("cliente_contacto", "Contacto", it, it))
                                        }
                                        d.str("cliente_telefono").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("cliente_telefono", "Teléfono", it, it))
                                        }
                                        d.str("ciudad").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("ciudad", "Ciudad", it, it))
                                        }
                                        d.str("direccion").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("direccion", "Dirección", it, it))
                                        }
                                    }
                                    DetailFieldGrid(clientEntries)
                                }

                                FormGroup("Detalle técnico en tiempo real", step = 2, fixed = true) {
                                    val techEntries = buildList {
                                        d.str("tipo_servicio").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("tipo_servicio", "Tipo de servicio", it, it))
                                        }
                                        d.str("cotizacion_numero").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("cotizacion_numero", "Cotización", it, it))
                                        }
                                        d.str("proyectista").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("proyectista", "Proyectista", it, it))
                                        }
                                        d.str("personnel").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("tecnicos", "Técnicos", it, it))
                                        }
                                        d.str("inst_especificacion").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("inst_especificacion", "Especificación", it, it))
                                        }
                                        d.str("inst_descripcion").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("inst_descripcion", "Descripción", it, it))
                                        }
                                        d.str("falla_comun").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("falla_comun", "Falla reportada", it, it))
                                        }
                                        d.str("falla_otro").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("falla_otro", "Otra falla", it, it))
                                        }
                                        d.str("solucion").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("solucion", "Solución aplicada", it, it))
                                        }
                                        d.str("materiales_extras").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("materiales_extras", "Materiales extras", it, it))
                                        }
                                        d.str("validado_por").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("validado_por", "Validado por", it, it))
                                        }
                                        d.str("validado_ref").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("validado_ref", "Referencia", it, it))
                                        }
                                        d.str("notas").takeIf { it.isNotBlank() }?.let {
                                            add(DetailEntry("notas", "Notas", it, it))
                                        }
                                    }
                                    if (techEntries.isEmpty()) {
                                        Text("El técnico aún no ha capturado detalles.", color = Color(0xFF8DA6C4))
                                    } else {
                                        DetailFieldGrid(techEntries)
                                    }
                                }

                                if (d.get("has_signature")?.takeUnless { it.isJsonNull }?.asBoolean == true) {
                                    FormGroup("Firma del cliente", step = 3, fixed = true) {
                                        val sigKey = "$reportId:0"
                                        LaunchedEffect(reportId) {
                                            if (!vm.reportPhotoCache.containsKey(sigKey)) {
                                                vm.loadReportPhoto(reportId, 0L)
                                            }
                                        }
                                        val sigBmp = vm.reportPhotoCache[sigKey]
                                        if (sigBmp != null) {
                                            Image(
                                                bitmap = sigBmp.asImageBitmap(),
                                                contentDescription = "Firma del cliente",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(150.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color.White)
                                            )
                                        } else {
                                            Text("Cargando firma...", color = Color(0xFF8DA6C4), fontSize = 13.sp)
                                        }
                                    }
                                }
                            }

                            2 -> {
                                val photosList = d.getAsJsonArray("photos")?.toList().orEmpty()
                                var previewTarget by remember { mutableStateOf<Pair<Bitmap, String>?>(null) }

                                FormGroup("Evidencia fotográfica (${photosList.size})", step = 1, fixed = true) {
                                    if (photosList.isEmpty()) {
                                        Text("Aún no se han subido fotografías a este reporte.", color = Color(0xFF8DA6C4))
                                    } else {
                                        photosList.chunked(2).forEach { pair ->
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                pair.forEach { el ->
                                                    val p = el.asJsonObject
                                                    val pid = p.num("id").toLong()
                                                    val desc = p.str("descripcion").ifBlank { "Sin descripción" }
                                                    val autor = p.str("autor")
                                                    val created = p.str("created_at")
                                                    val cacheKey = "$reportId:$pid"
                                                    LaunchedEffect(reportId, pid) {
                                                        if (pid > 0L && !vm.reportPhotoCache.containsKey(cacheKey)) {
                                                            vm.loadReportPhoto(reportId, pid)
                                                        }
                                                    }
                                                    val bmp = vm.reportPhotoCache[cacheKey]
                                                    Column(
                                                        Modifier
                                                            .weight(1f)
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(Color.White.copy(alpha = 0.045f))
                                                            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                                                            .clickable(enabled = bmp != null) {
                                                                if (bmp != null) previewTarget = bmp to desc
                                                            }
                                                    ) {
                                                        if (bmp != null) {
                                                            Image(
                                                                bitmap = bmp.asImageBitmap(),
                                                                contentDescription = desc,
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxWidth().height(125.dp)
                                                            )
                                                        } else {
                                                            Box(
                                                                Modifier.fillMaxWidth().height(125.dp).background(Color(0xFF07111F)),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Text("Cargando...", fontSize = 11.5.sp, color = Color(0xFF8DA6C4))
                                                            }
                                                        }
                                                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                            Text(desc, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                            val metaText = listOfNotNull(
                                                                autor.takeIf { it.isNotBlank() },
                                                                created.takeIf { it.isNotBlank() }?.let { formatRecordValue("created_at", it) }
                                                            ).joinToString(" · ")
                                                            if (metaText.isNotBlank()) {
                                                                Text(metaText, fontSize = 11.sp, color = Color(0xFF8DA6C4), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            }
                                                        }
                                                    }
                                                }
                                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }

                                previewTarget?.let { (bmp, caption) ->
                                    FullPhotoPreviewDialog(bmp, caption) { previewTarget = null }
                                }
                            }

                            3 -> {
                                val visits = d.getAsJsonArray("visits")?.toList().orEmpty()
                                if (visits.isEmpty()) {
                                    EmptyRecords("No hay visitas registradas en este reporte.")
                                } else {
                                    visits.forEach { el ->
                                        val v = el.asJsonObject
                                        val vid = v.str("id").toLongOrNull() ?: 0L
                                        FormGroup("Visita #$vid", step = 1, fixed = true) {
                                            val entries = buildList {
                                                v.str("estado_documentacion").takeIf { it.isNotBlank() }?.let {
                                                    add(DetailEntry("estado_documentacion", "Estado", formatRecordValue("estado_documentacion", it), it))
                                                }
                                                v.str("fecha").takeIf { it.isNotBlank() }?.let {
                                                    add(DetailEntry("fecha", "Fecha", formatRecordValue("fecha", it), it))
                                                }
                                                v.str("personal").takeIf { it.isNotBlank() }?.let {
                                                    add(DetailEntry("personal", "Personal", it, it))
                                                }
                                                v.str("hora_salida_oficina").takeIf { it.isNotBlank() }?.let {
                                                    add(DetailEntry("hora_inicio", "Salida", it.take(5), it))
                                                }
                                                v.str("hora_regreso_oficina").takeIf { it.isNotBlank() }?.let {
                                                    add(DetailEntry("hora_fin", "Regreso", it.take(5), it))
                                                }
                                            }
                                            DetailFieldGrid(entries)
                                            if (v.str("hora_salida_oficina").isNotBlank() && vid > 0L) {
                                                VisitDocument09(reportId, vid)
                                                if (v.str("estado_documentacion") == "finalizada") {
                                                    AdminWord11("reportes", reportId, vid)
                                                }
                                            }
                                        }
                                    }
                                }

                                val materials = d.getAsJsonArray("materials")?.toList().orEmpty()
                                FormGroup("Materiales registrados (${materials.size})", step = 2, fixed = true) {
                                    if (materials.isEmpty()) {
                                        Text("Sin materiales registrados aún.", color = Color(0xFF8DA6C4))
                                    } else {
                                        materials.forEach { el ->
                                            val m = el.asJsonObject
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color.White.copy(alpha = 0.04f))
                                                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(m.str("nombre"), Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                                Text("${m.num("cantidad")} pza", color = Sky, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FullPhotoPreviewDialog(
    bitmap: Bitmap,
    caption: String,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0E1B2E))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color.White)
                    }
                    Text(
                        caption.ifBlank { "Evidencia fotográfica" },
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = caption,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(8.dp)
                    )
                }
            }
        }
    }
}
