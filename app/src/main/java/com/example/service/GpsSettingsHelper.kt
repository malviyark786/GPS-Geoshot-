package com.example.service

import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.provider.Settings
import androidx.activity.result.IntentSenderRequest
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority

object GpsSettingsHelper {

    /**
     * Checks whether device Location/GPS is currently turned ON.
     */
    fun isGpsEnabled(context: Context): Boolean {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return false
        if (!LocationManagerCompat.isLocationEnabled(locationManager)) return false

        val gpsEnabled = runCatching {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        }.getOrDefault(false)
        if (gpsEnabled) return true

        val networkEnabled = runCatching {
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
        if (networkEnabled) return true

        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            runCatching {
                locationManager.isProviderEnabled(LocationManager.FUSED_PROVIDER)
            }.getOrDefault(false)
        } else {
            false
        }
    }

    /**
     * Uses Google Play Services SettingsClient to verify high-accuracy GPS is enabled.
     * If GPS is already enabled, invokes [onAlreadyEnabled] without prompting.
     * If GPS is off and resolvable in-app, invokes [onResolutionRequired] with the native dialog request.
     * Otherwise invokes [onFallbackSettingsNeeded] so the UI can guide the user to Location Settings.
     */
    fun checkAndRequestEnableGps(
        context: Context,
        onAlreadyEnabled: () -> Unit,
        onResolutionRequired: (IntentSenderRequest) -> Unit,
        onFallbackSettingsNeeded: () -> Unit,
    ) {
        if (isGpsEnabled(context)) {
            onAlreadyEnabled()
            return
        }

        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
            .setMinUpdateIntervalMillis(800L)
            .build()
        val settingsRequest = LocationSettingsRequest.Builder()
            .addLocationRequest(locationRequest)
            .setAlwaysShow(true)
            .build()

        runCatching {
            LocationServices.getSettingsClient(context)
                .checkLocationSettings(settingsRequest)
                .addOnSuccessListener {
                    if (isGpsEnabled(context)) {
                        onAlreadyEnabled()
                    } else {
                        onFallbackSettingsNeeded()
                    }
                }
                .addOnFailureListener { exception ->
                    if (exception is ResolvableApiException) {
                        val intentSenderRequest = IntentSenderRequest
                            .Builder(exception.resolution.intentSender)
                            .build()
                        onResolutionRequired(intentSenderRequest)
                    } else {
                        onFallbackSettingsNeeded()
                    }
                }
        }.onFailure {
            onFallbackSettingsNeeded()
        }
    }

    fun openDeviceLocationSettings(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
        }
    }
}
