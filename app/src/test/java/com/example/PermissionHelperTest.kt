package com.example

import android.Manifest
import com.example.service.PermissionHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionHelperTest {

    @Test
    fun allGrantedReturnsEmptyList() {
        val missing = PermissionHelper.resolveMissingPermissions(
            cameraGranted = true,
            locationGranted = true,
            includeCamera = true,
            includeLocation = true,
        )
        assertTrue(missing.isEmpty())
    }

    @Test
    fun cameraAlreadyGrantedRequestsOnlyLocation() {
        val missing = PermissionHelper.resolveMissingPermissions(
            cameraGranted = true,
            locationGranted = false,
            includeCamera = true,
            includeLocation = true,
        )
        assertEquals(
            listOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ),
            missing,
        )
    }

    @Test
    fun locationAlreadyGrantedRequestsOnlyCamera() {
        val missing = PermissionHelper.resolveMissingPermissions(
            cameraGranted = false,
            locationGranted = true,
            includeCamera = true,
            includeLocation = true,
        )
        assertEquals(listOf(Manifest.permission.CAMERA), missing)
    }

    @Test
    fun locationOnlyRequestWhenAlreadyGrantedReturnsEmptyList() {
        val missing = PermissionHelper.resolveMissingPermissions(
            cameraGranted = true,
            locationGranted = true,
            includeCamera = false,
            includeLocation = true,
        )
        assertTrue(missing.isEmpty())
    }

    @Test
    fun neitherGrantedRequestsCameraAndLocation() {
        val missing = PermissionHelper.resolveMissingPermissions(
            cameraGranted = false,
            locationGranted = false,
            includeCamera = true,
            includeLocation = true,
        )
        assertEquals(
            listOf(
                Manifest.permission.CAMERA,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ),
            missing,
        )
    }
}
