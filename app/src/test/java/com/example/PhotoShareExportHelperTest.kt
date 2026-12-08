package com.example

import com.example.data.GpsPhotoEntity
import com.example.service.PhotoShareExportHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoShareExportHelperTest {

    private fun samplePhoto(
        id: Long = 1L,
        displayName: String = "GPSGeoshot_20261207_100000.jpg",
        lat: Double? = 12.971599,
        lng: Double? = 77.594563,
        address: String = "MG Road",
        locality: String = "Bengaluru, Karnataka",
        city: String = "Bengaluru",
        surveyNumber: String = "142/2B",
        note: String = "North corner boundary",
    ) = GpsPhotoEntity(
        id = id,
        mediaUri = "content://media/external/images/media/$id",
        displayName = displayName,
        latitude = lat,
        longitude = lng,
        altitudeMeters = 918.4,
        accuracyMeters = 4.2f,
        headingDegrees = 180f,
        addressLine = address,
        localityLine = locality,
        city = city,
        region = "Karnataka",
        surveyNumber = surveyNumber,
        note = note,
        stampStyle = "FIELD_CARD",
        capturedAtMillis = 1733565600000L,
    )

    @Test
    fun `buildShareTitle includes brand and address`() {
        val title = PhotoShareExportHelper.buildShareTitle(samplePhoto())
        assertEquals("GPS Geoshot • MG Road, Bengaluru, Karnataka", title)
    }

    @Test
    fun `buildShareCaption includes coordinates, map link, survey, and note`() {
        val caption = PhotoShareExportHelper.buildShareCaption(samplePhoto())
        assertTrue(caption.contains("GPS Geoshot"))
        assertTrue(caption.contains("Survey No: 142/2B"))
        assertTrue(caption.contains("12.971599, 77.594563"))
        assertTrue(caption.contains("https://maps.google.com/?q=12.971599,77.594563"))
        assertTrue(caption.contains("MG Road, Bengaluru, Karnataka"))
        assertTrue(caption.contains("Note: North corner boundary"))
    }

    @Test
    fun `buildBatchShareCaption summarizes multiple photos and distinct locations`() {
        val photos = listOf(
            samplePhoto(id = 1L, city = "Bengaluru"),
            samplePhoto(id = 2L, city = "Mysuru", lat = null, lng = null),
        )
        val caption = PhotoShareExportHelper.buildBatchShareCaption(photos)
        assertTrue(caption.contains("GPS Geoshot"))
        assertTrue(caption.contains("2 geo-tagged photos (1 with GPS)"))
        assertTrue(caption.contains("Bengaluru"))
        assertTrue(caption.contains("Mysuru"))
    }

    @Test
    fun `buildExportFileName appends export suffix cleanly`() {
        val name = PhotoShareExportHelper.buildExportFileName(samplePhoto(displayName = "GPSGeoshot_test.jpg"))
        assertEquals("GPSGeoshot_test_export.jpg", name)

        val fallback = PhotoShareExportHelper.buildExportFileName(samplePhoto(displayName = ""))
        assertTrue(fallback.startsWith("GPSGeoshot_"))
        assertTrue(fallback.endsWith("_export.jpg"))
    }
}
