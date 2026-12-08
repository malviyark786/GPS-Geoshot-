package com.example.service

import android.Manifest

/**
 * Computes only the runtime permissions that have NOT yet been granted.
 * Already-granted permissions are never included so the app never re-prompts
 * once a permission has been received.
 */
object PermissionHelper {

    fun resolveMissingPermissions(
        cameraGranted: Boolean,
        locationGranted: Boolean,
        includeCamera: Boolean,
        includeLocation: Boolean,
    ): List<String> = buildList {
        if (includeCamera && !cameraGranted) {
            add(Manifest.permission.CAMERA)
        }
        if (includeLocation && !locationGranted) {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }
}
