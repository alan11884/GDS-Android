package com.gds.movil

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class ClientPoint(val lat: Double, val lng: Double) {
    companion object {
        fun parse(lat: String, lng: String): ClientPoint? {
            val y = lat.trim().toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: return null
            val x = lng.trim().toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: return null
            return ClientPoint(y, x)
        }
    }

    fun coordinates() = mapOf(
        "lat" to String.format(Locale.ROOT, "%.6f", lat),
        "lng" to String.format(Locale.ROOT, "%.6f", lng)
    )
}

internal fun clientQuery(address: String, city: String): String? {
    val street = address.trim()
    val town = city.trim()
    if (street.length < 3) return null
    return if (town.isBlank() || street.contains(town, ignoreCase = true)) street else "$street, $town"
}

internal fun clientAddress(street: String?, number: String?, district: String?, line: String?,
                           city: String?, municipality: String?): Map<String, String> {
    fun String?.clean() = this?.trim()?.takeIf { it.isNotBlank() }
    val town = city.clean() ?: municipality.clean()
    val road = street.clean()?.let { name ->
        val house = number.clean()?.takeUnless { name.endsWith(" $it") }
        val streetLine = listOfNotNull(name, house).joinToString(" ")
        val area = district.clean()?.takeUnless { it.equals(town, true) || it.equals(name, true) }
        listOfNotNull(streetLine, area).joinToString(", ")
    } ?: line.clean()?.takeUnless { it.equals(town, true) }
    return buildMap {
        if (road != null) put("direccion", road)
        if (town != null) put("ciudad", town)
    }
}

internal sealed interface ClientLookup {
    class Forward(val query: String, val fillCity: Boolean = false) : ClientLookup
    class Reverse(val point: ClientPoint, val missingOnly: Boolean = false) : ClientLookup
}

internal class ClientGeocoder(context: Context) {
    private val service = Geocoder(context.applicationContext, Locale("es", "MX"))

    suspend fun lookup(request: ClientLookup): Map<String, String> {
        val results = addresses(request)
        return when (request) {
            is ClientLookup.Forward -> results.firstNotNullOfOrNull { result ->
                if (!result.hasLatitude() || !result.hasLongitude()) null
                else ClientPoint.parse(result.latitude.toString(), result.longitude.toString())?.let { point ->
                    val city = result.locality?.takeIf { it.isNotBlank() } ?: result.subAdminArea
                    if (request.fillCity && !city.isNullOrBlank()) point.coordinates() + ("ciudad" to city)
                    else point.coordinates()
                }
            }.orEmpty()
            is ClientLookup.Reverse -> results.map { result ->
                clientAddress(result.thoroughfare, result.subThoroughfare, result.subLocality,
                    if (result.maxAddressLineIndex >= 0) result.getAddressLine(0) else null,
                    result.locality, result.subAdminArea)
            }.maxByOrNull { it.size }.orEmpty()
        }
    }

    // Legacy providers block. Run them off the UI thread and ignore late callbacks after cancellation.
    @Suppress("DEPRECATION")
    private suspend fun addresses(request: ClientLookup): List<Address> = suspendCancellableCoroutine { pending ->
        if (Build.VERSION.SDK_INT >= 33) {
            val listener = object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<Address>) { pending.resume(addresses) }
                override fun onError(errorMessage: String?) { pending.resumeWithException(IOException(errorMessage)) }
            }
            when (request) {
                is ClientLookup.Forward -> service.getFromLocationName(request.query, 3, listener)
                is ClientLookup.Reverse -> service.getFromLocation(request.point.lat, request.point.lng, 3, listener)
            }
        } else {
            Dispatchers.IO.asExecutor().execute {
                if (pending.isActive) {
                    val result = runCatching {
                        when (request) {
                            is ClientLookup.Forward -> service.getFromLocationName(request.query, 3)
                            is ClientLookup.Reverse -> service.getFromLocation(request.point.lat, request.point.lng, 3)
                        }.orEmpty()
                    }
                    pending.resumeWith(result)
                }
            }
        }
    }
}
