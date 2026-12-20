package com.example.service

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.GeoFormatters
import com.example.data.GpsPhotoEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class GisExportFormat(
    val extension: String,
    val mimeType: String,
    val displayLabel: String,
    val subtitle: String,
) {
    KML(
        extension = "kml",
        mimeType = "application/vnd.google-earth.kml+xml",
        displayLabel = "KML 2.2",
        subtitle = "Google Earth, QGIS, ArcGIS",
    ),
    GPX(
        extension = "gpx",
        mimeType = "application/gpx+xml",
        displayLabel = "GPX 1.1",
        subtitle = "QGIS, Garmin, Gaia, OsmAnd",
    ),
}

data class GisExportSummary(
    val totalInputPhotos: Int,
    val geoTaggedPhotos: List<GpsPhotoEntity>,
    val skippedWithoutGps: Int,
    val trackDistanceMeters: Double,
    val minAltitudeMeters: Double?,
    val maxAltitudeMeters: Double?,
) {
    val canIncludeTrack: Boolean get() = geoTaggedPhotos.size >= 2
}

/**
 * Generates standards-compliant KML 2.2 and GPX 1.1 files from GPS GeoShot photos
 * for direct import into GIS software (QGIS, ArcGIS Pro, Google Earth, Garmin, Gaia GPS).
 */
object GisTrackExporter {

    private const val CREATOR_NAME = "GPS GeoShot"
    private const val FILE_PREFIX = "GPSGeoShot"

    private val isoUtcFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
    }

    private val fileTimestampFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    }

    fun formatIsoUtc(millis: Long): String =
        requireNotNull(isoUtcFormat.get()).format(Date(millis))

    fun analyzePhotos(photos: List<GpsPhotoEntity>): GisExportSummary {
        val valid = photos
            .filter { hasValidCoordinates(it) }
            .sortedBy { it.capturedAtMillis }
        val skipped = (photos.size - valid.size).coerceAtLeast(0)

        var totalDistance = 0.0
        for (i in 1 until valid.size) {
            val prev = valid[i - 1]
            val curr = valid[i]
            totalDistance += haversineMeters(
                lat1 = prev.latitude!!,
                lon1 = prev.longitude!!,
                lat2 = curr.latitude!!,
                lon2 = curr.longitude!!,
            )
        }

        val altitudes = valid.mapNotNull { it.altitudeMeters }
        return GisExportSummary(
            totalInputPhotos = photos.size,
            geoTaggedPhotos = valid,
            skippedWithoutGps = skipped,
            trackDistanceMeters = totalDistance,
            minAltitudeMeters = altitudes.minOrNull(),
            maxAltitudeMeters = altitudes.maxOrNull(),
        )
    }

    fun buildDefaultFileName(
        baseName: String,
        format: GisExportFormat,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        val cleaned = baseName
            .trim()
            .replace(Regex("[^A-Za-z0-9_\\-]+"), "_")
            .trim('_')
            .take(48)
        val stem = if (cleaned.isNotBlank()) {
            cleaned
        } else {
            "${FILE_PREFIX}_Track_${requireNotNull(fileTimestampFormat.get()).format(Date(nowMillis))}"
        }
        return "$stem.${format.extension}"
    }

    fun buildDefaultDocumentTitle(photos: List<GpsPhotoEntity>, scopeLabel: String? = null): String {
        if (!scopeLabel.isNullOrBlank()) return "$CREATOR_NAME - $scopeLabel"
        val first = photos.firstOrNull()
        return when {
            photos.size == 1 && first != null -> {
                val place = listOf(first.addressLine, first.localityLine)
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
                if (place.isNotBlank()) place else first.displayName.removeSuffix(".jpg")
            }
            photos.size > 1 -> "$CREATOR_NAME Field Track (${photos.size} points)"
            else -> "$CREATOR_NAME GIS Export"
        }
    }

    fun generateContent(
        photos: List<GpsPhotoEntity>,
        format: GisExportFormat,
        documentTitle: String = buildDefaultDocumentTitle(photos),
        includeTrack: Boolean = true,
        exportedAtMillis: Long = System.currentTimeMillis(),
    ): String = when (format) {
        GisExportFormat.KML -> generateKml(
            photos = photos,
            documentTitle = documentTitle,
            includeTrack = includeTrack,
        )
        GisExportFormat.GPX -> generateGpx(
            photos = photos,
            documentTitle = documentTitle,
            includeTrack = includeTrack,
            exportedAtMillis = exportedAtMillis,
        )
    }

    /**
     * Generates an OGC KML 2.2 document containing styled Photo Waypoints with typed
     * `<ExtendedData>` attributes (for QGIS/ArcGIS attribute tables) and an optional
     * chronological `<LineString>` track.
     */
    fun generateKml(
        photos: List<GpsPhotoEntity>,
        documentTitle: String = buildDefaultDocumentTitle(photos),
        includeTrack: Boolean = true,
    ): String {
        val summary = analyzePhotos(photos)
        val valid = summary.geoTaggedPhotos
        val sb = StringBuilder(2048 + valid.size * 512)

        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<kml xmlns=\"http://www.opengis.net/kml/2.2\">\n")
        sb.append("  <Document>\n")
        sb.append("    <name>").append(escapeXml(documentTitle)).append("</name>\n")
        sb.append("    <description>").append(
            escapeXml(buildDocumentDescription(summary, includeTrack && summary.canIncludeTrack)),
        ).append("</description>\n")

        // Amber survey pin style for waypoints (KML color format: aabbggrr)
        sb.append("    <Style id=\"geoshotWaypoint\">\n")
        sb.append("      <IconStyle>\n")
        sb.append("        <color>ff27adf5</color>\n")
        sb.append("        <scale>1.1</scale>\n")
        sb.append("        <Icon>\n")
        sb.append("          <href>http://maps.google.com/mapfiles/kml/paddle/ylw-circle.png</href>\n")
        sb.append("        </Icon>\n")
        sb.append("      </IconStyle>\n")
        sb.append("      <LabelStyle>\n")
        sb.append("        <scale>0.85</scale>\n")
        sb.append("      </LabelStyle>\n")
        sb.append("    </Style>\n")

        // Route line style for chronological photo tracks
        sb.append("    <Style id=\"geoshotTrack\">\n")
        sb.append("      <LineStyle>\n")
        sb.append("        <color>ff27adf5</color>\n")
        sb.append("        <width>3.5</width>\n")
        sb.append("      </LineStyle>\n")
        sb.append("    </Style>\n")

        // Folder 1: Individual Photo Waypoints
        sb.append("    <Folder>\n")
        sb.append("      <name>Photo Waypoints</name>\n")
        valid.forEachIndexed { index, photo ->
            val lat = photo.latitude!!
            val lon = photo.longitude!!
            val alt = photo.altitudeMeters
            val plusCode = GeoFormatters.encodePlusCode(lat, lon)
            val waypointName = buildWaypointName(photo, index + 1)
            val isoTime = formatIsoUtc(photo.capturedAtMillis)

            sb.append("      <Placemark>\n")
            sb.append("        <name>").append(escapeXml(waypointName)).append("</name>\n")
            sb.append("        <styleUrl>#geoshotWaypoint</styleUrl>\n")
            sb.append("        <TimeStamp><when>").append(isoTime).append("</when></TimeStamp>\n")
            sb.append("        <description>").append(
                escapeXml(buildWaypointDescription(photo, plusCode)),
            ).append("</description>\n")
            sb.append("        <ExtendedData>\n")
            appendKmlData(sb, "file_name", photo.displayName)
            appendKmlData(sb, "captured_utc", isoTime)
            appendKmlData(sb, "latitude", formatCoord(lat))
            appendKmlData(sb, "longitude", formatCoord(lon))
            alt?.let { appendKmlData(sb, "altitude_m", formatDecimal(it)) }
            photo.accuracyMeters?.let { appendKmlData(sb, "accuracy_m", formatDecimal(it.toDouble())) }
            appendKmlData(sb, "heading_deg", formatDecimal(photo.headingDegrees.toDouble()))
            if (plusCode.isNotBlank()) appendKmlData(sb, "plus_code", plusCode)
            if (photo.addressLine.isNotBlank()) appendKmlData(sb, "address", photo.addressLine)
            if (photo.localityLine.isNotBlank()) appendKmlData(sb, "locality", photo.localityLine)
            if (photo.note.isNotBlank()) appendKmlData(sb, "note", photo.note)
            sb.append("        </ExtendedData>\n")
            sb.append("        <Point>\n")
            if (alt != null) {
                sb.append("          <altitudeMode>absolute</altitudeMode>\n")
                sb.append("          <coordinates>")
                    .append(formatCoord(lon)).append(',')
                    .append(formatCoord(lat)).append(',')
                    .append(formatDecimal(alt))
                    .append("</coordinates>\n")
            } else {
                sb.append("          <coordinates>")
                    .append(formatCoord(lon)).append(',')
                    .append(formatCoord(lat)).append(",0")
                    .append("</coordinates>\n")
            }
            sb.append("        </Point>\n")
            sb.append("      </Placemark>\n")
        }
        sb.append("    </Folder>\n")

        // Folder 2: Chronological Track LineString
        if (includeTrack && summary.canIncludeTrack) {
            sb.append("    <Folder>\n")
            sb.append("      <name>Photo Track</name>\n")
            sb.append("      <Placemark>\n")
            sb.append("        <name>").append(escapeXml("$documentTitle Track")).append("</name>\n")
            sb.append("        <description>").append(
                escapeXml(
                    "Chronological path connecting ${valid.size} geo-tagged photos " +
                        "(${formatDistance(summary.trackDistanceMeters)}).",
                ),
            ).append("</description>\n")
            sb.append("        <styleUrl>#geoshotTrack</styleUrl>\n")
            sb.append("        <LineString>\n")
            sb.append("          <tessellate>1</tessellate>\n")
            sb.append("          <coordinates>\n")
            valid.forEach { photo ->
                val alt = photo.altitudeMeters ?: 0.0
                sb.append("            ")
                    .append(formatCoord(photo.longitude!!)).append(',')
                    .append(formatCoord(photo.latitude!!)).append(',')
                    .append(formatDecimal(alt)).append('\n')
            }
            sb.append("          </coordinates>\n")
            sb.append("        </LineString>\n")
            sb.append("      </Placemark>\n")
            sb.append("    </Folder>\n")
        }

        sb.append("  </Document>\n")
        sb.append("</kml>\n")
        return sb.toString()
    }

    /**
     * Generates a Topografix GPX 1.1 document containing `<metadata>`, `<bounds>`,
     * `<wpt>` photo waypoints, and an optional chronological `<trk>` track segment.
     */
    fun generateGpx(
        photos: List<GpsPhotoEntity>,
        documentTitle: String = buildDefaultDocumentTitle(photos),
        includeTrack: Boolean = true,
        exportedAtMillis: Long = System.currentTimeMillis(),
    ): String {
        val summary = analyzePhotos(photos)
        val valid = summary.geoTaggedPhotos
        val sb = StringBuilder(2048 + valid.size * 420)

        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"").append(CREATOR_NAME).append("\" ")
            .append("xmlns=\"http://www.topografix.com/GPX/1/1\" ")
            .append("xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" ")
            .append("xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1 ")
            .append("http://www.topografix.com/GPX/1/1/gpx.xsd\">\n")

        // Metadata + spatial bounding box
        sb.append("  <metadata>\n")
        sb.append("    <name>").append(escapeXml(documentTitle)).append("</name>\n")
        sb.append("    <desc>").append(
            escapeXml(buildDocumentDescription(summary, includeTrack && summary.canIncludeTrack)),
        ).append("</desc>\n")
        sb.append("    <time>").append(formatIsoUtc(exportedAtMillis)).append("</time>\n")
        if (valid.isNotEmpty()) {
            val minLat = valid.minOf { it.latitude!! }
            val maxLat = valid.maxOf { it.latitude!! }
            val minLon = valid.minOf { it.longitude!! }
            val maxLon = valid.maxOf { it.longitude!! }
            sb.append("    <bounds minlat=\"").append(formatCoord(minLat))
                .append("\" minlon=\"").append(formatCoord(minLon))
                .append("\" maxlat=\"").append(formatCoord(maxLat))
                .append("\" maxlon=\"").append(formatCoord(maxLon)).append("\" />\n")
        }
        sb.append("  </metadata>\n")

        // Individual Photo Waypoints
        valid.forEachIndexed { index, photo ->
            val lat = photo.latitude!!
            val lon = photo.longitude!!
            val plusCode = GeoFormatters.encodePlusCode(lat, lon)
            val waypointName = buildWaypointName(photo, index + 1)
            val fullAddress = listOf(photo.addressLine, photo.localityLine)
                .filter { it.isNotBlank() }
                .joinToString(", ")

            sb.append("  <wpt lat=\"").append(formatCoord(lat))
                .append("\" lon=\"").append(formatCoord(lon)).append("\">\n")
            photo.altitudeMeters?.let { alt ->
                sb.append("    <ele>").append(formatDecimal(alt)).append("</ele>\n")
            }
            sb.append("    <time>").append(formatIsoUtc(photo.capturedAtMillis)).append("</time>\n")
            sb.append("    <name>").append(escapeXml(waypointName)).append("</name>\n")
            if (fullAddress.isNotBlank()) {
                sb.append("    <cmt>").append(escapeXml(fullAddress)).append("</cmt>\n")
            }
            sb.append("    <desc>").append(
                escapeXml(buildWaypointDescription(photo, plusCode)),
            ).append("</desc>\n")
            sb.append("    <sym>Photo</sym>\n")
            sb.append("    <type>GeoPhoto</type>\n")
            sb.append("  </wpt>\n")
        }

        // Chronological Track Segment
        if (includeTrack && summary.canIncludeTrack) {
            sb.append("  <trk>\n")
            sb.append("    <name>").append(escapeXml(documentTitle)).append("</name>\n")
            sb.append("    <type>PhotoTrack</type>\n")
            sb.append("    <trkseg>\n")
            valid.forEach { photo ->
                sb.append("      <trkpt lat=\"").append(formatCoord(photo.latitude!!))
                    .append("\" lon=\"").append(formatCoord(photo.longitude!!)).append("\">\n")
                photo.altitudeMeters?.let { alt ->
                    sb.append("        <ele>").append(formatDecimal(alt)).append("</ele>\n")
                }
                sb.append("        <time>").append(formatIsoUtc(photo.capturedAtMillis)).append("</time>\n")
                sb.append("      </trkpt>\n")
            }
            sb.append("    </trkseg>\n")
            sb.append("  </trk>\n")
        }

        sb.append("</gpx>\n")
        return sb.toString()
    }

    /**
     * Writes the generated KML/GPX file to a user-selected Storage Access Framework URI
     * (zero storage permissions required).
     */
    suspend fun writeGisToUri(
        context: Context,
        destinationUri: Uri,
        photos: List<GpsPhotoEntity>,
        format: GisExportFormat,
        documentTitle: String,
        includeTrack: Boolean,
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val summary = analyzePhotos(photos)
            require(summary.geoTaggedPhotos.isNotEmpty()) {
                "No photos with GPS coordinates to export"
            }
            val xml = generateContent(
                photos = summary.geoTaggedPhotos,
                format = format,
                documentTitle = documentTitle,
                includeTrack = includeTrack,
            )
            context.contentResolver.openOutputStream(destinationUri, "wt")?.use { out ->
                OutputStreamWriter(out, StandardCharsets.UTF_8).use { writer ->
                    writer.write(xml)
                    writer.flush()
                }
            } ?: error("Unable to open destination file for writing")
            summary.geoTaggedPhotos.size
        }
    }

    /**
     * Writes the generated KML/GPX file to app cache and opens the Android ShareSheet
     * so the user can import directly into Google Earth, QGIS, ArcGIS, Gaia GPS, Drive, or Email.
     */
    suspend fun launchShareSheet(
        context: Context,
        photos: List<GpsPhotoEntity>,
        format: GisExportFormat,
        documentTitle: String,
        fileName: String,
        includeTrack: Boolean,
    ): Result<Int> {
        val prepared = withContext(Dispatchers.IO) {
            runCatching {
                val summary = analyzePhotos(photos)
                require(summary.geoTaggedPhotos.isNotEmpty()) {
                    "No photos with GPS coordinates to export"
                }
                val xml = generateContent(
                    photos = summary.geoTaggedPhotos,
                    format = format,
                    documentTitle = documentTitle,
                    includeTrack = includeTrack,
                )
                val exportDir = PhotoShareExportHelper.prepareExportCacheDir(context)
                val safeName = buildDefaultFileName(
                    baseName = fileName.removeSuffix(".${format.extension}"),
                    format = format,
                )
                val outFile = File(exportDir, safeName)
                outFile.writeText(xml, StandardCharsets.UTF_8)
                val authority = "${context.packageName}.fileprovider"
                val contentUri = FileProvider.getUriForFile(context, authority, outFile)
                Triple(contentUri, safeName, summary.geoTaggedPhotos.size)
            }
        }

        val (contentUri, safeName, exportedCount) = prepared.getOrElse { return Result.failure(it) }
        return withContext(Dispatchers.Main.immediate) {
            runCatching {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = format.mimeType
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    putExtra(Intent.EXTRA_SUBJECT, "$CREATOR_NAME ${format.displayLabel} Export ($exportedCount pts)")
                    putExtra(Intent.EXTRA_TITLE, safeName)
                    clipData = ClipData.newRawUri(safeName, contentUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(
                    shareIntent,
                    "Export ${format.displayLabel} to GIS App",
                ).apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    if (context !is Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                context.startActivity(chooser)
                exportedCount
            }
        }
    }

    fun formatDistance(meters: Double): String = when {
        meters >= 1000.0 -> String.format(Locale.US, "%.2f km", meters / 1000.0)
        meters >= 1.0 -> String.format(Locale.US, "%.0f m", meters)
        else -> "0 m"
    }

    fun escapeXml(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length + 12)
        for (ch in raw) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun hasValidCoordinates(photo: GpsPhotoEntity): Boolean {
        val lat = photo.latitude ?: return false
        val lon = photo.longitude ?: return false
        return lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0
    }

    private fun appendKmlData(sb: StringBuilder, name: String, value: String) {
        sb.append("          <Data name=\"").append(escapeXml(name)).append("\"><value>")
            .append(escapeXml(value)).append("</value></Data>\n")
    }

    private fun buildWaypointName(photo: GpsPhotoEntity, index: Int): String {
        val label = photo.addressLine
            .ifBlank { photo.city }
            .ifBlank { photo.localityLine }
            .ifBlank { photo.displayName.removeSuffix(".jpg") }
        return if (label.isNotBlank()) label else "Waypoint $index"
    }

    private fun buildWaypointDescription(photo: GpsPhotoEntity, plusCode: String): String {
        val fullAddress = listOf(photo.addressLine, photo.localityLine)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        return buildList {
            add("File: ${photo.displayName}")
            add("Captured (UTC): ${formatIsoUtc(photo.capturedAtMillis)}")
            add("Coordinates: ${formatCoord(photo.latitude!!)}, ${formatCoord(photo.longitude!!)}")
            if (plusCode.isNotBlank()) add("Plus Code: $plusCode")
            if (fullAddress.isNotBlank()) add("Location: $fullAddress")
            photo.altitudeMeters?.let { add("Elevation: ${formatDecimal(it)} m") }
            add("Heading: ${GeoFormatters.formatCompass(photo.headingDegrees)}")
            photo.accuracyMeters?.let { add("GPS Accuracy: ±${formatDecimal(it.toDouble())} m") }
            if (photo.note.isNotBlank()) add("Field Note: ${photo.note}")
        }.joinToString("\n")
    }

    private fun buildDocumentDescription(summary: GisExportSummary, includesTrack: Boolean): String {
        val pts = summary.geoTaggedPhotos.size
        val base = "Exported from $CREATOR_NAME • $pts geo-tagged ${if (pts == 1) "photo" else "photos"}"
        return if (includesTrack) {
            "$base • Track length ${formatDistance(summary.trackDistanceMeters)}"
        } else {
            base
        }
    }

    private fun formatCoord(value: Double): String = String.format(Locale.US, "%.6f", value)

    private fun formatDecimal(value: Double): String = String.format(Locale.US, "%.2f", value)

    private fun haversineMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
    ): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2.0) * sin(dLat / 2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2.0) * sin(dLon / 2.0)
        val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return r * c
    }
}
