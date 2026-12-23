package com.gds.movil

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

class MaterialsProvider : FileProvider()

data class WarehouseRow(val id: Long, val client: String, val team: String, val date: String?,
                        val status: String, val service: String, val ext: String?)
data class WarehousePage(val items: List<WarehouseRow>, val page: Int, val pages: Int, val count: Int)

private val formats = mapOf("application/pdf" to "pdf", "image/jpeg" to "jpg", "image/png" to "png")

private fun InputStream.materialBytes(): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(32768)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        require(out.size() + count <= 10 * 1024 * 1024)
        out.write(buffer, 0, count)
    }
    require(out.size() > 0)
    return out.toByteArray()
}

private fun materialError(e: Exception): String = when {
    e is ActivityNotFoundException -> "Se necesita un visor para este archivo."
    e is HttpException && e.code() == 404 -> "Lista no disponible para este reporte."
    e is HttpException && e.code() == 403 -> "No tienes acceso a esta lista."
    e is IllegalArgumentException || e is HttpException && e.code() in listOf(400, 413) ->
        "Selecciona un PDF, JPG o PNG válido de hasta 10 MB."
    else -> "No se pudo completar la operación. Revisa la VPN y vuelve a intentar."
}

@Composable
private fun OpenList(vm: GdsViewModel, id: Long, document: Long) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reading by remember(id) { mutableStateOf(false) }
    OutlinedButton(enabled = !reading, onClick = {
        reading = true
        scope.launch {
            try {
                val body = vm.sessionRequest { api(it.server, 60).materialFile(it.bearer(), id, document) }
                val type = body.contentType()?.toString().orEmpty()
                val file = body.use {
                    withContext(Dispatchers.IO) {
                        val dir = File(context.cacheDir, "materials").apply { mkdirs() }
                        dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000L }
                            ?.forEach { it.delete() }
                        val ext = formats.getValue(type)
                        File.createTempFile("Materiales-$id-", ".$ext", dir).apply {
                            writeBytes(body.byteStream().materialBytes())
                        }
                    }
                }
                val uri = FileProvider.getUriForFile(context, context.packageName + ".materials", file)
                context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, materialError(e), Toast.LENGTH_LONG).show()
            } finally {
                reading = false
            }
        }
    }) { Text(if (reading) "Abriendo…" else "Lista de Almacén") }
}

@Composable
fun WarehousePanel(vm: GdsViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var state by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(1) }
    var target by rememberSaveable { mutableLongStateOf(0L) }
    var refresh by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<WarehousePage?>(null) }
    var loading by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = target
        if (uri != null && id > 0) scope.launch {
            sending = true
            try {
                val part = withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val type = requireNotNull(resolver.getType(uri))
                    val ext = requireNotNull(formats[type])
                    val bytes = requireNotNull(resolver.openInputStream(uri)).use { it.materialBytes() }
                    MultipartBody.Part.createFormData("file", "lista.$ext", bytes.toRequestBody(type.toMediaType()))
                }
                val receipt = vm.sessionRequest { api(it.server, 60).uploadMaterials(it.bearer(), id, part) }
                check(receipt["status"] == "ok")
                Toast.makeText(context, "Lista guardada · Reporte #$id", Toast.LENGTH_LONG).show()
                refresh++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, materialError(e), Toast.LENGTH_LONG).show()
            } finally {
                sending = false
            }
        }
    }
    LaunchedEffect(query, state, page, refresh, vm.syncEpoch10) {
        loading = true
        error = ""
        try {
            delay(300)
            result = vm.sessionRequest { api(it.server).warehouse(it.bearer(), query.trim(), state, page) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            result = null
            error = materialError(e)
        } finally {
            loading = false
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Almacén", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = { vm.logout() }, enabled = !sending && !vm.busy) { Text("Cerrar sesión") }
            }
            Text("Materiales por servicio · PDF, JPG o PNG hasta 10 MB", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(query, { query = it.take(100); page = 1 }, Modifier.fillMaxWidth(),
                singleLine = true, label = { Text("Folio, cliente o técnico") })
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((key, label) in listOf("" to "Activos", "pending" to "Sin lista", "ready" to "Con lista", "closed" to "Completados")) {
                    FilterChip(state == key, { state = key; page = 1 }, { Text(label) })
                }
            }
            if (sending) Text("Subiendo lista del reporte #$target…")
            if (loading || sending) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (error.isNotEmpty()) {
                Text(error)
                TextButton(onClick = { refresh++ }) { Text("Reintentar") }
            }
        }
        val data = result ?: return@LazyColumn
        if (data.count == 0) item { Text("Sin servicios para estos filtros.") }
        items(data.items, key = { it.id }) { row ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("#" + row.id + " · " + row.client, style = MaterialTheme.typography.titleMedium)
                    Text(listOfNotNull(row.date, row.service, row.status).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall)
                    Text(row.team.ifBlank { "Sin personal asignado" })
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (row.ext != null) MaterialButton(vm, row.id)
                        if (state != "closed") Button(enabled = !sending && !loading, onClick = {
                            target = row.id
                            picker.launch(formats.keys.toTypedArray())
                        }) { Text(if (row.ext == null) "Subir lista" else "Reemplazar") }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton({ page = data.page - 1 }, enabled = data.page > 1 && !loading) { Text("Anterior") }
                Text("${data.page} de ${data.pages}")
                TextButton({ page = data.page + 1 }, enabled = data.page < data.pages && !loading) { Text("Ver más") }
            }
        }
    }
}

data class MaterialHistory(val client: String, val versions: List<MaterialVersion>)
data class MaterialVersion(val id: Long, val date: String, val receive: Boolean, val giveback: Boolean,
                           val receipts: List<ReceiptRow>)
data class ReceiptRow(val name: String, val date: String, val entries: List<ReturnRow>)
data class ReturnRow(val material: String, val quantity: String, val unit: String, val date: String,
                     val id: Long = 0, val confirmed_by: String? = null, val confirmed_at: String? = null,
                     val can_confirm: Boolean = false)

@Composable
fun MaterialButton(vm: GdsViewModel, id: Long) {
    var show by rememberSaveable(id) { mutableStateOf(false) }
    OutlinedButton(onClick = { show = true }) { Text("Materiales") }
    if (show) key(id) { MaterialDialog(vm, id) { show = false } }
}

@Composable
private fun MaterialDialog(vm: GdsViewModel, id: Long, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var history by remember { mutableStateOf<MaterialHistory?>(null) }
    var confirming by remember { mutableStateOf<ReturnRow?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    LaunchedEffect(reload) {
        busy = true
        error = ""
        try {
            history = vm.sessionRequest { api(it.server).materialHistory(it.bearer(), id) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            history = null
            error = materialError(e)
        } finally {
            busy = false
        }
    }
    fun save(data: Map<String,String>, saved: () -> Unit) {
        if (busy) return
        busy = true
        notice = ""
        error = ""
        scope.launch {
            try {
                val response = vm.sessionRequest { api(it.server).recordMaterial(it.bearer(), id, data) }
                check(response["status"] == "ok")
                saved()
                notice = when (data["action"]) {
                    "receive" -> "Recepción confirmada"
                    "confirm_return" -> "Recepción física confirmada en Almacén"
                    else -> "Devolución registrada"
                }
                reload++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = when ((e as? HttpException)?.code()) {
                    400 -> "Revisa material, unidad y cantidad positiva con hasta 3 decimales."
                    409 -> "La lista o el registro cambió. Actualiza el historial."
                    else -> materialError(e)
                }
            } finally {
                busy = false
            }
        }
    }
    confirming?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text("Recepción física · #$id") },
            text = { Text("¿Recibiste en Almacén ${entry.quantity} ${entry.unit} de ${entry.material}?") },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text("Cancelar") } },
            confirmButton = {
                Button(enabled = !busy, onClick = {
                    confirming = null
                    save(mapOf("action" to "confirm_return", "entry" to entry.id.toString())) {}
                }) { Text("Sí, recibí") }
            }
        )
    }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text("Materiales · #$id") },
        text = {
            Column {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (notice.isNotEmpty()) Text(notice, color = MaterialTheme.colorScheme.primary)
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                val data = history
                if (data != null) {
                    Text(data.client, style = MaterialTheme.typography.titleMedium)
                    if (data.versions.isEmpty()) Text("Almacén aún no ha subido una lista.")
                    LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(data.versions, key = { it.id }) { doc ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                HorizontalDivider()
                                Text(if (doc.id == data.versions.first().id) "Lista vigente" else "Lista anterior",
                                    style = MaterialTheme.typography.titleSmall)
                                Text(doc.date)
                                OpenList(vm, id, doc.id)
                                if (doc.receive) Button(enabled = !busy, onClick = {
                                    save(mapOf("document" to doc.id.toString(), "action" to "receive")) {}
                                }) { Text("Confirmar que recibí los materiales") }
                                if (doc.giveback) ReturnForm(doc.id, busy, ::save)
                                if (doc.receipts.isEmpty()) Text("Sin recepción registrada")
                                doc.receipts.forEach { receipt ->
                                    Text("Recibió " + receipt.name + " · " + receipt.date,
                                        style = MaterialTheme.typography.titleSmall)
                                    if (receipt.entries.isEmpty()) Text("Sin devoluciones registradas")
                                    receipt.entries.forEach { entry ->
                                        Text("Devolvió ${entry.quantity} ${entry.unit} de ${entry.material} · ${entry.date}")
                                        when {
                                            entry.confirmed_at != null -> Text(
                                                "Recibió en Almacén: ${entry.confirmed_by} · ${entry.confirmed_at}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary)
                                            entry.can_confirm -> FilledTonalButton(
                                                enabled = !busy, onClick = { confirming = entry }
                                            ) { Text("Confirmar recepción física") }
                                            else -> Text("Sin confirmación de Almacén", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = { reload++ }, enabled = !busy) { Text("Actualizar") } },
        confirmButton = { TextButton(onClick = close, enabled = !busy) { Text("Cerrar") } }
    )
}

@Composable
private fun ReturnForm(document: Long, busy: Boolean, submit: (Map<String,String>, () -> Unit) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var material by rememberSaveable { mutableStateOf("") }
    var quantity by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf("") }
    var event by rememberSaveable { mutableStateOf(java.util.UUID.randomUUID().toString()) }
    if (!expanded) {
        FilledTonalButton(onClick = { expanded = true }) { Text("Devolver sobrantes") }
        return
    }
    OutlinedTextField(material, { material = it.take(160) }, enabled = !busy,
        label = { Text("Material devuelto") }, singleLine = true)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(quantity, { quantity = it.replace(',', '.').take(14) }, Modifier.weight(1f),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
            enabled = !busy, label = { Text("Cantidad") }, singleLine = true)
        OutlinedTextField(unit, { unit = it.take(30) }, Modifier.weight(1f),
            enabled = !busy, label = { Text("Unidad") }, singleLine = true)
    }
    val valid = quantity.matches(Regex("[0-9]{1,9}([.][0-9]{1,3})?")) && quantity.toDouble() > 0
    Button(enabled = !busy && valid && material.isNotBlank() && unit.isNotBlank(), onClick = {
        submit(mapOf("document" to document.toString(), "action" to "return", "event" to event,
            "material" to material.trim(), "quantity" to quantity, "unit" to unit.trim())) {
            event = java.util.UUID.randomUUID().toString()
            material = ""
            unit = ""
            quantity = ""
            expanded = false
        }
    }) { Text("Registrar devolución") }
}
