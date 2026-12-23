package com.gds.movil

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

internal class CreationClients(
    val search: suspend (String, String) -> List<Map<String, String>>,
    val applyFields: (Map<String, String>) -> Unit
) {
    fun select(row: Map<String, String>, survey: Boolean) {
        val point = ClientPoint.parse(row["lat"].orEmpty(), row["lng"].orEmpty())
        applyFields(mapOf(
            (if (survey) "cliente_nombre" else "cliente") to row["cliente"].orEmpty(),
            (if (survey) "cliente_direccion" else "direccion") to row["direccion"].orEmpty(),
            "cliente_contacto" to row["cliente_contacto"].orEmpty(),
            "cliente_telefono" to row["cliente_telefono"].orEmpty(),
            "ciudad" to row["ciudad"].orEmpty(),
            "lat" to if (point == null) "" else row.getValue("lat"),
            "lng" to if (point == null) "" else row.getValue("lng")
        ))
    }
}

internal fun Map<String, String>.editCreationField(key: String, value: String): Map<String, String> {
    val next = this + (key to value)
    return if (key in listOf("direccion", "cliente_direccion", "ciudad") && value != this[key] &&
        (!this["lat"].isNullOrBlank() || !this["lng"].isNullOrBlank()))
        next + mapOf("lat" to "", "lng" to "")
    else next
}

@Composable
internal fun ClientHistoryInput(
    field: String,
    label: String,
    value: String,
    enabled: Boolean,
    search: suspend (String, String) -> List<Map<String, String>>,
    select: (Map<String, String>) -> Unit,
    edit: (String) -> Unit
) {
    var typed by remember { mutableStateOf<String?>(null) }
    var width by remember { mutableIntStateOf(0) }
    val query = typed?.takeIf { enabled && it == value }?.trim().orEmpty()
    var matches by remember(query) { mutableStateOf(listOf<Map<String, String>>()) }
    var failed by remember(query) { mutableStateOf(false) }
    LaunchedEffect(query) {
        if (query.length < 2) return@LaunchedEffect
        delay(350)
        try {
            val items = withTimeoutOrNull(6000) { search(field, query) }
            failed = items == null
            matches = items.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }

    Column {
        Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width }
            .onFocusChanged { if (!it.hasFocus) typed = null }) {
            ReportInput(label, value, enabled, singleLine = field == "cliente",
                maxLines = if (field == "cliente") 1 else 4) {
                typed = it
                edit(it)
            }
            DropdownMenu(
                expanded = matches.isNotEmpty() && width > 0,
                onDismissRequest = { typed = null },
                properties = PopupProperties(focusable = false),
                modifier = Modifier.width(with(LocalDensity.current) { width.toDp() })
                    .heightIn(max = 260.dp).background(Color(0xFF13253B))
            ) {
                matches.forEach { row ->
                    DropdownMenuItem(
                        text = {
                            Column(Modifier.padding(vertical = 4.dp)) {
                                Text(row["cliente"].orEmpty(), color = Color.White, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val place = listOfNotNull(row["direccion"], row["ciudad"])
                                    .filter { it.isNotBlank() }.joinToString(", ")
                                Text(place.ifBlank { "Sin dirección registrada" }, color = Color(0xFFBAD1EA),
                                    style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        },
                        onClick = {
                            typed = null
                            select(row)
                        }
                    )
                }
            }
        }
        if (failed) Text("Historial no disponible. Puedes continuar con la captura manual.",
            color = Color(0xFFFBBF24), style = MaterialTheme.typography.bodySmall)
    }
}
