package com.gds.movil

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun SurveyDraftChoices(
    store: SurveyLocal121, owner: String, action: String, enabled: Boolean,
    open: (String?) -> Unit
) {
    val drafts = remember(owner, action) { runCatching { store.creationDrafts(owner, action) } }
    GdsButton(enabled = enabled, onClick = { open(null) }) { Text("Empezar en blanco") }
    if (drafts.isFailure) {
        Text("No se pudieron leer los borradores locales. Se conservarán en el teléfono.",
            color = Gold, style = MaterialTheme.typography.bodySmall)
    }
    val pending = drafts.getOrNull().orEmpty()
    if (pending.isEmpty()) return
    ReportLabel("Continuar borrador (${pending.size})")
    pending.forEachIndexed { index, (slot, draft) ->
        val fields = draft.fields
        val title = fields["titulo_proyecto"]?.takeIf(String::isNotBlank)
            ?: fields["cliente_nombre"]?.takeIf(String::isNotBlank) ?: "Borrador ${index + 1}"
        val detail = listOfNotNull(
            fields["cliente_nombre"]?.takeIf { it.isNotBlank() && it != title },
            fields["fecha"]?.takeIf(String::isNotBlank),
            draft.serverId?.let { "Folio #$it" },
            draft.photos?.takeIf { it.isNotEmpty() }?.let { "Fotos: ${it.size}" }
        ).joinToString(" · ")
        OutlinedButton(enabled = enabled, onClick = { open(slot) }, shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), contentPadding = PaddingValues(10.dp)) {
            Column(Modifier.fillMaxWidth()) {
                Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = AdminMuted)
                if (draft.attempted) Text(if (draft.serverId == null) "Envío sin confirmar" else "Envío de evidencias pendiente",
                    color = Gold, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
