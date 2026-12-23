package com.gds.movil

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun SurveyWorkspace(
    title: String, subtitle: String, close: () -> Unit, canClose: Boolean = true,
    toolbar: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = { if (canClose) close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Night).safeDrawingPadding().imePadding(),
            contentAlignment = Alignment.TopCenter) {
            val compact = maxHeight < 400.dp
            Column(Modifier.widthIn(max = 780.dp).fillMaxSize()) {
                Row(Modifier.fillMaxWidth().background(sectionHeader).padding(start = 14.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(title, style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
                        if (!compact) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AdminMuted)
                    }
                    IconButton(onClick = close, enabled = canClose) { Icon(Icons.Default.Close, "Cerrar") }
                }
                HorizontalDivider(color = sectionBorder)
                if (!compact) toolbar?.invoke()
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
                footer?.invoke()
            }
        }
    }
}

@Composable
internal fun SurveyNotice(title: String, message: String, tint: Color = Sky,
                          action: (@Composable () -> Unit)? = null) {
    val shape = MaterialTheme.shapes.small
    Row(Modifier.fillMaxWidth().background(tint.copy(alpha = .08f), shape)
        .border(1.dp, tint.copy(alpha = .27f), shape).padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(Modifier.size(8.dp).background(tint, CircleShape))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tint)
            if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall, color = AdminMuted)
        }
        action?.invoke()
    }
}

@Composable
internal fun SurveyAction(label: String, enabled: Boolean, click: () -> Unit) {
    FilledTonalButton(onClick = click, enabled = enabled, shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFF16365A), contentColor = Sky)) {
        Text(label)
    }
}
