package com.gds.movil

import android.content.Context
import androidx.room.Room
import androidx.work.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Shared by foreground operations and WorkManager in the default app process. */
internal object SyncGate {
    val mutex = Mutex()
    @Volatile var foreground = false
}

internal object BackgroundSync {
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    fun schedule(context: Context) {
        val work = PeriodicWorkRequestBuilder<PendingSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(network).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("gds-pending-periodic", ExistingPeriodicWorkPolicy.KEEP, work)
        val notifWork = PeriodicWorkRequestBuilder<NotificationSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(network).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("gds-notif-periodic", ExistingPeriodicWorkPolicy.KEEP, notifWork)
    }
    fun kick(context: Context) {
        val work = OneTimeWorkRequestBuilder<PendingSyncWorker>().setConstraints(network)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork("gds-pending-once", ExistingWorkPolicy.KEEP, work)
    }
}

class PendingSyncWorker(context: Context, params: WorkerParameters): CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = SyncGate.mutex.withLock {
        if (SyncGate.foreground) return@withLock Result.success()
        try { drain() } catch (e: CancellationException) { throw e }
        catch (e: javax.net.ssl.SSLException) { Result.failure() }
        catch (e: IOException) { Result.retry() }
        catch (e: HttpException) { if (e.code() == 429 || e.code() >= 500) Result.retry() else Result.failure() }
        catch (e: Exception) { Result.failure() }
    }
    private suspend fun drain(): Result {
        val ctx = applicationContext
        val vault = Vault(ctx)
        var current = vault.load() ?: return Result.success()
        val owner = current.owner()
        val role = current.tokens.user.role
        if (role == "almacen") return Result.success()
        val remote = api(current.server)
        val extraDb = Room.databaseBuilder(ctx, ExtendedDb::class.java, "gds_extended.db").build()
        val serviceDb = Room.databaseBuilder(ctx, ServiceDb::class.java, "gds_service_queue.db").build()
        try {
            val extra = extraDb.extended()
            val forms = serviceDb.queue()
            val evidence = EvidenceStore(ctx)
            val drafts = DraftStore(ctx)
            val closes = CloseStore(ctx)
            val starts=StartStore10(ctx)
            if (extra.notes(owner).none { it.problem.isBlank() } && forms.list(owner).none { it.problem.isBlank() } && evidence.list(owner).none { it.problem.isBlank() } && closes.list(owner).none { !it.rejected } && starts.list(owner).none{it.problem.isBlank()} && extra.rows(owner).none{it.module=="service_forms"&&drafts.load(owner,it.id)!=null}) return Result.success()
            val profile = try { remote.profile(current.bearer()) } catch (e: HttpException) {
                if (e.code() != 401) throw e
                val tokens = remote.refresh(Refresh(current.tokens.refresh_token))
                require(tokens.user.id == current.tokens.user.id && tokens.user.role == role)
                current = current.copy(tokens = tokens, validatedAt = System.currentTimeMillis())
                vault.save(current)
                remote.profile(current.bearer())
            }
            require(profile.user.id == current.tokens.user.id && profile.user.role == role)
            current = current.copy(tokens=current.tokens.copy(user=profile.user), validatedAt=System.currentTimeMillis())
            vault.save(current)
            TechnicianSync10.drainStarts(current,starts,extra,forms,drafts,closes)
            TechnicianSync10.promoteDrafts(current,extra,forms,drafts,closes,starts)
            val starting=starts.list(owner).map{it.reportId}.toSet()
            val closing = closes.list(owner).map { it.reportId }.toSet()
            for (note in extra.notes(owner)) {
                if (note.problem.isNotBlank() || note.reportId in closing || note.reportId in starting) continue
                try {
                    val receipt = remote.saveNote(current.bearer(), note.reportId, NoteRequest(note.eventId,note.note,note.version))
                    require(receipt.status == "ok" && receipt.event_id == note.eventId)
                    extra.removeNote(owner,note.reportId,note.eventId)
                } catch(e: HttpException) {
                    if(e.code() in listOf(400,403,404,409)) extra.putNote(note.copy(problem="HTTP ${e.code()}: nota conservada")) else throw e
                }
            }
            for (item in forms.list(owner)) {
                if (item.problem.isNotBlank() || item.reportId in starting || extra.notes(owner).any { it.reportId==item.reportId }) continue
                try {
                    val capture = com.google.gson.Gson().fromJson(item.payload,ServiceCapture::class.java)
                    val receipt = remote.saveService(current.bearer(),item.reportId,capture)
                    require(receipt.status=="ok" && receipt.event_id==item.eventId)
                    OfflineClose082.acknowledgeForm(closes,item,capture,receipt)
                    forms.remove(owner,item.reportId,item.eventId)
                } catch(e:HttpException) {
                    if(e.code() in listOf(400,403,404,409)) forms.update(item.copy(problem="${OfflineClose082.errorText(e)}: captura conservada")) else throw e
                }
            }
            val routeDb=Room.databaseBuilder(ctx,RouteDb::class.java,"gds_routes.db").build()
            try {
                for(item in closes.list(owner).filter { !it.rejected && it.reportId !in starting }) {
                    if(!OfflineClose082.readyForClose(item,forms.list(owner),drafts.load(owner,item.reportId)!=null,extra.notes(owner).any{it.reportId==item.reportId})) {
                        val blockedForm=forms.list(owner).firstOrNull{it.reportId==item.reportId && it.problem.isNotBlank()}
                        if(blockedForm!=null) closes.put(item.copy(rejected=true,problem="Cierre pendiente: ${blockedForm.problem}"))
                        continue
                    }
                    try {
                        val receipt=OfflineClose082.send(current,item,routeDb.route())
                        OfflineClose082.invalidate(extra,current,item,receipt)
                        closes.remove(item)
                    } catch(e:HttpException) {
                        if(e.code() in listOf(400,403,404,409)) closes.put(item.copy(rejected=true,problem=OfflineClose082.errorText(e))) else throw e
                    }
                }
            } finally { routeDb.close() }
            val blocked = starting + closes.list(owner).map{it.reportId}.toSet() + extra.notes(owner).map{it.reportId} + forms.list(owner).map{it.reportId}
            for (item in evidence.list(owner).sortedBy { if(it.payload.kind=="signature") 1 else 0 }) {
                if(item.problem.isNotBlank() || item.reportId in blocked || drafts.load(owner,item.reportId)!=null) continue
                try {
                    val receipt=remote.uploadEvidence(current.bearer(),item.reportId,item.payload)
                    require(receipt.status=="ok" && receipt.event_id==item.payload.event_id && receipt.visit_id==item.payload.visit_id)
                    evidence.remove(item)
                } catch(e:HttpException) {
                    if(e.code() in listOf(400,403,404,409)) evidence.put(item.copy(problem="HTTP ${e.code()}: evidencia conservada")) else throw e
                }
            }
            return Result.success()
        } finally { serviceDb.close(); extraDb.close() }
    }
}
