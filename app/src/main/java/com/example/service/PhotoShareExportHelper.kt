package com.example.service

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.GeoFormatters
import com.example.data.GpsPhotoEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PhotoShareExportHelper {

    private const val BRAND_NAME = "GPS GeoShot"
    private const val BRAND_TAGLINE = "Capture. Locate. Verify."
    private const val FILE_PREFIX = "GPSGeoShot"

    fun resolveShareableUri(context: Context, mediaUri: String): Uri? {
        val parsed = runCatching { Uri.parse(mediaUri) }.getOrNull() ?: return null
        return when (parsed.scheme) {
            "content" -> {
                val readable = runCatching {
                    context.contentResolver.openAssetFileDescriptor(parsed, "r")?.use { true } ?: false
                }.getOrDefault(false)
                if (readable) {
                    parsed
                } else {
                    copyStreamToShareCache(context, parsed)
                }
            }
            "file" -> {
                val path = parsed.path ?: return null
                val file = File(path)
                if (!file.exists()) return null
                val authority = "${context.packageName}.fileprovider"
                runCatching {
                    FileProvider.getUriForFile(context, authority, file)
                }.getOrElse {
                    // Fallback: copy to cache/exports so FileProvider can always grant read permission
                    runCatching {
                        val exportDir = prepareExportCacheDir(context)
                        val cachedCopy = File(exportDir, file.name)
                        file.copyTo(cachedCopy, overwrite = true)
                        FileProvider.getUriForFile(context, authority, cachedCopy)
                    }.getOrNull()
                }
            }
            else -> null
        }
    }

    private fun copyStreamToShareCache(context: Context, sourceUri: Uri): Uri? {
        val authority = "${context.packageName}.fileprovider"
        return runCatching {
            val exportDir = prepareExportCacheDir(context)
            val tempFile = File(exportDir, "${FILE_PREFIX}_share_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            FileProvider.getUriForFile(context, authority, tempFile)
        }.getOrNull()
    }

    internal fun prepareExportCacheDir(context: Context): File {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val cutoffMillis = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        runCatching {
            exportDir.listFiles()?.forEach { candidate ->
                if (candidate.isFile && candidate.lastModified() < cutoffMillis) {
                    candidate.delete()
                }
            }
        }
        return exportDir
    }

    fun buildShareTitle(photo: GpsPhotoEntity): String {
        val location = listOf(photo.addressLine, photo.localityLine)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        return when {
            location.isNotBlank() -> "$BRAND_NAME • $location"
            photo.latitude != null && photo.longitude != null ->
                "$BRAND_NAME • ${GeoFormatters.formatDecimalPair(photo.latitude, photo.longitude)}"
            else -> photo.displayName.removeSuffix(".jpg").ifBlank { BRAND_NAME }
        }
    }

    fun buildShareCaption(photo: GpsPhotoEntity): String {
        val fullAddress = listOf(photo.addressLine, photo.localityLine)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        return buildList {
            add("$BRAND_NAME – $BRAND_TAGLINE")
            if (photo.latitude != null && photo.longitude != null) {
                add("GPS: ${GeoFormatters.formatDecimalPair(photo.latitude, photo.longitude)}")
                add(
                    String.format(
                        Locale.US,
                        "Map: https://maps.google.com/?q=%.6f,%.6f",
                        photo.latitude,
                        photo.longitude,
                    ),
                )
            }
            if (fullAddress.isNotBlank()) {
                add(fullAddress)
            }
            if (photo.note.isNotBlank()) {
                add("Note: ${photo.note}")
            }
        }.joinToString("\n")
    }

    fun buildBatchShareCaption(photos: List<GpsPhotoEntity>): String {
        if (photos.size == 1) return buildShareCaption(photos.first())
        val geotaggedCount = photos.count { it.latitude != null && it.longitude != null }
        val locations = photos.mapNotNull { photo ->
            listOf(photo.city, photo.localityLine, photo.addressLine)
                .firstOrNull { it.isNotBlank() }
                ?.trim()
        }.distinct().take(3)

        return buildList {
            add("$BRAND_NAME – ${photos.size} geo-tagged photos ($geotaggedCount with GPS)")
            if (locations.isNotEmpty()) {
                add("Locations: ${locations.joinToString(" • ")}")
            }
        }.joinToString("\n")
    }

    fun buildShareIntent(context: Context, photo: GpsPhotoEntity): Intent? {
        val shareUri = resolveShareableUri(context, photo.mediaUri) ?: return null
        val caption = buildShareCaption(photo)
        val title = buildShareTitle(photo)
        return Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_TEXT, caption)
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TITLE, title)
            clipData = ClipData.newRawUri(photo.displayName, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildShareChooserIntent(
        context: Context,
        photos: List<GpsPhotoEntity>,
        chooserTitle: String = "Share via",
    ): Intent? {
        if (photos.isEmpty()) return null
        if (photos.size == 1) {
            val singleIntent = buildShareIntent(context, photos.first()) ?: return null
            return Intent.createChooser(singleIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }

        val resolvedPairs = photos.mapNotNull { photo ->
            val uri = resolveShareableUri(context, photo.mediaUri) ?: return@mapNotNull null
            photo to uri
        }
        if (resolvedPairs.isEmpty()) return null
        if (resolvedPairs.size == 1) {
            return buildShareChooserIntent(context, listOf(resolvedPairs.first().first), chooserTitle)
        }

        val uris = ArrayList<Uri>(resolvedPairs.size)
        var clipData: ClipData? = null
        resolvedPairs.forEach { (photo, uri) ->
            uris.add(uri)
            if (clipData == null) {
                clipData = ClipData.newRawUri(photo.displayName, uri)
            } else {
                clipData.addItem(ClipData.Item(uri))
            }
        }

        val resolvedPhotos = resolvedPairs.map { it.first }
        val batchTitle = "$BRAND_NAME • ${resolvedPhotos.size} Geo Photos"
        val batchCaption = buildBatchShareCaption(resolvedPhotos)

        val multiIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            putExtra(Intent.EXTRA_TEXT, batchCaption)
            putExtra(Intent.EXTRA_SUBJECT, batchTitle)
            putExtra(Intent.EXTRA_TITLE, batchTitle)
            this.clipData = clipData
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        return Intent.createChooser(multiIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    suspend fun launchShareSheet(
        context: Context,
        photos: List<GpsPhotoEntity>,
        chooserTitle: String = if (photos.size > 1) "Share Geo Photos" else "Share Geo Photo",
    ): Result<Unit> {
        val chooser = withContext(Dispatchers.IO) {
            buildShareChooserIntent(context, photos, chooserTitle)
        } ?: return Result.failure(IllegalStateException("Unable to prepare photo for sharing"))

        return withContext(Dispatchers.Main) {
            runCatching {
                context.startActivity(chooser)
            }
        }
    }

    fun buildExportFileName(photo: GpsPhotoEntity): String {
        val base = photo.displayName.removeSuffix(".jpg").removeSuffix(".jpeg").ifBlank {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                .format(Date(photo.capturedAtMillis))
            "${FILE_PREFIX}_$stamp"
        }
        return "${base}_export.jpg"
    }

    suspend fun exportPhotoToDeviceGallery(
        context: Context,
        photo: GpsPhotoEntity,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val exportName = buildExportFileName(photo)
            val sourceStream = openPhotoInputStream(context, photo.mediaUri)
                ?: error("Source photo file is no longer available")

            sourceStream.use { input ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, exportName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(
                            MediaStore.Images.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_PICTURES}/$FILE_PREFIX/Exports",
                        )
                        put(MediaStore.Images.Media.DATE_TAKEN, photo.capturedAtMillis)
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val destUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("Unable to create export file in device gallery")

                    try {
                        resolver.openOutputStream(destUri)?.use { output ->
                            input.copyTo(output)
                        } ?: error("Unable to write exported photo")

                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(destUri, values, null, null)
                    } catch (err: Throwable) {
                        runCatching { resolver.delete(destUri, null, null) }
                        throw err
                    }

                    "Saved to Pictures/$FILE_PREFIX/Exports/$exportName"
                } else {
                    val exportDir = File(
                        context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                        "$FILE_PREFIX/Exports",
                    ).apply { mkdirs() }
                    val destFile = File(exportDir, exportName)
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output)
                    }
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(destFile.absolutePath),
                        arrayOf("image/jpeg"),
                        null,
                    )
                    "Saved copy as $exportName"
                }
            }
        }
    }

    suspend fun exportPhotoToDocumentUri(
        context: Context,
        photo: GpsPhotoEntity,
        destinationUri: Uri,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val sourceStream = openPhotoInputStream(context, photo.mediaUri)
                ?: error("Source photo file is no longer available")
            sourceStream.use { input ->
                context.contentResolver.openOutputStream(destinationUri)?.use { output ->
                    input.copyTo(output)
                } ?: error("Unable to write to chosen destination")
            }
            "Photo exported to selected location"
        }
    }

    fun buildVerificationReportText(photo: GpsPhotoEntity): String {
        val fullAddress = listOf(photo.addressLine, photo.localityLine)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        val decimal = GeoFormatters.formatDecimalPair(photo.latitude, photo.longitude)
        val dms = GeoFormatters.formatCoordinates(
            photo.latitude,
            photo.longitude,
            com.example.data.CoordinateFormat.DMS,
        )
        val plusCode = if (photo.latitude != null && photo.longitude != null) {
            GeoFormatters.encodePlusCode(photo.latitude, photo.longitude)
        } else {
            "—"
        }
        val capturedAt = GeoFormatters.formatTimestamp(
            photo.capturedAtMillis,
            com.example.data.TimestampFormat.FULL_DAY_TZ,
        )
        val altitude = GeoFormatters.formatAltitude(
            photo.altitudeMeters,
            com.example.data.UnitSystem.METRIC,
        )
        val heading = GeoFormatters.formatCompass(photo.headingDegrees)
        val accuracy = GeoFormatters.formatAccuracy(
            photo.accuracyMeters,
            com.example.data.UnitSystem.METRIC,
        )
        return buildString {
            appendLine("=== $BRAND_NAME – GPS VERIFICATION REPORT ===")
            appendLine("File: ${photo.displayName}")
            appendLine("Captured: $capturedAt")
            appendLine("Coordinates (Decimal): $decimal")
            appendLine("Coordinates (DMS): $dms")
            appendLine("Plus Code: $plusCode")
            if (photo.latitude != null && photo.longitude != null) {
                appendLine(
                    String.format(
                        Locale.US,
                        "Google Maps: https://maps.google.com/?q=%.6f,%.6f",
                        photo.latitude,
                        photo.longitude,
                    ),
                )
            }
            if (fullAddress.isNotBlank()) {
                appendLine("Address: $fullAddress")
            }
            appendLine("Altitude: $altitude | Heading: $heading | Accuracy: $accuracy")
            if (photo.note.isNotBlank()) {
                appendLine("Field Note: ${photo.note}")
            }
            appendLine("Verified with $BRAND_NAME ($BRAND_TAGLINE)")
        }
    }

    fun shareVerificationReport(context: Context, photo: GpsPhotoEntity): Result<Unit> = runCatching {
        val reportText = buildVerificationReportText(photo)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${buildShareTitle(photo)} – GPS Verification Report")
            putExtra(Intent.EXTRA_TEXT, reportText)
        }
        val chooser = Intent.createChooser(sendIntent, "Export GPS Verification Report").apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun openPhotoInputStream(context: Context, mediaUri: String): InputStream? {
        val parsed = runCatching { Uri.parse(mediaUri) }.getOrNull() ?: return null
        return when (parsed.scheme) {
            "content" -> context.contentResolver.openInputStream(parsed)
            "file" -> parsed.path?.let { path ->
                val file = File(path)
                if (file.exists()) FileInputStream(file) else null
            }
            else -> null
        }
    }
}
