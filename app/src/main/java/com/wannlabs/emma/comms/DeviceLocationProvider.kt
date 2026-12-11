package com.wannlabs.emma.comms

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

data class DeviceLocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val city: String = "",
    val region: String = "",
    val country: String = "",
    val addressLine: String = "",
    val capturedAtMs: Long = System.currentTimeMillis()
) {
    fun toPromptLine(): String {
        val place = listOf(city, region, country).filter { it.isNotBlank() }.joinToString(", ")
        val addrPart = addressLine.takeIf { it.isNotBlank() && it != place }?.let { " ($it)" } ?: ""
        val coords = "%.5f, %.5f".format(Locale.US, latitude, longitude)
        return if (place.isNotBlank()) {
            "$place$addrPart [GPS: $coords]"
        } else {
            "GPS coordinates $coords"
        }
    }
}

/**
 * Native Android GPS + Network Location & Reverse Geocoder (no Google Play Services required).
 * Caches recent fixes for 2 minutes so Emma always knows where you are with zero prompt delay.
 */
class DeviceLocationProvider(private val context: Context) {
    @Volatile
    private var cached: DeviceLocationSnapshot? = null

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    suspend fun getCurrentLocation(forceFresh: Boolean = false): DeviceLocationSnapshot? =
        withContext(Dispatchers.IO) {
            if (!hasLocationPermission()) return@withContext null

            val existing = cached
            if (!forceFresh && existing != null && System.currentTimeMillis() - existing.capturedAtMs < CACHE_TTL_MS) {
                return@withContext existing
            }

            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return@withContext existing

            val bestLast = getBestLastKnownLocation(lm)
            val fresh = if (forceFresh || bestLast == null || isStale(bestLast)) {
                requestSingleFix(lm) ?: bestLast
            } else {
                bestLast
            } ?: return@withContext existing

            val snapshot = reverseGeocode(fresh)
            cached = snapshot
            snapshot
        }

    @SuppressLint("MissingPermission")
    private fun getBestLastKnownLocation(lm: LocationManager): Location? {
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        var best: Location? = null
        for (p in providers) {
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) {
                best = loc
            }
        }
        return best
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleFix(lm: LocationManager): Location? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val provider = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) ->
                LocationManager.FUSED_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> return null
        }
        return withTimeoutOrNull(4500L) {
            suspendCancellableCoroutine { cont ->
                val signal = android.os.CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                runCatching {
                    lm.getCurrentLocation(provider, signal, context.mainExecutor) { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                }.onFailure {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private suspend fun reverseGeocode(loc: Location): DeviceLocationSnapshot {
        val base = DeviceLocationSnapshot(
            latitude = loc.latitude,
            longitude = loc.longitude,
            accuracyMeters = loc.accuracy
        )
        if (!Geocoder.isPresent()) return base

        val address: Address? = runCatching {
            val geocoder = Geocoder(context, Locale.getDefault())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(2500L) {
                    suspendCancellableCoroutine<Address?> { cont ->
                        geocoder.getFromLocation(loc.latitude, loc.longitude, 1) { list ->
                            if (cont.isActive) cont.resume(list.firstOrNull())
                        }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()
            }
        }.getOrNull()

        if (address == null) return base
        return base.copy(
            city = address.locality ?: address.subAdminArea.orEmpty(),
            region = address.adminArea.orEmpty(),
            country = address.countryName.orEmpty(),
            addressLine = address.getAddressLine(0).orEmpty().take(120)
        )
    }

    private fun isStale(loc: Location): Boolean =
        System.currentTimeMillis() - loc.time > 10 * 60 * 1000L

    companion object {
        private const val CACHE_TTL_MS = 120_000L
    }
}
