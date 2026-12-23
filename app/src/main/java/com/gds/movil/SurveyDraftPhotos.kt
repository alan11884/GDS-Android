package com.gds.movil

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class SurveyEvidenceDraft(
    val photos: List<DraftPhoto>,
    val serverId: Long?,
    val add: suspend (ByteArray, String) -> Unit,
    val remove: (DraftPhoto) -> Unit,
    val read: (DraftPhoto) -> ByteArray
)

@Composable
internal fun PendingSurveyPhoto(draft: SurveyEvidenceDraft, photo: DraftPhoto, index: Int, editable: Boolean) {
    var confirm by remember(photo.event) { mutableStateOf(false) }
    val thumbnail by produceState<android.graphics.Bitmap?>(null, photo.event) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = draft.read(photo)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = 8 })
            }.getOrNull()
        }
    }
    CompactCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            thumbnail?.let {
                Image(it.asImageBitmap(), "Foto anotada ${index + 1}",
                    Modifier.size(72.dp).clip(MaterialTheme.shapes.small), contentScale = ContentScale.Fit)
            }
            Column(Modifier.weight(1f)) {
                Text("Foto ${index + 1} · Pendiente", style = MaterialTheme.typography.labelLarge, color = Sky)
                Text(photo.description.ifBlank { "Sin descripción" }, maxLines = 3,
                    style = MaterialTheme.typography.bodySmall, color = AdminMuted)
            }
            if (editable) IconButton(onClick = { confirm = true }) {
                Icon(Icons.Default.Delete, "Quitar foto ${index + 1}")
            }
        }
    }
    if (confirm && editable) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("¿Quitar la foto ${index + 1}?") },
        text = { Text(when {
            draft.serverId == null -> "Se eliminará la copia anotada de este borrador."
            draft.photos.size == 1 -> "Se borrará la última copia local pendiente y se cerrará el formulario. El levantamiento #${draft.serverId} y las fotos del servidor se conservarán."
            else -> "Se borrará la copia local y se cancelará su reintento. Las fotos del servidor se conservarán."
        }) },
        confirmButton = { TextButton(onClick = { confirm = false; draft.remove(photo) }) { Text("Quitar") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Conservar") } }
    )
}
