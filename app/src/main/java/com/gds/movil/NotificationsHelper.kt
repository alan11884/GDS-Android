package com.gds.movil

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import retrofit2.HttpException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal object NotificationsHelper {
    private val polling = Mutex()
    private const val CHANNEL_ID = "gds_alerts_v1"
    private const val CHANNEL_NAME = "Alertas GDS"
    private const val PREFS = "gds_notif_state"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Notificaciones de reportes, asignaciones, cotizaciones y levantamientos"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 250, 150, 250)
            setSound(soundUri, audioAttrs)
        }
        manager.createNotificationChannel(channel)
    }

    fun hasPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun lastSeenId(context: Context, owner: String): Long {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong("last_id_$owner", 0L)
    }

    private fun saveLastSeenId(context: Context, owner: String, id: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong("last_id_$owner", id)
            .apply()
    }

    suspend fun pollAndNotify(context: Context) {
        if (!hasPermission(context) || !polling.tryLock()) return
        try {
            withContext(Dispatchers.IO) { poll(context) }
        } finally {
            polling.unlock()
        }
    }

    private suspend fun poll(context: Context) {
        ensureChannel(context)
        val vault = Vault(context)
        var current = vault.load() ?: return
        if (current.tokens.user.role == "almacen") return
        val owner = current.owner()
        val remote = runCatching { api(current.server) }.getOrNull() ?: return

        val lastId = lastSeenId(context, owner)
        val response = try {
            remote.notificationsFeed(current.bearer(), unreadOnly = 1, after = if (lastId > 0L) lastId else null, limit = 20)
        } catch (e: HttpException) {
            if (e.code() != 401) return
            SyncGate.mutex.withLock {
                val latest = vault.load() ?: return
                if (latest.owner() != owner || latest.tokens.user.role != current.tokens.user.role) return
                if (latest.bearer() != current.bearer()) {
                    current = latest
                } else {
                    val tokens = runCatching { remote.refresh(Refresh(latest.tokens.refresh_token)) }.getOrNull() ?: return
                    if (tokens.user.id != latest.tokens.user.id || tokens.user.role != latest.tokens.user.role) return
                    current = latest.copy(tokens = tokens, validatedAt = System.currentTimeMillis())
                    vault.save(current)
                }
            }
            runCatching {
                remote.notificationsFeed(current.bearer(), unreadOnly = 1, after = if (lastId > 0L) lastId else null, limit = 20)
            }.getOrNull() ?: return
        } catch (_: Exception) {
            return
        }

        val arr = response.getAsJsonArray("notifications") ?: JsonArray()
        val items = arr.mapNotNull { el -> if (el.isJsonObject) el.asJsonObject else null }
        if (items.isEmpty()) return

        val maxId = items.maxOfOrNull { runCatching { it.get("id").asLong }.getOrDefault(0L) } ?: 0L
        if (maxId <= lastId) return

        // On the very first poll for this account, notify only the newest unread item
        // (avoid flooding 20 old notifications at once) and advance the cursor.
        val toNotify = if (lastId == 0L) listOf(items.first()) else items.sortedBy {
            runCatching { it.get("id").asLong }.getOrDefault(0L)
        }

        if (hasPermission(context) && vault.load()?.owner() == owner) {
            toNotify.forEach { item ->
                showSystemNotification(context, item)
            }
            saveLastSeenId(context, owner, maxId)
        }
    }

    private fun showSystemNotification(context: Context, item: JsonObject) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val id = runCatching { item.get("id").asLong.toInt() }.getOrDefault(1001)
        val title = item.get("title")?.takeUnless { it.isJsonNull }?.asString?.ifBlank { null } ?: "Nueva notificación GDS"
        val body = item.get("body")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
        val cat = item.get("category_label")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
        val actorObj = item.get("actor")?.takeIf { it.isJsonObject }?.asJsonObject
        val actorName = actorObj?.get("name")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
        val actorRole = actorObj?.get("role_label")?.takeUnless { it.isJsonNull }?.asString.orEmpty()

        val headerMeta = listOfNotNull(
            cat.takeIf { it.isNotBlank() },
            listOf(actorName, actorRole).filter { it.isNotBlank() }.joinToString(" · ").takeIf { it.isNotBlank() }
        ).joinToString(" — ")

        val fullBody = listOf(headerMeta, body).filter { it.isNotBlank() }.joinToString("\n")
            .ifBlank { "Tienes un nuevo movimiento en el sistema." }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_tab", "notificaciones")
        }
        val pi = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(fullBody)
            .setStyle(Notification.BigTextStyle().bigText(fullBody))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        manager.notify(id, notif)
    }
}

class NotificationSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        NotificationsHelper.pollAndNotify(applicationContext)
        return Result.success()
    }
}
