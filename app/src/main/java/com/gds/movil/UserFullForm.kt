package com.gds.movil

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File

private fun encodeAvatarBitmap(bitmap: Bitmap): String {
    val scale = minOf(1f, 800f / maxOf(bitmap.width, bitmap.height))
    val small = if (scale < 1f) {
        Bitmap.createScaledBitmap(
            bitmap,
            maxOf(1, (bitmap.width * scale).toInt()),
            maxOf(1, (bitmap.height * scale).toInt()),
            true
        )
    } else bitmap
    val bytes = ByteArrayOutputStream()
    check(small.compress(Bitmap.CompressFormat.JPEG, 86, bytes))
    val raw = bytes.toByteArray()
    require(raw.size <= 900_000) { "La imagen excede el tamaño permitido." }
    return Base64.encodeToString(raw, Base64.NO_WRAP)
}

private fun loadAvatarBitmap(context: android.content.Context, uri: Uri): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    require(bounds.outWidth > 0 && bounds.outHeight > 0)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1200) sample *= 2
    return requireNotNull(
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    )
}

@Composable
internal fun UserAvatar(
    userId: Long,
    name: String,
    hasPhotoHint: Boolean = true,
    preview: Bitmap? = null,
    sizeDp: Int = 44
) {
    val vm = LocalOperationsVm.current
    val cached = vm?.userPhotoCache?.get(userId)
    LaunchedEffect(userId, hasPhotoHint) {
        if (vm != null && userId > 0L && hasPhotoHint && !vm.userPhotoCache.containsKey(userId)) {
            vm.loadUserPhoto(userId)
        }
    }
    val bmp = preview ?: cached
    val initials = remember(name) {
        name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            .take(2).joinToString("") { it.take(1).uppercase() }.ifBlank { "U" }
    }
    val mod = Modifier
        .size(sizeDp.dp)
        .clip(CircleShape)
        .border(1.5.dp, Color.White.copy(alpha = 0.22f), CircleShape)

    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Foto de perfil de $name",
            contentScale = ContentScale.Crop,
            modifier = mod.background(Color(0xFF0E1B2E))
        )
    } else {
        Box(
            mod.background(
                Brush.linearGradient(listOf(Color(0xFF1E4D8C), Color(0xFF0F294A)))
            ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                initials,
                color = Color(0xFFE2E8F0),
                fontWeight = FontWeight.Bold,
                fontSize = (sizeDp * 0.36f).sp
            )
        }
    }
}

@Composable
internal fun UserFullFormDialog(
    userId: Long,
    isCreate: Boolean,
    schema: List<OpField09>,
    values: Map<String, String>,
    otherActions: List<OpAction09>,
    loading: Boolean,
    attempted: Boolean,
    canSubmit: Boolean,
    error: String,
    pendingPhoto: Bitmap?,
    onPendingPhotoChange: (Bitmap?) -> Unit,
    onChange: (String, String) -> Unit,
    onSelectOtherAction: (OpAction09) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit
) {
    val vm = LocalOperationsVm.current
    val context = LocalContext.current
    var cameraPath by rememberSaveable(userId) { mutableStateOf<String?>(null) }
    var photoBusy by remember(userId) { mutableStateOf(false) }
    var photoMsg by remember(userId) { mutableStateOf("") }
    var photoOk by remember(userId) { mutableStateOf(false) }
    var showPassword by remember(userId) { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = cameraPath?.let { File(it) }
        try {
            if (ok && file != null) {
                onPendingPhotoChange(loadAvatarBitmap(context, Uri.fromFile(file)))
                photoMsg = ""
            }
        } catch (_: Exception) {
            photoOk = false
            photoMsg = "No se pudo leer la fotografía capturada."
        } finally {
            file?.delete()
            cameraPath = null
        }
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                onPendingPhotoChange(loadAvatarBitmap(context, uri))
                photoMsg = ""
            } catch (_: Exception) {
                photoOk = false
                photoMsg = "No se pudo leer la imagen seleccionada."
            }
        }
    }

    val busy = loading || photoBusy
    val displayName = values["name"].orEmpty().ifBlank { if (isCreate) "Nuevo usuario" else "Usuario #$userId" }
    val hasServerPhoto = userId > 0L && vm?.userPhotoCache?.get(userId) != null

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
                            if (isCreate) "Nuevo usuario" else "Editar usuario #$userId",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF1F5F9)
                        )
                        Text(
                            if (isCreate) "Cuenta, rol y foto de perfil" else "Perfil, permisos y seguridad de cuenta",
                            fontSize = 12.5.sp,
                            color = Color(0xFF8DA6C4)
                        )
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }

                // Body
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

                    // Section 1: Profile Photo
                    FormGroup("Fotografía de perfil", step = 1, fixed = true) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            UserAvatar(
                                userId = userId,
                                name = displayName,
                                hasPhotoHint = userId > 0L,
                                preview = pendingPhoto,
                                sizeDp = 82
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    displayName,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFF1F5F9)
                                )
                                Text(
                                    when {
                                        pendingPhoto != null -> "Vista previa lista para guardar"
                                        hasServerPhoto -> "Fotografía actual en el servidor"
                                        else -> "Sin fotografía asignada"
                                    },
                                    fontSize = 12.5.sp,
                                    color = if (pendingPhoto != null) Emerald else Color(0xFF8DA6C4)
                                )
                            }
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    try {
                                        val dir = File(context.cacheDir, "mobile_camera").apply { mkdirs() }
                                        val file = File.createTempFile("avatar_${userId}_", ".jpg", dir)
                                        cameraPath = file.absolutePath
                                        cameraLauncher.launch(
                                            FileProvider.getUriForFile(context, context.packageName + ".camera", file)
                                        )
                                    } catch (_: Exception) {
                                        cameraPath?.let { File(it).delete() }
                                        cameraPath = null
                                        photoOk = false
                                        photoMsg = "Cámara no disponible."
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                                shape = MaterialTheme.shapes.small
                            ) {
                                Icon(painterResource(R.drawable.ic_evidence_camera), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Cámara")
                            }
                            OutlinedButton(
                                onClick = { galleryLauncher.launch("image/*") },
                                enabled = !busy,
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                                shape = MaterialTheme.shapes.small
                            ) {
                                Icon(painterResource(R.drawable.ic_evidence_gallery), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Galería")
                            }
                        }

                        if (!isCreate && pendingPhoto != null && vm != null && vm.online) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onPendingPhotoChange(null) },
                                    enabled = !busy,
                                    modifier = Modifier.weight(0.8f).heightIn(min = 46.dp),
                                    shape = MaterialTheme.shapes.small
                                ) { Text("Descartar") }
                                GdsButton(
                                    onClick = {
                                        try {
                                            val b64 = encodeAvatarBitmap(pendingPhoto)
                                            photoBusy = true; photoMsg = ""
                                            vm.uploadUserPhoto(userId, b64, remove = false) { res ->
                                                photoBusy = false
                                                res.fold({
                                                    photoOk = true
                                                    photoMsg = "Fotografía actualizada."
                                                    onPendingPhotoChange(null)
                                                }, { e ->
                                                    photoOk = false
                                                    photoMsg = e.message ?: "No se pudo subir la foto."
                                                })
                                            }
                                        } catch (e: Exception) {
                                            photoOk = false
                                            photoMsg = e.localizedMessage ?: "Imagen inválida."
                                        }
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.weight(1.2f)
                                ) { Text("Subir foto ahora", fontWeight = FontWeight.Bold) }
                            }
                        } else if (!isCreate && hasServerPhoto && pendingPhoto == null && vm != null && vm.online) {
                            OutlinedButton(
                                onClick = {
                                    photoBusy = true; photoMsg = ""
                                    vm.uploadUserPhoto(userId, null, remove = true) { res ->
                                        photoBusy = false
                                        res.fold({
                                            photoOk = true
                                            photoMsg = "Fotografía eliminada."
                                        }, { e ->
                                            photoOk = false
                                            photoMsg = e.message ?: "No se pudo eliminar la foto."
                                        })
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                shape = MaterialTheme.shapes.small,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Quitar fotografía actual")
                            }
                        }

                        if (photoMsg.isNotBlank()) {
                            Text(
                                photoMsg,
                                color = if (photoOk) Emerald else MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Section 2: Account Fields
                    FormGroup("Datos de la cuenta", step = 2, fixed = true) {
                        schema.forEach { f ->
                            val value = values[f.key].orEmpty()
                            val label = when (f.key) {
                                "username" -> "Usuario (para iniciar sesión)"
                                "name" -> "Nombre completo"
                                "email" -> "Correo electrónico"
                                "role" -> "Rol en el sistema"
                                "password" -> if (isCreate) "Contraseña inicial (mín. 8 caracteres)" else "Contraseña"
                                else -> f.label
                            }
                            val caption = if (f.required) "$label *" else label

                            if (f.options.isNotEmpty()) {
                                ReportLabel(caption)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    f.options.chunked(2).forEach { pair ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            pair.forEach { option ->
                                                val selected = value == option.value
                                                val chipShape = RoundedCornerShape(10.dp)
                                                Row(
                                                    Modifier
                                                        .weight(1f)
                                                        .clip(chipShape)
                                                        .background(if (selected) Sky.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.04f))
                                                        .border(
                                                            1.dp,
                                                            if (selected) Sky else Color.White.copy(alpha = 0.12f),
                                                            chipShape
                                                        )
                                                        .clickable(enabled = !loading && !attempted) {
                                                            onChange(f.key, option.value)
                                                        }
                                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.Person,
                                                        null,
                                                        Modifier.size(16.dp),
                                                        tint = if (selected) Sky else Color(0xFF8DA6C4)
                                                    )
                                                    Text(
                                                        option.label,
                                                        fontSize = 13.sp,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (selected) Color.White else Color(0xFFCBD5E1)
                                                    )
                                                }
                                            }
                                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            } else if (f.key == "password") {
                                ReportInput(
                                    label = caption,
                                    value = value,
                                    enabled = !loading && !attempted,
                                    singleLine = true,
                                    maxLines = 1,
                                    transform = if (showPassword) VisualTransformation.None else PasswordVisualTransformation()
                                ) { onChange(f.key, it) }
                                Row(
                                    Modifier.fillMaxWidth().clickable { showPassword = !showPassword },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(checked = showPassword, onCheckedChange = { showPassword = it })
                                    Text("Mostrar contraseña", fontSize = 13.sp, color = Color(0xFFAAC1DA))
                                }
                            } else {
                                ReportInput(
                                    label = caption,
                                    value = value,
                                    enabled = !loading && !attempted,
                                    singleLine = true,
                                    maxLines = 1
                                ) { onChange(f.key, it) }
                            }
                        }
                    }

                    // Section 3: Security & Status Actions (Edit mode)
                    if (!isCreate && otherActions.isNotEmpty()) {
                        FormGroup("Seguridad y estado", step = 3, fixed = true) {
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

                    val saveAction: () -> Unit = {
                        if (!isCreate && pendingPhoto != null && vm != null && vm.online) {
                            try {
                                val b64 = encodeAvatarBitmap(pendingPhoto)
                                photoBusy = true
                                vm.uploadUserPhoto(userId, b64, remove = false) { res ->
                                    photoBusy = false
                                    if (res.isSuccess) {
                                        onPendingPhotoChange(null)
                                        onSubmit()
                                    } else {
                                        photoOk = false
                                        photoMsg = res.exceptionOrNull()?.message ?: "Error al subir la foto."
                                    }
                                }
                            } catch (e: Exception) {
                                photoOk = false
                                photoMsg = e.localizedMessage ?: "Imagen inválida."
                            }
                        } else {
                            onSubmit()
                        }
                    }
                    val submitLabel = when {
                        attempted -> "Reintentar"
                        isCreate -> "Crear usuario"
                        else -> "Guardar cambios"
                    }

                    Button(
                        onClick = saveAction,
                        enabled = canSubmit && !photoBusy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1565C0),
                            contentColor = Color.White,
                            disabledContainerColor = Color(0xFF1A3150),
                            disabledContentColor = Color(0xFF8DA6C4)
                        )
                    ) {
                        Text(submitLabel, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }

                    Spacer(Modifier.height(16.dp))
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
                        enabled = !busy,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.small
                    ) { Text("Cancelar") }
                    Button(
                        onClick = {
                            if (!isCreate && pendingPhoto != null && vm != null && vm.online) {
                                try {
                                    val b64 = encodeAvatarBitmap(pendingPhoto)
                                    photoBusy = true
                                    vm.uploadUserPhoto(userId, b64, remove = false) { res ->
                                        photoBusy = false
                                        if (res.isSuccess) {
                                            onPendingPhotoChange(null)
                                            onSubmit()
                                        } else {
                                            photoOk = false
                                            photoMsg = res.exceptionOrNull()?.message ?: "Error al subir la foto."
                                        }
                                    }
                                } catch (e: Exception) {
                                    photoOk = false
                                    photoMsg = e.localizedMessage ?: "Imagen inválida."
                                }
                            } else {
                                onSubmit()
                            }
                        },
                        enabled = canSubmit && !photoBusy,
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
                                attempted -> "Reintentar"
                                isCreate -> "Crear usuario"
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

internal fun encodeUserAvatarForUpload(bitmap: Bitmap): String = encodeAvatarBitmap(bitmap)
