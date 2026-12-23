package com.gds.movil

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.gson.Gson
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.*

class UpdateProvider : FileProvider()

data class MobileRelease(
    val code: Int = 0, val minimum: Int = 0, val version: String = "",
    val notes: String = "", val sha256: String = "", val size: Long = 0
) {
    val required get() = minimum > BuildConfig.VERSION_CODE
    fun validate() {
        require(minimum in 0..code)
        if (code != 0) {
            require(size in 1L..104857600L && sha256.matches(Regex("[a-f0-9]{64}")))
            require(version.isNotBlank())
        }
    }
}

@Suppress("DEPRECATION")
private suspend fun downloadUpdate(context: Context, vm: GdsViewModel, release: MobileRelease,
                                   progress: (Float) -> Unit): File {
    val body = vm.sessionRequest { api(it.server, 60).updateApk(it.bearer(), release.code) }
    return body.use {
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val file = File.createTempFile("gds-", ".apk", dir)
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                val input = body.byteStream()
                var total = 0L
                file.outputStream().use { out ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= release.size)
                        digest.update(buffer, 0, count)
                        out.write(buffer, 0, count)
                        progress(total.toFloat() / release.size)
                    }
                }
                require(total == release.size && digest.digest().joinToString("") { "%02x".format(it) } == release.sha256)
                val pm = context.packageManager
                val apk = requireNotNull(pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES))
                val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                require(apk.packageName == context.packageName && apk.versionCode == release.code &&
                    apk.versionName == release.version && !apk.signatures.isNullOrEmpty() &&
                    apk.signatures.contentEquals(installed.signatures))
                file
            } catch (e: Exception) {
                file.delete()
                throw e
            }
        }
    }
}

@Composable
fun UpdatePrompt(vm: GdsViewModel) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("updates", Context.MODE_PRIVATE) }
    val server = vm.server
    val gson = remember { Gson() }
    var release by remember {
        mutableStateOf(runCatching {
            gson.fromJson(prefs.getString(server, null), MobileRelease::class.java)
                ?.takeIf { it.required && it.code > BuildConfig.VERSION_CODE }
        }.getOrNull())
    }
    var skipped by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(vm.updateCheck, vm.online) {
        try {
            val info = vm.sessionRequest { api(it.server).latest(it.bearer()) }
            info.validate()
            prefs.edit().putString(server, if (info.required) gson.toJson(info) else null).apply()
            release = info.takeIf { it.code > BuildConfig.VERSION_CODE }
            if (!loading) message = ""
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (release != null) message = "Revisa la VPN y vuelve a intentarlo."
        }
    }
    val item = release ?: return
    if (!item.required && item.code == skipped) return
    val later = { if (!item.required && !loading) skipped = item.code }
    AlertDialog(
        onDismissRequest = later,
        title = { Text(if (item.required) "Actualización obligatoria" else "Actualización disponible") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("GDS Móvil " + item.version + " · %.1f MB".format(item.size / 1048576.0),
                    style = MaterialTheme.typography.titleMedium)
                if (item.notes.isNotBlank()) Text(item.notes)
                if (item.required) Text("Instala esta versión para continuar.")
                Text("Guarda tu trabajo antes de instalar. Android pedirá confirmación.")
                if (loading) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text("Descargando " + (progress * 100).toInt() + "%")
                }
                if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(enabled = !loading, onClick = {
                scope.launch {
                    loading = true
                    progress = 0f
                    message = ""
                    try {
                        if (!context.packageManager.canRequestPackageInstalls()) {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + context.packageName)))
                        } else {
                            val file = downloadUpdate(context, vm, item) { progress = it }
                            if (release == item) {
                                val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", file)
                                context.startActivity(Intent(Intent.ACTION_VIEW)
                                    .setDataAndType(uri, "application/vnd.android.package-archive")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: IllegalArgumentException) {
                        message = "El APK no coincide con la versión o firma esperada. Avisa al administrador."
                    } catch (_: Exception) {
                        message = "No se pudo actualizar. Revisa la VPN, los permisos y el espacio disponible."
                    } finally {
                        loading = false
                    }
                }
            }) { Text(if (context.packageManager.canRequestPackageInstalls()) "Actualizar" else "Permitir instalación") }
        },
        dismissButton = {
            if (!loading) {
                if (!item.required) TextButton(onClick = later) { Text("Más tarde") }
                else TextButton(onClick = { vm.updateCheck++ }) { Text("Volver a consultar") }
            }
        }
    )
}
