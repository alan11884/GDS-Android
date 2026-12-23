package com.gds.movil

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun GdsButton(onClick: () -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier,
              shape: Shape = MaterialTheme.shapes.small, content: @Composable RowScope.() -> Unit) {
    Button(onClick = onClick, enabled = enabled, shape = shape,
        modifier = modifier.fillMaxWidth().heightIn(min = 50.dp)
            .then(if (enabled) Modifier.background(ActionBlue, shape) else Modifier),
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Color.White),
        content = content)
}

@Composable
fun DashboardHeader(title: String, subtitle: String? = null, reports: (() -> Unit)? = null) {
    GdsHeader(title, subtitle) {
        if (reports != null) GdsButton(onClick = reports) {
            Text("Mis reportes")
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 8.dp).size(18.dp))
        }
    }
}

@Composable
private fun LoginField(label: String, value: String, enabled: Boolean, icon: ImageVector,
                       hint: String, password: Boolean = false, change: (String) -> Unit) {
    ReportInput(label, value, enabled, hint, singleLine = true, icon = icon,
        transform = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        change = change)
}

@Composable
private fun LoginIdentity(online: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Image(painterResource(R.drawable.gds_logo_styled), null,
            Modifier.size(52.dp).background(Color.White, RoundedCornerShape(14.dp)).padding(6.dp))
        Column(Modifier.weight(1f)) {
            Text("GDS MÓVIL  ·  v${BuildConfig.VERSION_NAME}", color = Color(0xFF8EC5FF), fontSize = 12.sp,
                lineHeight = 16.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
            Text("Iniciar sesión", color = Color.White, style = MaterialTheme.typography.headlineSmall)
        }
        if (online) {
            SignalDot(Emerald)
        }
    }
}

@Composable
private fun LoginFeedback(message: String, online: Boolean) {
    val color = if (online) Color(0xFF8FF0C4) else Color(0xFFFF9DAB)
    Text(message, Modifier.fillMaxWidth().background(color.copy(alpha = .10f), RoundedCornerShape(10.dp))
        .padding(horizontal = 10.dp, vertical = 6.dp), color = color,
        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
}

@Composable
fun LoginPanel(server: String, username: String, password: String, busy: Boolean, online: Boolean,
               message: String, editServer: (String) -> Unit, checkServer: () -> Unit,
               editUser: (String) -> Unit, editPassword: (String) -> Unit, login: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Night).surveyLines(Sky).drawBehind {
        drawRect(Brush.linearGradient(listOf(Color(0x2E2F8CFF), Color.Transparent),
            end = Offset(size.width * .6f, size.height * .34f)))
        drawRect(Brush.radialGradient(listOf(Color(0x2129D18F), Color.Transparent),
            Offset(size.width * .78f, size.height * .2f), (size.height * .32f).coerceAtLeast(1f)))
        drawRect(Brush.radialGradient(listOf(Color(0x2421A8FF), Color.Transparent),
            Offset(size.width * .2f, size.height * .82f), (size.height * .35f).coerceAtLeast(1f)))
    }, contentAlignment = Alignment.Center) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val compact = maxHeight < 520.dp * scale
        val tight = maxHeight < 360.dp * scale
        val gap = if (compact) 6.dp else 10.dp
        Column(Modifier.padding(horizontal = 12.dp, vertical = if (compact) 4.dp else 12.dp)
            .widthIn(max = 440.dp).fillMaxWidth()
            .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(gap)) {
            if (!tight) LoginIdentity(online)
            FormGroup("Acceso", step = 1, fixed = true) {
                LoginField("Usuario o correo", username, !busy, Icons.Outlined.Person, "usuario@gds.com", change = editUser)
                LoginField("Contraseña", password, !busy, Icons.Outlined.Lock, "Ingresa tu contraseña", true, editPassword)
                GdsButton(onClick = login, enabled = !busy) {
                    Text("Entrar al sistema", fontWeight = FontWeight.Bold)
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 10.dp).size(19.dp))
                }
                if (message.isNotEmpty()) LoginFeedback(message, online)
            }
            FormGroup("Servidor", step = 2, initiallyOpen = !compact || server.isBlank(), summary = server) {
                LoginField("Dirección de Django", server, !busy, Icons.Outlined.Settings, "https://", change = editServer)
                OutlinedButton(onClick = checkServer, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.small) {
                    Text("Comprobar servidor")
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Primer acceso con conexión a Django y cuenta de pruebas.",
                        color = Color(0xFFB8C8DC), fontSize = 13.sp, lineHeight = 17.sp)
                    if (BuildConfig.DEBUG) Text("HTTP habilitado solo en esta versión de desarrollo.",
                        color = Color(0xFFFFD477), fontSize = 13.sp, lineHeight = 17.sp)
                }
            }
        }
    }
}
