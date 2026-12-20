package com.example.service

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.FormattedStampOverlay
import com.example.data.GeoFormatters
import com.example.data.GpsTelemetry
import com.example.data.StampConfig
import com.example.data.StampOverlayFormatter
import com.example.data.StampStyle
import com.example.data.buildOverlappedLocationLines
import com.example.data.buildRevenueSummaryLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class SavedStampedPhoto(
    val uri: String,
    val displayName: String,
    val telemetry: GpsTelemetry,
)

class StampImageProcessor(private val context: Context) {

    private val monoTypeface: Typeface by lazy {
        ResourcesCompat.getFont(context, R.font.jetbrains_mono) ?: Typeface.MONOSPACE
    }
    private val monoBoldTypeface: Typeface by lazy {
        Typeface.create(monoTypeface, Typeface.BOLD)
    }
    private val displayTypeface: Typeface by lazy {
        ResourcesCompat.getFont(context, R.font.space_grotesk) ?: Typeface.SANS_SERIF
    }
    private val displayBoldTypeface: Typeface by lazy {
        Typeface.create(displayTypeface, Typeface.BOLD)
    }
    private val bodyTypeface: Typeface by lazy {
        ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) ?: Typeface.SANS_SERIF
    }
    private val bodyBoldTypeface: Typeface by lazy {
        Typeface.create(bodyTypeface, Typeface.BOLD)
    }

    /**
     * Pre-loads custom stamp fonts and bold variants off the main thread so the very first photo capture has zero font I/O lag.
     */
    fun warmUpFonts() {
        monoTypeface
        monoBoldTypeface
        displayTypeface
        displayBoldTypeface
        bodyTypeface
        bodyBoldTypeface
    }

    suspend fun stampAndSaveCapturedJpeg(
        jpegBytes: ByteArray,
        rotationDegrees: Int,
        mirrorHorizontal: Boolean,
        telemetry: GpsTelemetry,
        config: StampConfig,
        digitalZoomRatio: Float = 1f,
    ): SavedStampedPhoto {
        val sourceExif = extractCameraExif(jpegBytes)
        val stamped = withContext(Dispatchers.Default) {
            val bitmap = decodeOrientedMutableBitmap(
                bytes = jpegBytes,
                rotationDegrees = rotationDegrees,
                mirrorHorizontal = mirrorHorizontal,
                maxDimension = DEFAULT_MAX_DIMENSION,
                digitalZoomRatio = digitalZoomRatio,
            ) ?: error("Unable to decode captured image")
            drawStampOnBitmap(bitmap, telemetry, config)
            bitmap
        }

        return try {
            withContext(Dispatchers.IO) {
                persistBitmapToGallery(stamped, telemetry, config, sourceExif)
            }
        } finally {
            if (!stamped.isRecycled) stamped.recycle()
        }
    }

    suspend fun stampAndSaveImportedUri(
        sourceUri: Uri,
        fallbackTelemetry: GpsTelemetry,
        config: StampConfig,
        reverseGeocode: suspend (Double, Double) -> Pair<String, String>,
    ): SavedStampedPhoto = withContext(Dispatchers.IO) {
        val exifData = extractExifMetadata(sourceUri)
        val resolvedTelemetry = if (exifData.latitude != null && exifData.longitude != null) {
            val (street, locality) = reverseGeocode(exifData.latitude, exifData.longitude)
            GpsTelemetry(
                latitude = exifData.latitude,
                longitude = exifData.longitude,
                altitudeMeters = exifData.altitudeMeters ?: fallbackTelemetry.altitudeMeters,
                accuracyMeters = null,
                headingDegrees = fallbackTelemetry.headingDegrees,
                hasCompassSensor = false,
                addressLine = street,
                localityLine = locality,
                plusCode = GeoFormatters.encodePlusCode(exifData.latitude, exifData.longitude),
                timestampMillis = System.currentTimeMillis(),
            )
        } else {
            fallbackTelemetry.copy(
                plusCode = fallbackTelemetry.plusCode.ifBlank {
                    GeoFormatters.encodePlusCode(fallbackTelemetry.latitude, fallbackTelemetry.longitude)
                },
                timestampMillis = System.currentTimeMillis(),
            )
        }

        val stamped = withContext(Dispatchers.Default) {
            val bitmap = decodeOrientedMutableBitmapFromUri(
                sourceUri = sourceUri,
                rotationDegrees = exifData.rotationDegrees,
                maxDimension = DEFAULT_MAX_DIMENSION,
            ) ?: error("Unable to decode selected image")
            drawStampOnBitmap(bitmap, resolvedTelemetry, config)
            bitmap
        }

        try {
            persistBitmapToGallery(stamped, resolvedTelemetry, config, exifData.cameraExif)
        } finally {
            if (!stamped.isRecycled) stamped.recycle()
        }
    }

    private data class ImportedExif(
        val rotationDegrees: Int,
        val latitude: Double?,
        val longitude: Double?,
        val altitudeMeters: Double?,
        val cameraExif: CameraExifSnapshot = CameraExifSnapshot(),
    )

    private fun extractExifMetadata(uri: Uri): ImportedExif {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val rotation = when (
                    exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
                val latLong = FloatArray(2)
                @Suppress("DEPRECATION")
                val hasLatLong = exif.getLatLong(latLong)
                val altRaw = exif.getAltitude(Double.NaN)
                ImportedExif(
                    rotationDegrees = rotation,
                    latitude = if (hasLatLong) latLong[0].toDouble() else null,
                    longitude = if (hasLatLong) latLong[1].toDouble() else null,
                    altitudeMeters = altRaw.takeIf { !it.isNaN() },
                    cameraExif = CameraExifSnapshot(
                        model = exif.getAttribute(ExifInterface.TAG_MODEL),
                        make = exif.getAttribute(ExifInterface.TAG_MAKE),
                        fNumber = exif.getAttribute(ExifInterface.TAG_F_NUMBER),
                        exposureTime = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME),
                        iso = exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS),
                        focalLength = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH),
                        whiteBalance = exif.getAttribute(ExifInterface.TAG_WHITE_BALANCE),
                        flash = exif.getAttribute(ExifInterface.TAG_FLASH),
                    ),
                )
            }
        }.getOrNull() ?: ImportedExif(0, null, null, null)
    }

    private data class CameraExifSnapshot(
        val model: String? = null,
        val make: String? = null,
        val fNumber: String? = null,
        val exposureTime: String? = null,
        val iso: String? = null,
        val focalLength: String? = null,
        val whiteBalance: String? = null,
        val flash: String? = null,
    )

    private fun extractCameraExif(bytes: ByteArray): CameraExifSnapshot {
        return runCatching {
            ByteArrayInputStream(bytes).use { stream ->
                val exif = ExifInterface(stream)
                CameraExifSnapshot(
                    model = exif.getAttribute(ExifInterface.TAG_MODEL),
                    make = exif.getAttribute(ExifInterface.TAG_MAKE),
                    fNumber = exif.getAttribute(ExifInterface.TAG_F_NUMBER),
                    exposureTime = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME),
                    iso = exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS),
                    focalLength = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH),
                    whiteBalance = exif.getAttribute(ExifInterface.TAG_WHITE_BALANCE),
                    flash = exif.getAttribute(ExifInterface.TAG_FLASH),
                )
            }
        }.getOrNull() ?: CameraExifSnapshot()
    }

    private fun decodeOrientedMutableBitmapFromUri(
        sourceUri: Uri,
        rotationDegrees: Int,
        maxDimension: Int = DEFAULT_MAX_DIMENSION,
    ): Bitmap? {
        return try {
            decodeOrientedMutableBitmapFromUriInternal(sourceUri, rotationDegrees, maxDimension)
        } catch (_: OutOfMemoryError) {
            System.gc()
            decodeOrientedMutableBitmapFromUriInternal(sourceUri, rotationDegrees, 1600)
        }
    }

    private fun decodeOrientedMutableBitmapFromUriInternal(
        sourceUri: Uri,
        rotationDegrees: Int,
        maxDimension: Int,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(sourceUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: return null
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sampleSize = 1
        val largest = max(rawW, rawH)
        while ((largest / (sampleSize * 2)) >= maxDimension) {
            sampleSize *= 2
        }

        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        val needsScale = (largest / sampleSize) > maxDimension
        val needsTransform = normalizedRot != 0 || needsScale

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = !needsTransform
        }
        val decoded = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        if (!needsTransform) {
            return if (decoded.isMutable) {
                decoded
            } else {
                val mutable = decoded.copy(Bitmap.Config.ARGB_8888, true)
                decoded.recycle()
                mutable
            }
        }

        return transformDecodedBitmap(
            decoded = decoded,
            normalizedRot = normalizedRot,
            mirrorHorizontal = false,
            maxDimension = maxDimension,
            clampedDigitalZoom = 1f,
        )
    }

    private fun decodeOrientedMutableBitmap(
        bytes: ByteArray,
        rotationDegrees: Int,
        mirrorHorizontal: Boolean,
        maxDimension: Int = DEFAULT_MAX_DIMENSION,
        digitalZoomRatio: Float = 1f,
    ): Bitmap? {
        return try {
            decodeOrientedMutableBitmapInternal(
                bytes = bytes,
                rotationDegrees = rotationDegrees,
                mirrorHorizontal = mirrorHorizontal,
                maxDimension = maxDimension,
                digitalZoomRatio = digitalZoomRatio,
            )
        } catch (_: OutOfMemoryError) {
            System.gc()
            decodeOrientedMutableBitmapInternal(
                bytes = bytes,
                rotationDegrees = rotationDegrees,
                mirrorHorizontal = mirrorHorizontal,
                maxDimension = 1600,
                digitalZoomRatio = digitalZoomRatio,
            )
        }
    }

    private fun decodeOrientedMutableBitmapInternal(
        bytes: ByteArray,
        rotationDegrees: Int,
        mirrorHorizontal: Boolean,
        maxDimension: Int,
        digitalZoomRatio: Float = 1f,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        // Pick largest power-of-2 subsampling that keeps decoded image >= maxDimension for crisp quality & fast decode
        var sampleSize = 1
        val largest = max(rawW, rawH)
        while ((largest / (sampleSize * 2)) >= maxDimension) {
            sampleSize *= 2
        }

        val clampedDigitalZoom = if (digitalZoomRatio.isFinite()) {
            digitalZoomRatio.coerceIn(1f, 8f)
        } else {
            1f
        }
        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        val decodedMaxAfterSample = largest / sampleSize
        val needsScale = decodedMaxAfterSample > maxDimension
        val needsZoom = clampedDigitalZoom > 1.01f
        val needsTransform = normalizedRot != 0 || mirrorHorizontal || needsScale || needsZoom

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = !needsTransform
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
        if (!needsTransform) {
            return if (decoded.isMutable) {
                decoded
            } else {
                val mutable = decoded.copy(Bitmap.Config.ARGB_8888, true)
                decoded.recycle()
                mutable
            }
        }

        return transformDecodedBitmap(
            decoded = decoded,
            normalizedRot = normalizedRot,
            mirrorHorizontal = mirrorHorizontal,
            maxDimension = maxDimension,
            clampedDigitalZoom = clampedDigitalZoom,
        )
    }

    private fun transformDecodedBitmap(
        decoded: Bitmap,
        normalizedRot: Int,
        mirrorHorizontal: Boolean,
        maxDimension: Int,
        clampedDigitalZoom: Float,
    ): Bitmap {
        val decodedLargest = max(decoded.width, decoded.height)
        val scaleFactor = if (decodedLargest > maxDimension) {
            maxDimension.toFloat() / decodedLargest.toFloat()
        } else {
            1f
        }
        val swapDims = normalizedRot == 90 || normalizedRot == 270
        val baseW = if (swapDims) decoded.height else decoded.width
        val baseH = if (swapDims) decoded.width else decoded.height
        val targetW = max(1, (baseW * scaleFactor).roundToInt())
        val targetH = max(1, (baseH * scaleFactor).roundToInt())

        val totalScale = scaleFactor * clampedDigitalZoom
        val output = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val matrix = Matrix().apply {
            postTranslate(-decoded.width / 2f, -decoded.height / 2f)
            if (normalizedRot != 0) postRotate(normalizedRot.toFloat())
            if (mirrorHorizontal) postScale(-1f, 1f)
            if (totalScale != 1f) postScale(totalScale, totalScale)
            postTranslate(targetW / 2f, targetH / 2f)
        }
        // Enable bilinear filtering when scaling or zooming; exact 90/180/270 copies stay ultra-fast
        val drawPaint = if (totalScale != 1f) Paint(Paint.FILTER_BITMAP_FLAG) else null
        Canvas(output).drawBitmap(decoded, matrix, drawPaint)
        decoded.recycle()
        return output
    }

    private fun drawStampOnBitmap(
        bitmap: Bitmap,
        telemetry: GpsTelemetry,
        config: StampConfig,
    ) {
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val scale = min(w, h) / 1080f

        when (config.style) {
            StampStyle.FIELD_CARD -> drawFieldCard(canvas, w, h, scale, telemetry, config)
            StampStyle.SURVEY_STRIP -> drawSurveyStrip(canvas, w, h, scale, telemetry, config)
            StampStyle.MINIMAL_HUD -> drawMinimalHud(canvas, w, h, scale, telemetry, config)
            StampStyle.EXPEDITION_BADGE -> drawExpeditionBadge(canvas, w, h, scale, telemetry, config)
        }
    }

    private fun drawSemiTransparentOverlayRect(
        canvas: Canvas,
        w: Float,
        h: Float,
        rectTop: Float,
        alpha: Int = 152,
    ) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(alpha.coerceIn(0, 255), 0, 0, 0)
            style = Paint.Style.FILL
        }
        canvas.drawRect(0f, max(0f, rectTop), w, h, bgPaint)
    }

    private fun drawFieldCard(
        canvas: Canvas,
        w: Float,
        h: Float,
        s: Float,
        telemetry: GpsTelemetry,
        config: StampConfig,
    ) {
        val padX = 32f * s
        val topPad = 24f * s
        val bottomPad = 24f * s
        val lines = buildStampLines(telemetry, config)
        val headerSize = 27f * s
        val coordSize = 33f * s
        val bodySize = 24f * s
        val metaSize = 22f * s
        val lineGap = 11f * s

        var contentHeight = headerSize + lineGap
        if (config.showTimestamp && lines.timestampText.isNotBlank()) contentHeight += metaSize + lineGap
        if (config.showCoordinates) contentHeight += coordSize + lineGap
        if (lines.revenueText.isNotBlank()) contentHeight += metaSize + lineGap
        if (config.showAddress && lines.addressLine1.isNotBlank()) contentHeight += bodySize + lineGap
        if (config.showAddress && lines.addressLine2.isNotBlank()) contentHeight += metaSize + lineGap
        if (lines.metricsLine.isNotBlank()) contentHeight += metaSize

        val compassDiameter = if (config.showCompass) 108f * s else 0f
        val blockHeight = max(contentHeight, compassDiameter)
        val blockTop = h - bottomPad - blockHeight
        val blockBottom = h - bottomPad
        drawSemiTransparentOverlayRect(canvas, w, h, rectTop = blockTop - topPad, alpha = 160)

        // Slim vertical amber accent rail directly over photo
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 173, 39)
            setShadowLayer(6f * s, 0f, 2f * s, Color.argb(200, 0, 0, 0))
        }
        val accentRect = RectF(
            padX,
            blockTop + 4f * s,
            padX + 6f * s,
            blockBottom - 2f * s,
        )
        canvas.drawRoundRect(accentRect, 3f * s, 3f * s, accentPaint)

        val textStartX = padX + 22f * s
        val textMaxWidth = w - textStartX - padX - if (config.showCompass) compassDiameter + 22f * s else 0f
        var cursorY = blockTop

        // 1. Minute Logo + App Name Header (plus optional custom tag)
        val brandTitle = if (config.showCustomTag && config.customTag.isNotBlank()) {
            "$BRAND_APP_NAME  •  ${config.customTag.trim().uppercase()}"
        } else {
            BRAND_APP_NAME
        }
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 173, 39)
            textSize = headerSize
            typeface = displayBoldTypeface
            setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
        }
        cursorY += headerSize * 0.85f
        val logoAdvance = drawMinuteBrandLogo(
            canvas = canvas,
            centerX = textStartX + headerSize * 0.42f,
            centerY = cursorY - headerSize * 0.32f,
            radius = headerSize * 0.36f,
            s = s,
        )
        canvas.drawText(
            ellipsize(brandTitle, brandPaint, (textMaxWidth - logoAdvance).coerceAtLeast(40f)),
            textStartX + logoAdvance,
            cursorY,
            brandPaint,
        )
        cursorY += lineGap

        // 2. Date & Time Stamp directly below app name
        if (config.showTimestamp && lines.timestampText.isNotBlank()) {
            val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(246, 249, 252)
                textSize = metaSize
                typeface = monoBoldTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            cursorY += metaSize * 0.85f
            drawTimestampWithIcon(
                canvas = canvas,
                startX = textStartX,
                baselineY = cursorY,
                text = lines.timestampText,
                textPaint = timePaint,
                maxWidth = textMaxWidth,
                s = s,
            )
            cursorY += lineGap
        }

        // 3. Coordinates
        if (config.showCoordinates) {
            val coordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = coordSize
                typeface = monoBoldTypeface
                setShadowLayer(8f * s, 0f, 2f * s, Color.BLACK)
            }
            cursorY += coordSize * 0.85f
            canvas.drawText(ellipsize(lines.coordsText, coordPaint, textMaxWidth), textStartX, cursorY, coordPaint)
            cursorY += lineGap
        }

        // 4. Locality / Plus Code
        if (lines.revenueText.isNotBlank()) {
            val revPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(255, 212, 130)
                textSize = metaSize
                typeface = monoBoldTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            cursorY += metaSize * 0.85f
            canvas.drawText(ellipsize(lines.revenueText, revPaint, textMaxWidth), textStartX, cursorY, revPaint)
            cursorY += lineGap
        }

        // 5. Address lines
        if (config.showAddress && lines.addressLine1.isNotBlank()) {
            val addrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(244, 247, 250)
                textSize = bodySize
                typeface = bodyBoldTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            cursorY += bodySize * 0.85f
            canvas.drawText(ellipsize(lines.addressLine1, addrPaint, textMaxWidth), textStartX, cursorY, addrPaint)
            cursorY += lineGap
        }

        if (config.showAddress && lines.addressLine2.isNotBlank()) {
            val addrSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(220, 230, 238)
                textSize = metaSize
                typeface = bodyTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            cursorY += metaSize * 0.85f
            canvas.drawText(ellipsize(lines.addressLine2, addrSubPaint, textMaxWidth), textStartX, cursorY, addrSubPaint)
            cursorY += lineGap
        }

        // 6. Telemetry metrics
        if (lines.metricsLine.isNotBlank()) {
            val metricPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(45, 212, 191)
                textSize = metaSize
                typeface = monoTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            cursorY += metaSize * 0.85f
            canvas.drawText(ellipsize(lines.metricsLine, metricPaint, textMaxWidth), textStartX, cursorY, metricPaint)
        }

        if (config.showCompass) {
            val cx = w - padX - compassDiameter / 2f
            val cy = (blockTop + blockBottom) / 2f
            drawMiniCompass(canvas, cx, cy, compassDiameter / 2f, telemetry.headingDegrees, s)
        }
    }

    private fun drawSurveyStrip(
        canvas: Canvas,
        w: Float,
        h: Float,
        s: Float,
        telemetry: GpsTelemetry,
        config: StampConfig,
    ) {
        val lines = buildStampLines(telemetry, config)
        val hasTimestamp = config.showTimestamp && lines.timestampText.isNotBlank()
        val hasRev = lines.revenueText.isNotBlank()
        val hasAddr = config.showAddress && lines.addressCombined.isNotBlank()
        val hasMetrics = lines.metricsLine.isNotBlank()

        val contentHeight = (
            34f +
                (if (hasTimestamp) 34f else 0f) +
                (if (config.showCoordinates) 38f else 0f) +
                (if (hasRev) 34f else 0f) +
                (if (hasAddr) 34f else 0f) +
                (if (hasMetrics) 30f else 0f)
            ) * s
        val topPad = 24f * s
        val bottomPad = 24f * s
        val blockTop = h - bottomPad - contentHeight
        drawSemiTransparentOverlayRect(canvas, w, h, rectTop = blockTop - topPad, alpha = 166)

        val padX = 36f * s
        val maxW = w - padX * 2f
        var cursorY = blockTop + 24f * s

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 173, 39)
            textSize = 24f * s
            typeface = displayBoldTypeface
            setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
        }
        val tagPrefix = if (config.showCustomTag && config.customTag.isNotBlank()) {
            "$BRAND_APP_NAME  •  ${config.customTag.trim().uppercase()}"
        } else {
            "$BRAND_APP_NAME  –  Capture. Locate. Verify."
        }
        val logoAdvance = drawMinuteBrandLogo(
            canvas = canvas,
            centerX = padX + 10f * s,
            centerY = cursorY - 8f * s,
            radius = 8.5f * s,
            s = s,
        )
        canvas.drawText(
            ellipsize(tagPrefix, labelPaint, (maxW - logoAdvance).coerceAtLeast(40f)),
            padX + logoAdvance,
            cursorY,
            labelPaint,
        )
        cursorY += 34f * s

        if (hasTimestamp) {
            val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(246, 249, 252)
                textSize = 22f * s
                typeface = monoBoldTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            drawTimestampWithIcon(
                canvas = canvas,
                startX = padX,
                baselineY = cursorY,
                text = lines.timestampText,
                textPaint = timePaint,
                maxWidth = maxW,
                s = s,
            )
            cursorY += 34f * s
        }

        if (config.showCoordinates) {
            val coordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 31f * s
                typeface = monoBoldTypeface
                setShadowLayer(8f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.coordsText, coordPaint, maxW), padX, cursorY, coordPaint)
            cursorY += 38f * s
        }

        if (hasRev) {
            val revPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(255, 212, 130)
                textSize = 23f * s
                typeface = monoBoldTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.revenueText, revPaint, maxW), padX, cursorY, revPaint)
            cursorY += 34f * s
        }

        if (hasAddr) {
            val addrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(238, 244, 248)
                textSize = 23f * s
                typeface = bodyTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.addressCombined, addrPaint, maxW), padX, cursorY, addrPaint)
            cursorY += 34f * s
        }

        if (hasMetrics) {
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(45, 212, 191)
                textSize = 21f * s
                typeface = monoTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.metricsLine, subPaint, maxW), padX, cursorY, subPaint)
        }
    }

    private fun drawMinimalHud(
        canvas: Canvas,
        w: Float,
        h: Float,
        s: Float,
        telemetry: GpsTelemetry,
        config: StampConfig,
    ) {
        val lines = buildStampLines(telemetry, config)
        val hasTimestamp = config.showTimestamp && lines.timestampText.isNotBlank()
        val hasRev = lines.revenueText.isNotBlank()
        val hasAddr1 = config.showAddress && lines.addressLine1.isNotBlank()
        val hasAddr2 = config.showAddress && lines.addressLine2.isNotBlank()
        val hasMetrics = lines.metricsLine.isNotBlank()

        val contentHeight = (
            34f +
                (if (hasTimestamp) 34f else 0f) +
                (if (config.showCoordinates) 40f else 0f) +
                (if (hasRev) 32f else 0f) +
                (if (hasAddr1) 34f else 0f) +
                (if (hasAddr2) 32f else 0f) +
                (if (hasMetrics) 30f else 0f)
            ) * s

        val topPad = 22f * s
        val bottomPad = 24f * s
        val blockTop = h - bottomPad - contentHeight
        drawSemiTransparentOverlayRect(
            canvas = canvas,
            w = w,
            h = h,
            rectTop = blockTop - topPad,
            alpha = 150,
        )

        val padX = 36f * s
        val maxW = w - padX * 2f
        var cursorY = blockTop + 24f * s

        val brandHeader = if (config.showCustomTag && config.customTag.isNotBlank()) {
            "$BRAND_APP_NAME  •  ${config.customTag.trim().uppercase()}"
        } else {
            BRAND_APP_NAME
        }
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 173, 39)
            textSize = 25f * s
            typeface = displayBoldTypeface
            setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
        }
        val logoAdvance = drawMinuteBrandLogo(
            canvas = canvas,
            centerX = padX + 10.5f * s,
            centerY = cursorY - 8.5f * s,
            radius = 9f * s,
            s = s,
        )
        canvas.drawText(
            ellipsize(brandHeader, brandPaint, (maxW - logoAdvance).coerceAtLeast(40f)),
            padX + logoAdvance,
            cursorY,
            brandPaint,
        )
        cursorY += 34f * s

        if (hasTimestamp) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(246, 249, 252)
                textSize = 22f * s
                typeface = monoBoldTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            drawTimestampWithIcon(
                canvas = canvas,
                startX = padX,
                baselineY = cursorY,
                text = lines.timestampText,
                textPaint = p,
                maxWidth = maxW,
                s = s,
            )
            cursorY += 34f * s
        }

        if (config.showCoordinates) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 33f * s
                typeface = monoBoldTypeface
                setShadowLayer(8f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.coordsText, p, maxW), padX, cursorY, p)
            cursorY += 40f * s
        }

        if (hasRev) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(255, 212, 130)
                textSize = 22f * s
                typeface = monoBoldTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.revenueText, p, maxW), padX, cursorY, p)
            cursorY += 32f * s
        }

        if (hasAddr1) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(246, 248, 250)
                textSize = 24f * s
                typeface = bodyBoldTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.addressLine1, p, maxW), padX, cursorY, p)
            cursorY += 34f * s
        }

        if (hasAddr2) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(222, 232, 240)
                textSize = 22f * s
                typeface = bodyTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.addressLine2, p, maxW), padX, cursorY, p)
            cursorY += 32f * s
        }

        if (hasMetrics) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(45, 212, 191)
                textSize = 21f * s
                typeface = monoTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.metricsLine, p, maxW), padX, cursorY, p)
        }
    }

    private fun drawExpeditionBadge(
        canvas: Canvas,
        w: Float,
        h: Float,
        s: Float,
        telemetry: GpsTelemetry,
        config: StampConfig,
    ) {
        val lines = buildStampLines(telemetry, config)
        val hasTimestamp = config.showTimestamp && lines.timestampText.isNotBlank()
        val hasRev = lines.revenueText.isNotBlank()
        val hasAddr1 = config.showAddress && lines.addressLine1.isNotBlank()
        val hasAddr2 = config.showAddress && lines.addressLine2.isNotBlank()
        val hasMetrics = lines.metricsLine.isNotBlank()

        val contentHeight = (
            34f +
                (if (hasTimestamp) 32f else 0f) +
                (if (config.showCoordinates) 36f else 0f) +
                (if (hasRev) 30f else 0f) +
                (if (hasAddr1) 32f else 0f) +
                (if (hasAddr2) 30f else 0f) +
                (if (hasMetrics) 30f else 0f)
            ) * s
        val topPad = 24f * s
        val bottomPad = 24f * s
        val blockTop = h - bottomPad - contentHeight
        drawSemiTransparentOverlayRect(canvas, w, h, rectTop = blockTop - topPad, alpha = 158)

        val x = 36f * s
        val maxW = w - x * 2f
        var y = blockTop + 24f * s

        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 173, 39)
            textSize = 24f * s
            typeface = displayBoldTypeface
            setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
        }
        val title = if (config.showCustomTag && config.customTag.isNotBlank()) {
            "$BRAND_APP_NAME  •  ${config.customTag.trim().uppercase()}"
        } else {
            BRAND_APP_NAME
        }
        val logoAdvance = drawMinuteBrandLogo(
            canvas = canvas,
            centerX = x + 10f * s,
            centerY = y - 8f * s,
            radius = 8.5f * s,
            s = s,
        )
        canvas.drawText(
            ellipsize(title, pillPaint, (maxW - logoAdvance).coerceAtLeast(40f)),
            x + logoAdvance,
            y,
            pillPaint,
        )
        y += 34f * s

        if (hasTimestamp) {
            val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(246, 249, 252)
                textSize = 21f * s
                typeface = monoBoldTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            drawTimestampWithIcon(
                canvas = canvas,
                startX = x,
                baselineY = y,
                text = lines.timestampText,
                textPaint = timePaint,
                maxWidth = maxW,
                s = s,
            )
            y += 32f * s
        }

        if (config.showCoordinates) {
            val coordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 31f * s
                typeface = monoBoldTypeface
                setShadowLayer(8f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.coordsText, coordPaint, maxW), x, y, coordPaint)
            y += 36f * s
        }

        if (hasRev) {
            val revPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(255, 212, 130)
                textSize = 21f * s
                typeface = monoBoldTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.revenueText, revPaint, maxW), x, y, revPaint)
            y += 30f * s
        }

        if (hasAddr1) {
            val addrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(244, 247, 250)
                textSize = 23f * s
                typeface = bodyBoldTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.addressLine1, addrPaint, maxW), x, y, addrPaint)
            y += 32f * s
        }

        if (hasAddr2) {
            val addr2Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(218, 228, 236)
                textSize = 21f * s
                typeface = bodyTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.addressLine2, addr2Paint, maxW), x, y, addr2Paint)
            y += 30f * s
        }

        if (hasMetrics) {
            val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(45, 212, 191)
                textSize = 20f * s
                typeface = monoTypeface
                setShadowLayer(6f * s, 0f, 2f * s, Color.BLACK)
            }
            canvas.drawText(ellipsize(lines.metricsLine, metaPaint, maxW), x, y, metaPaint)
        }
    }

    private fun drawTimestampWithIcon(
        canvas: Canvas,
        startX: Float,
        baselineY: Float,
        text: String,
        textPaint: Paint,
        maxWidth: Float,
        s: Float,
    ) {
        val radius = textPaint.textSize * 0.38f
        val iconCx = startX + radius
        val iconCy = baselineY - textPaint.textSize * 0.34f
        val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 166, 35)
            style = Paint.Style.STROKE
            strokeWidth = max(1.8f * s, radius * 0.24f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            setShadowLayer(5f * s, 0f, 1.5f * s, Color.BLACK)
        }
        canvas.drawCircle(iconCx, iconCy, radius, clockPaint)
        canvas.drawLine(iconCx, iconCy, iconCx, iconCy - radius * 0.56f, clockPaint)
        canvas.drawLine(iconCx, iconCy, iconCx + radius * 0.48f, iconCy + radius * 0.22f, clockPaint)

        val textOffsetX = radius * 2f + 10f * s
        val availableWidth = max(40f * s, maxWidth - textOffsetX)
        canvas.drawText(
            ellipsize(text, textPaint, availableWidth),
            startX + textOffsetX,
            baselineY,
            textPaint,
        )
    }

    private fun drawMiniCompass(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        headingDeg: Float,
        s: Float,
    ) {
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f * s
            color = Color.argb(140, 236, 234, 228)
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(140, 11, 14, 17)
        }
        canvas.drawCircle(cx, cy, radius, fillPaint)
        canvas.drawCircle(cx, cy, radius, ringPaint)

        val nPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 166, 35)
            textSize = 17f * s
            textAlign = Paint.Align.CENTER
            typeface = displayBoldTypeface
        }
        canvas.drawText("N", cx, cy - radius + 21f * s, nPaint)

        val rad = Math.toRadians((headingDeg - 90f).toDouble())
        val tipX = cx + (cos(rad) * radius * 0.58f).toFloat()
        val tipY = cy + (sin(rad) * radius * 0.58f).toFloat()
        val tailX = cx - (cos(rad) * radius * 0.36f).toFloat()
        val tailY = cy - (sin(rad) * radius * 0.36f).toFloat()
        val perpRad = rad + Math.PI / 2.0
        val wingX = (cos(perpRad) * radius * 0.14f).toFloat()
        val wingY = (sin(perpRad) * radius * 0.14f).toFloat()

        val needlePath = Path().apply {
            moveTo(tipX, tipY)
            lineTo(cx + wingX, cy + wingY)
            lineTo(cx - wingX, cy - wingY)
            close()
        }
        val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 166, 35)
        }
        canvas.drawPath(needlePath, needlePaint)

        val tailPath = Path().apply {
            moveTo(tailX, tailY)
            lineTo(cx + wingX, cy + wingY)
            lineTo(cx - wingX, cy - wingY)
            close()
        }
        val tailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, 236, 234, 228)
        }
        canvas.drawPath(tailPath, tailPaint)
    }

    private fun buildStampLines(telemetry: GpsTelemetry, config: StampConfig): FormattedStampOverlay {
        return StampOverlayFormatter.format(telemetry, config)
    }

    private fun drawMinuteBrandLogo(
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        radius: Float,
        s: Float,
    ): Float {
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 173, 39)
            style = Paint.Style.STROKE
            strokeWidth = 2.1f * s
            strokeCap = Paint.Cap.ROUND
            setShadowLayer(4f * s, 0f, 1.5f * s, Color.BLACK)
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(45, 212, 191)
            style = Paint.Style.FILL
        }
        canvas.drawCircle(centerX, centerY, radius * 0.68f, strokePaint)
        val tickOuter = radius * 1.05f
        val tickInner = radius * 0.68f
        canvas.drawLine(centerX, centerY - tickOuter, centerX, centerY - tickInner, strokePaint)
        canvas.drawLine(centerX, centerY + tickInner, centerX, centerY + tickOuter, strokePaint)
        canvas.drawLine(centerX - tickOuter, centerY, centerX - tickInner, centerY, strokePaint)
        canvas.drawLine(centerX + tickInner, centerY, centerX + tickOuter, centerY, strokePaint)
        canvas.drawCircle(centerX, centerY, radius * 0.24f, dotPaint)
        return radius * 2.55f
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (text.isEmpty() || maxWidth <= 0f || paint.measureText(text) <= maxWidth) return text
        val ellipsisWidth = paint.measureText("…")
        val availableWidth = max(0f, maxWidth - ellipsisWidth)
        val count = paint.breakText(text, true, availableWidth, null)
        return text.substring(0, max(1, count)).trimEnd() + "…"
    }

    private fun persistBitmapToGallery(
        bitmap: Bitmap,
        telemetry: GpsTelemetry,
        config: StampConfig,
        sourceExif: CameraExifSnapshot = CameraExifSnapshot(),
    ): SavedStampedPhoto {
        val stampName = requireNotNull(FILE_STAMP_FORMAT.get())
            .format(Date(telemetry.timestampMillis))
        val displayName = "${BRAND_FILE_PREFIX}_$stampName.jpg"

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Compress & write EXIF once on fast internal app cache, then stream in a single buffered write to MediaStore.
            // This avoids opening a slow read-write FUSE descriptor for ExifInterface on Android 10+ Scoped Storage.
            val tempFile = File.createTempFile("gps_stamp_", ".jpg", context.cacheDir)
            try {
                BufferedOutputStream(FileOutputStream(tempFile), IO_BUFFER_BYTES).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, OUTPUT_JPEG_QUALITY, out)
                    out.flush()
                }
                writeExifToFile(tempFile.absolutePath, telemetry, config, sourceExif)

                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/$BRAND_FILE_PREFIX",
                    )
                    put(MediaStore.Images.Media.DATE_TAKEN, telemetry.timestampMillis)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Failed to create MediaStore entry")

                try {
                    resolver.openOutputStream(uri)?.use { mediaOut ->
                        BufferedOutputStream(mediaOut, IO_BUFFER_BYTES).use { bufferedOut ->
                            BufferedInputStream(FileInputStream(tempFile), IO_BUFFER_BYTES).use { input ->
                                input.copyTo(bufferedOut, IO_BUFFER_BYTES)
                            }
                            bufferedOut.flush()
                        }
                    } ?: error("Failed to write stamped JPEG")

                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (err: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw err
                }

                SavedStampedPhoto(
                    uri = uri.toString(),
                    displayName = displayName,
                    telemetry = telemetry,
                )
            } finally {
                runCatching { tempFile.delete() }
            }
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                BRAND_FILE_PREFIX,
            ).apply { mkdirs() }
            val file = File(dir, displayName)
            BufferedOutputStream(FileOutputStream(file), IO_BUFFER_BYTES).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, OUTPUT_JPEG_QUALITY, out)
                out.flush()
            }
            writeExifToFile(file.absolutePath, telemetry, config, sourceExif)
            SavedStampedPhoto(
                uri = Uri.fromFile(file).toString(),
                displayName = displayName,
                telemetry = telemetry,
            )
        }
    }

    private fun writeExifToFile(
        path: String,
        telemetry: GpsTelemetry,
        config: StampConfig,
        sourceExif: CameraExifSnapshot,
    ) {
        runCatching {
            val exif = ExifInterface(path)
            applyExifAttributes(exif, telemetry, config, sourceExif)
            exif.saveAttributes()
        }
    }

    private fun applyExifAttributes(
        exif: ExifInterface,
        telemetry: GpsTelemetry,
        config: StampConfig,
        sourceExif: CameraExifSnapshot,
    ) {
        val dateStr = GeoFormatters.formatExifDate(telemetry.timestampMillis)
        exif.setAttribute(ExifInterface.TAG_DATETIME, dateStr)
        exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, dateStr)
        exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, dateStr)
        exif.setAttribute(ExifInterface.TAG_GPS_DATESTAMP, GeoFormatters.formatExifGpsDate(telemetry.timestampMillis))
        exif.setAttribute(ExifInterface.TAG_GPS_TIMESTAMP, GeoFormatters.formatExifGpsTime(telemetry.timestampMillis))
        exif.setAttribute(ExifInterface.TAG_MAKE, sourceExif.make?.takeIf { it.isNotBlank() } ?: BRAND_APP_NAME)
        sourceExif.model?.let { exif.setAttribute(ExifInterface.TAG_MODEL, it) }
        sourceExif.fNumber?.let { exif.setAttribute(ExifInterface.TAG_F_NUMBER, it) }
        sourceExif.exposureTime?.let { exif.setAttribute(ExifInterface.TAG_EXPOSURE_TIME, it) }
        sourceExif.iso?.let { exif.setAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS, it) }
        sourceExif.focalLength?.let { exif.setAttribute(ExifInterface.TAG_FOCAL_LENGTH, it) }
        sourceExif.whiteBalance?.let { exif.setAttribute(ExifInterface.TAG_WHITE_BALANCE, it) }
        sourceExif.flash?.let { exif.setAttribute(ExifInterface.TAG_FLASH, it) }

        val revenueLine = buildRevenueSummaryLine(telemetry, config)
        val (addr1, addr2) = buildOverlappedLocationLines(telemetry, config)
        val desc = buildList {
            add(BRAND_APP_NAME)
            if (config.showTimestamp) {
                add(GeoFormatters.formatTimestamp(telemetry.timestampMillis, config.timestampFormat))
            }
            if (revenueLine.isNotEmpty()) add(revenueLine)
            if (config.showCustomTag && config.customTag.isNotBlank()) add(config.customTag)
            if (addr1.isNotBlank()) add(addr1)
            if (addr2.isNotBlank()) add(addr2)
        }.joinToString(" | ")
        if (desc.isNotBlank()) {
            exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, desc)
        }

        val lat = telemetry.latitude
        val lng = telemetry.longitude
        if (lat != null && lng != null) {
            exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, GeoFormatters.toExifRationalDms(lat))
            exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, if (lat >= 0) "N" else "S")
            exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, GeoFormatters.toExifRationalDms(lng))
            exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, if (lng >= 0) "E" else "W")
        }

        val alt = telemetry.altitudeMeters
        if (alt != null) {
            val altMm = (kotlin.math.abs(alt) * 100.0).toInt()
            exif.setAttribute(ExifInterface.TAG_GPS_ALTITUDE, "$altMm/100")
            exif.setAttribute(ExifInterface.TAG_GPS_ALTITUDE_REF, if (alt >= 0) "0" else "1")
        }

        if (config.showCompass) {
            exif.setAttribute(
                ExifInterface.TAG_GPS_IMG_DIRECTION,
                GeoFormatters.formatExifCompassBearing(telemetry.headingDegrees),
            )
            exif.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION_REF, "T")
        }
    }

    companion object {
        private const val BRAND_APP_NAME = "GPS GeoShot"
        private const val BRAND_FILE_PREFIX = "GPSGeoShot"
        private const val DEFAULT_MAX_DIMENSION = 2048
        private const val OUTPUT_JPEG_QUALITY = 88
        private const val IO_BUFFER_BYTES = 64 * 1024

        private val FILE_STAMP_FORMAT = object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat =
                SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
        }
        private val DATE_FOLDER_FORMAT = object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat =
                SimpleDateFormat("yyyy-MM-dd", Locale.US)
        }

        fun formatDateFolderName(timestampMillis: Long): String =
            requireNotNull(DATE_FOLDER_FORMAT.get()).format(Date(timestampMillis))
    }
}
