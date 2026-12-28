package com.gds.movil

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.room.*
import androidx.room.Query as RoomQuery
import com.google.gson.Gson
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*
import retrofit2.http.Query as RetrofitQuery
import java.security.KeyStore
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class User(val id: Long, val username: String, val name: String, val email: String, val role: String)
data class Tokens(val access_token: String, val refresh_token: String, val access_expires_at: String, val refresh_expires_at: String, val user: User)
data class Login(val username: String, val password: String, val device_name: String = "GDS Android")
data class Refresh(val refresh_token: String)
data class Health(val status: String)
data class Profile(val user: User)
data class ReportDto(
    val id: Long, val status: String?, val fecha: String?, val cliente: String?,
    val direccion: String?, val ciudad: String?, val cliente_telefono: String? = null,
    val cliente_contacto: String? = null, val inst_descripcion: String? = null,
    val lat: String? = null, val lng: String? = null, val tipo_servicio: String?,
    val notas: String?, val fecha_limite_entrega: String?, val updated_at: String?
)
data class ReportPage(val results: List<ReportDto>, val next_after_id: Long?)
data class Session(val server: String, val tokens: Tokens, val validatedAt: Long)
data class UserPhotoPayload(val image:String?=null,val remove:Boolean=false)
data class UserPhotoReceipt(val status:String,val photo:String?=null)
data class MemoryPhotoPayload(val image:String,val description:String="",val section:String="annex")
data class MemoryPhotoReceipt(val status:String,val photo_id:Long=0L,val path:String?=null)
data class ClientMatches(val items: List<Map<String, String>>)

interface Api {
    @GET("warehouse/") suspend fun warehouse(@Header("Authorization") token: String,
        @RetrofitQuery("q") query: String, @RetrofitQuery("state") state: String,
        @RetrofitQuery("page") page: Int): WarehousePage
    @Multipart @POST("warehouse/{id}/upload/") suspend fun uploadMaterials(
        @Header("Authorization") token: String, @Path("id") id: Long,
        @Part file: okhttp3.MultipartBody.Part): Map<String,String>
    @Streaming @GET("warehouse/{id}/file/") suspend fun materialFile(
        @Header("Authorization") token: String, @Path("id") id: Long,
        @RetrofitQuery("document") document: Long): okhttp3.ResponseBody
    @GET("warehouse/{id}/history/") suspend fun materialHistory(
        @Header("Authorization") token: String, @Path("id") id: Long): MaterialHistory
    @POST("warehouse/{id}/record/") suspend fun recordMaterial(
        @Header("Authorization") token: String, @Path("id") id: Long,
        @Body data: Map<String, String>): Map<String, String>
    @GET("updates/") suspend fun latest(@Header("Authorization") token: String): MobileRelease
    @retrofit2.http.Streaming
    @GET("updates/{code}/apk/") suspend fun updateApk(@Header("Authorization") token: String,
        @retrofit2.http.Path("code") code: Int): okhttp3.ResponseBody
    @POST("clientes/sugerencias/")
    suspend fun clientMatches(@Header("Authorization") token: String, @Body search: Map<String, String>): ClientMatches
    @POST("proyectistas/levantamientos/{id}/ia/") suspend fun surveyAi121(@Header("Authorization") token:String,@Path("id") id:Long,@Body input:Map<String,String>):com.google.gson.JsonObject
    @GET("proyectistas/levantamientos/{id}/archivos/") suspend fun projectAttachments12(@Header("Authorization") token:String,@Path("id") id:Long):com.google.gson.JsonObject
    @Multipart @POST("proyectistas/levantamientos/{id}/archivos/subir/") suspend fun projectUpload12(@Header("Authorization") token:String,@Path("id") id:Long,@Part("kind") kind:okhttp3.RequestBody,@Part("description") description:okhttp3.RequestBody,@Part("event_id") event:okhttp3.RequestBody,@Part("version") version:okhttp3.RequestBody,@Part file:okhttp3.MultipartBody.Part):OpReceipt09
    @Streaming @GET("proyectistas/levantamientos/{id}/archivos/{kind}/{attachment}/") suspend fun projectDownload12(@Header("Authorization") token:String,@Path("id") id:Long,@Path("kind") kind:String,@Path("attachment") attachment:Long):okhttp3.ResponseBody
    @POST("admin/reportes/{id}/gastos/parque/importar/")
    suspend fun importParque(@Header("Authorization") token: String, @Path("id") id: Long,
                             @Body selection: ParqueSelection): ParqueImportResult
    @GET("admin/reportes/{id}/gastos/parque/")
    suspend fun parquePreview(@Header("Authorization") token: String, @Path("id") id: Long,
                              @RetrofitQuery("despues_de") cursor: String): ParquePage
    @GET("admin/reportes/{id}/gastos/") suspend fun adminExpenses11(@Header("Authorization") token:String,@Path("id") id:Long):com.google.gson.JsonObject
    @Streaming @GET("admin/documentos/{module}/{id}/{visit}/word/") suspend fun adminWord11(@Header("Authorization") token:String,@Path("module") module:String,@Path("id") id:Long,@Path("visit") visit:Long):okhttp3.ResponseBody
    @POST("tecnico/levantamientos/") suspend fun createSurvey10(@Header("Authorization") token:String,@Body payload:Map<String,String>):OpReceipt09
    @GET("tecnico/levantamientos/{id}/") suspend fun surveyDetail10(@Header("Authorization") token:String,@Path("id") id:Long):com.google.gson.JsonObject
    @Multipart @POST("tecnico/levantamientos/{id}/materiales/") suspend fun materialSheet10(@Header("Authorization") token:String,@Path("id") id:Long,@Part archivo:okhttp3.MultipartBody.Part,@Part("event_id") event:okhttp3.RequestBody,@Part("base_version") version:okhttp3.RequestBody):OpReceipt09
    @Streaming @GET("tecnico/reportes/{id}/visitas/{visit}/word/") suspend fun visitWord10(@Header("Authorization") token:String,@Path("id") id:Long,@Path("visit") visit:Long):okhttp3.ResponseBody
    @Streaming @GET("tecnico/fotograficos/{id}/word/") suspend fun photoWord10(@Header("Authorization") token:String,@Path("id") id:Long):okhttp3.ResponseBody

    @POST("reportes/{id}/start-offline/") suspend fun startOffline10(@Header("Authorization") token:String,@Path("id") id:Long,@Body payload:StartPayload10):StartReceipt10
    @GET("reportes/{id}/form/") suspend fun historicalForm10(@Header("Authorization") token:String,@Path("id") id:Long,@RetrofitQuery("visit_id") visit:Long):ServiceForm
    @Multipart @POST("levantamientos/{id}/cotizacion/") suspend fun uploadQuote09(@Header("Authorization") token:String,@Path("id") id:Long,@Part("event_id") event:okhttp3.RequestBody,@Part("comentarios") notes:okhttp3.RequestBody,@Part file:okhttp3.MultipartBody.Part):OpReceipt09
    @Streaming @GET("cotizaciones/{id}/archivo/") suspend fun downloadQuote09(@Header("Authorization") token:String,@Path("id") id:Long):okhttp3.ResponseBody
    @GET("reportes/{id}/visitas/{visit}/documento/") suspend fun visitDocument09(@Header("Authorization") token:String,@Path("id") id:Long,@Path("visit") visit:Long):com.google.gson.JsonObject
    @GET("reportes/{id}/visitas/{visit}/imagen/{photo}/") suspend fun visitImage09(@Header("Authorization") token:String,@Path("id") id:Long,@Path("visit") visit:Long,@Path("photo") photo:Long):com.google.gson.JsonObject
    @Streaming @GET("admin/usuarios/{id}/foto/") suspend fun userPhoto(@Header("Authorization") token:String,@Path("id") id:Long):okhttp3.ResponseBody
    @POST("admin/usuarios/{id}/foto/") suspend fun uploadUserPhoto(@Header("Authorization") token:String,@Path("id") id:Long,@Body payload:UserPhotoPayload):UserPhotoReceipt
    @POST("memorias/{id}/foto/") suspend fun uploadMemoryPhoto(@Header("Authorization") token:String,@Path("id") id:Long,@Body payload:MemoryPhotoPayload):MemoryPhotoReceipt
    @POST("memorias/{id}/ia/") suspend fun memoryAi(@Header("Authorization") token:String,@Path("id") id:Long,@Body input:Map<String,String>):com.google.gson.JsonObject
    @GET("operations/{module}/{id}/") suspend fun operations09(@Header("Authorization") token:String,@Path("module") module:String,@Path("id") id:Long):OpMenu09
    @POST("operations/{module}/{id}/execute/") suspend fun execute09(@Header("Authorization") token:String,@Path("module") module:String,@Path("id") id:Long,@Body command:OpRequest09):OpReceipt09
    @GET("reportes/{id}/monitor/") suspend fun monitor09(@Header("Authorization") token:String,@Path("id") id:Long):com.google.gson.JsonObject
    @Streaming @GET("reportes/{id}/fotos/{photo}/") suspend fun reportPhoto(@Header("Authorization") token:String,@Path("id") id:Long,@Path("photo") photo:Long):okhttp3.ResponseBody
    @GET("monitoreo/") suspend fun monitorList(@Header("Authorization") token:String):com.google.gson.JsonObject
    @POST("reportes/{id}/close/") suspend fun closeVisit(@Header("Authorization") token:String,@Path("id") id:Long,@Body payload:ClosePayload):CloseReceipt
    @POST("reportes/{id}/evidence/") suspend fun uploadEvidence(@Header("Authorization") token:String,@Path("id") id:Long,@Body payload:EvidencePayload):EvidenceReceipt
    @POST("reportes/{id}/tracking/") suspend fun track(@Header("Authorization") token:String,@Path("id") id:Long,@Body payload:TrackRequest):TrackReceipt
    @POST("reportes/{id}/start/") suspend fun startService(@Header("Authorization") token:String,@Path("id") id:Long):ServiceForm
    @POST("reportes/{id}/form/save/") suspend fun saveService(@Header("Authorization") token:String,@Path("id") id:Long,@Body capture:ServiceCapture):NoteReceipt
    @GET("modules/") suspend fun modules(@Header("Authorization") token:String):ModuleIndex
    @GET("modules/{key}/") suspend fun moduleRows(@Header("Authorization") token:String,@Path("key") key:String,@RetrofitQuery("after_id") after:Long):ModulePage
    @GET("notifications/") suspend fun notificationsFeed(@Header("Authorization") token:String,@RetrofitQuery("unread_only") unreadOnly:Int=1,@RetrofitQuery("after") after:Long?=null,@RetrofitQuery("limit") limit:Int=20):com.google.gson.JsonObject
    @POST("reportes/{id}/note/") suspend fun saveNote(@Header("Authorization") token:String,@Path("id") id:Long,@Body note:NoteRequest):NoteReceipt
    @GET("health/") suspend fun health(): Health
    @POST("auth/login/") suspend fun login(@Body login: Login): Tokens
    @POST("auth/refresh/") suspend fun refresh(@Body refresh: Refresh): Tokens
    @POST("auth/logout/") suspend fun logout(@Header("Authorization") token: String): Map<String,String>
    @GET("auth/profile/") suspend fun profile(@Header("Authorization") token: String): Profile
    @GET("reportes/") suspend fun reports(@Header("Authorization") token: String, @RetrofitQuery("after_id") after: Long, @RetrofitQuery("limit") limit: Int = 100): ReportPage
}
fun normalizeServer(raw: String): String {
    val url = raw.trim().toHttpUrl()
    require(url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null) { "Introduce solo la dirección base del servidor." }
    require(url.encodedPath == "/") { "No agregues rutas a la dirección del servidor." }
    require(url.isHttps || BuildConfig.DEBUG) { "Se requiere HTTPS." }
    return url.toString().trimEnd('/')
}
fun api(server: String, readSeconds: Long = 15): Api = Retrofit.Builder().baseUrl("${normalizeServer(server)}/api/mobile/v1/")
    .client(OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(readSeconds, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build())
    .addConverterFactory(GsonConverterFactory.create()).build().create(Api::class.java)

@Entity(tableName = "reports", primaryKeys = ["owner", "id"])
data class CachedReport(
    val owner: String, val id: Long, val status: String?, val fecha: String?,
    val cliente: String?, val direccion: String?, val ciudad: String?,
    val clienteTelefono: String? = null, val clienteContacto: String? = null,
    val instDescripcion: String? = null, val lat: String? = null, val lng: String? = null,
    val tipoServicio: String?, val notas: String?, val updatedAt: String?
)
@Dao interface ReportDao {
    @RoomQuery("SELECT * FROM reports WHERE owner = :owner ORDER BY id DESC") suspend fun list(owner: String): List<CachedReport>
    @RoomQuery("DELETE FROM reports WHERE owner = :owner") suspend fun delete(owner: String)
    @RoomQuery("DELETE FROM reports") suspend fun clear()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(rows: List<CachedReport>)
    @Transaction suspend fun replace(owner: String, rows: List<CachedReport>) { delete(owner); insert(rows) }
}
@Database(entities = [CachedReport::class], version = 2, exportSchema = false)
abstract class LocalDb : RoomDatabase() { abstract fun reports(): ReportDao }

class Vault(context: Context) {
    private val prefs = context.getSharedPreferences("gds_private", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val alias = "gds_session_v1"
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun save(session: Session) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.doFinal(gson.toJson(session).toByteArray(Charsets.UTF_8))
        check(prefs.edit().putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP)).putString("data", Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit())
    }
    fun load(): Session? = try {
        val data = prefs.getString("data", null)
        val iv = prefs.getString("iv", null)
        if (data == null || iv == null) null else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))) }
            gson.fromJson(String(cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)), Charsets.UTF_8), Session::class.java)
        }
    } catch (_: Exception) { clear(); null }
    fun clear() { prefs.edit().remove("iv").remove("data").commit() }
    fun server(): String = prefs.getString("server", "http://10.0.2.2:8000") ?: "http://10.0.2.2:8000"
    fun server(value: String) { prefs.edit().putString("server", value).apply() }
}
fun Session.owner() = "$server#${tokens.user.id}"
fun Session.bearer() = "Bearer ${tokens.access_token}"
fun Session.offlineAllowed(): Boolean = System.currentTimeMillis() - validatedAt in 0..86_400_000L && runCatching { Instant.parse(tokens.refresh_expires_at).isAfter(Instant.now()) }.getOrDefault(false)

data class ModuleIndex(val modules: List<String>)
data class ModulePage(val results: List<Map<String, com.google.gson.JsonElement>>, val next_after_id: Long?)
data class NoteRequest(val event_id: String, val notas: String, val base_version: String)
data class NoteReceipt(val status: String, val event_id: String, val updated_at: String, val visit_id:Long?=null)
@Entity(tableName="module_cache", primaryKeys=["owner","module","id"])
data class ModuleRow(val owner:String,val module:String,val id:Long,val payload:String)
@Entity(tableName="pending_notes", primaryKeys=["owner","reportId"])
data class PendingNote(val owner:String,val reportId:Long,val eventId:String,val note:String,val version:String,val problem:String="")
@Dao interface ExtendedDao {
    @RoomQuery("SELECT * FROM module_cache WHERE owner=:owner ORDER BY module,id DESC") suspend fun rows(owner:String):List<ModuleRow>
    @RoomQuery("DELETE FROM module_cache WHERE owner=:owner") suspend fun deleteRows(owner:String)
    @RoomQuery("DELETE FROM module_cache") suspend fun clearRows()
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun putRows(rows:List<ModuleRow>)
    @Transaction suspend fun replace(owner:String, rows:List<ModuleRow>) { deleteRows(owner); putRows(rows) }
    @RoomQuery("SELECT * FROM pending_notes WHERE owner=:owner ORDER BY reportId") suspend fun notes(owner:String):List<PendingNote>
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun putNote(note:PendingNote)
    @RoomQuery("DELETE FROM pending_notes WHERE owner=:owner AND reportId=:id AND eventId=:event") suspend fun removeNote(owner:String,id:Long,event:String)
}
@Database(entities=[ModuleRow::class,PendingNote::class],version=1,exportSchema=false)
abstract class ExtendedDb:RoomDatabase(){ abstract fun extended():ExtendedDao }

data class ServiceMaterial(val nombre:String,val cantidad:Int)
// GDS 0.7.1: la hora local solo limita edición; Django decide al sincronizar.
internal fun ServiceForm.documentWindowOpen(now: java.time.Instant = java.time.Instant.now()): Boolean {
    val deadline = fecha_limite_entrega
    if (deadline.isNullOrBlank()) return true
    return runCatching { !now.isAfter(java.time.OffsetDateTime.parse(deadline).toInstant()) }.getOrDefault(false)
}

data class ServicePhotoRef(val id:Long,val descripcion:String="",val created_at:String="")
data class ServiceForm(val id:Long,val status:String,val base_version:String,val editable:Boolean,val can_start:Boolean,val fields:Map<String,String>,val tecnicos:String?,val proyectista:String?,val fecha_limite_entrega:String?,val visit_id:Long?,val fecha_real:String?,val hora_inicio_real:String?,val hora_fin_real:String?,val visitas:List<Map<String,com.google.gson.JsonElement>>,val materials:List<ServiceMaterial>,val photo_count:Int,val has_signature:Boolean,val offline_start_visit_id:Long?=null,val offline_start_offer:StartOffer10?=null,val photos:List<ServicePhotoRef>?=null)
data class ServiceCapture(val event_id:String,val base_version:String,val visit_id:Long,val fields:Map<String,String>,val materials:List<ServiceMaterial>,val fecha_real:String?,val hora_inicio_real:String?,val hora_fin_real:String?)
@Entity(tableName="service_queue",primaryKeys=["owner","reportId"])
data class PendingService(val owner:String,val reportId:Long,val eventId:String,val payload:String,val problem:String="")
@Dao interface ServiceDao {
    @RoomQuery("SELECT * FROM service_queue WHERE owner=:owner ORDER BY reportId") suspend fun list(owner:String):List<PendingService>
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun add(item:PendingService)
    @Update suspend fun update(item:PendingService)
    @RoomQuery("DELETE FROM service_queue WHERE owner=:owner AND reportId=:id AND eventId=:event") suspend fun remove(owner:String,id:Long,event:String)
}
@Database(entities=[PendingService::class],version=1,exportSchema=false)
abstract class ServiceDb:RoomDatabase(){ abstract fun queue():ServiceDao }
