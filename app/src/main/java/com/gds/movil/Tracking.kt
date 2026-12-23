package com.gds.movil

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.location.*
import android.os.*
import androidx.core.content.ContextCompat
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.*
import java.time.Instant
import java.util.UUID

data class TrackPoint(val event_id:String,val captured_at:String,val lat:Double,val lng:Double,val accuracy:Float?)
data class TrackRequest(val visit_id:Long,val points:List<TrackPoint>)
data class TrackReceipt(val status:String,val accepted:List<String>)
@Entity(tableName="route_points")
data class RoutePoint(@PrimaryKey val event:String,val owner:String,val report:Long,val visit:Long,val captured:String,val lat:Double,val lng:Double,val accuracy:Float?)
@Dao interface RouteDao {
    @Insert suspend fun put(p:RoutePoint)
    @Query("SELECT * FROM route_points WHERE owner=:owner AND report=:report AND visit=:visit ORDER BY captured LIMIT 20") suspend fun batch(owner:String,report:Long,visit:Long):List<RoutePoint>
    @Query("DELETE FROM route_points WHERE owner=:owner AND event IN (:ids)") suspend fun ack(owner:String,ids:List<String>)
}
@Database(entities=[RoutePoint::class],version=1,exportSchema=false)
abstract class RouteDb:RoomDatabase(){abstract fun route():RouteDao}
class TrackingService:Service(),LocationListener {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private lateinit var db:RouteDb
    private lateinit var manager:LocationManager
    private lateinit var vault:Vault
    private var job:Job?=null
    private var owner=""; private var report=0L; private var visit=0L
    private var last=0L
    private var paused=false
    private var writeFailed=false
    private val writes=mutableSetOf<Job>()
    companion object {
        private var active:TrackingService?=null
        fun hasOtherActive(owner:String,report:Long):Boolean=active?.let{it.owner!=owner || it.report!=report} ?: false
        suspend fun pauseForClose(owner:String,report:Long,visit:Long) {
            val service=active ?: return
            if(service.owner!=owner || service.report!=report || service.visit!=visit) return
            service.paused=true
            service.manager.removeUpdates(service)
            service.job?.cancelAndJoin()
            service.writes.toList().joinAll()
            service.stopSelf()
            check(!service.writeFailed){"Hubo un error al guardar ubicación. Revisa la ruta antes de cerrar."}
        }
    }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onCreate(){super.onCreate();db=Room.databaseBuilder(this,RouteDb::class.java,"gds_routes.db").build();manager=getSystemService(LocationManager::class.java);vault=Vault(this);getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("tracking","Monitoreo de servicio",NotificationManager.IMPORTANCE_LOW))}
    private fun notification(text:String):Notification {
        val stop=PendingIntent.getService(this,4,Intent(this,TrackingService::class.java).setAction("stop"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open=PendingIntent.getActivity(this,5,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this,"tracking").setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("GDS · Servicio #$report").setContentText(text).setContentIntent(open).setOngoing(true).addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Detener seguimiento",stop).build()).build()
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(intent?.action=="stop"){stopSelf();return START_NOT_STICKY}
        if(job?.isActive==true){return START_NOT_STICKY}
        owner=intent?.getStringExtra("owner").orEmpty();report=intent?.getLongExtra("report",0)?:0;visit=intent?.getLongExtra("visit",0)?:0
        if(owner.isBlank()||report<=0||visit<=0){stopSelf();return START_NOT_STICKY}
        if(ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED && ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED){stopSelf();return START_NOT_STICKY}
        try { startForeground(41,notification("Iniciando seguimiento")); for(provider in listOf(LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER)){if(manager.isProviderEnabled(provider)) manager.requestLocationUpdates(provider,10_000L,0f,this,Looper.getMainLooper())} } catch(e:Exception){stopSelf();return START_NOT_STICKY}
        active=this; paused=false
        job=scope.launch { while(isActive){
            val session=withContext(Dispatchers.IO){vault.load()}
            if(session==null||session.owner()!=owner||!session.offlineAllowed()||session.tokens.user.role !in listOf("tecnico","tecnicos")){stopSelf();break}
            if(StartStore10(this@TrackingService).list(owner).any{it.reportId==report && it.payload.visit_id==visit}){
                getSystemService(NotificationManager::class.java).notify(41,notification("Salida pendiente · guardando ruta local"));delay(15_000);continue
            }
            try{
                val batch=db.route().batch(owner,report,visit)
                val receipt=api(session.server).track(session.bearer(),report,TrackRequest(visit,batch.map{TrackPoint(it.event,it.captured,it.lat,it.lng,it.accuracy)}))
                require(receipt.status=="ok"&&receipt.accepted.toSet()==batch.map{it.event}.toSet())
                if(receipt.accepted.isNotEmpty())db.route().ack(owner,receipt.accepted)
                getSystemService(NotificationManager::class.java).notify(41,notification("Conectado · ruta en seguimiento"))
            }catch(e:CancellationException){throw e}catch(e:retrofit2.HttpException){if(e.code() in listOf(403,404,409)){stopSelf();break};getSystemService(NotificationManager::class.java).notify(41,notification("Pendiente de conexión o sesión"))}catch(e:Exception){getSystemService(NotificationManager::class.java).notify(41,notification("Sin conexión · guardando ruta local"))}
            delay(15_000)
        }}
        return START_NOT_STICKY
    }
    override fun onLocationChanged(location:Location){
        val now=SystemClock.elapsedRealtime();if(paused||now-last<10_000||owner.isBlank())return;last=now
        val p=RoutePoint(UUID.randomUUID().toString(),owner,report,visit,Instant.ofEpochMilli(location.time).toString(),location.latitude,location.longitude,if(location.hasAccuracy())location.accuracy else null)
        val write=scope.launch{try{db.route().put(p)}catch(e:CancellationException){throw e}catch(e:Exception){writeFailed=true;getSystemService(NotificationManager::class.java).notify(41,notification("Error al guardar ubicación"))}}
        writes.removeAll{it.isCompleted}; writes.add(write)
    }
    override fun onProviderEnabled(provider:String){}
    override fun onProviderDisabled(provider:String){}
    @Deprecated("legacy callback") override fun onStatusChanged(provider:String?,status:Int,extras:Bundle?){}
    override fun onDestroy(){if(active===this)active=null;manager.removeUpdates(this);scope.cancel();stopForeground(STOP_FOREGROUND_REMOVE);db.close();super.onDestroy()}
}
