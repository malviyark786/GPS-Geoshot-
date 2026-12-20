package com.example

import com.example.data.GalleryDateEngine
import com.example.data.GallerySortOrder
import com.example.data.GpsPhotoEntity
import com.example.service.StampImageProcessor
import com.example.ui.screens.groupPhotosByDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class GalleryGroupingTest {

    private fun photoAt(id: Long, millis: Long) = GpsPhotoEntity(
        id = id,
        mediaUri = "content://media/external/images/media/$id",
        displayName = "IMG_$id.jpg",
        latitude = 12.97,
        longitude = 77.59,
        altitudeMeters = 900.0,
        accuracyMeters = 5f,
        headingDegrees = 0f,
        addressLine = "Main Road",
        localityLine = "Bengaluru",
        surveyNumber = "",
        note = "",
        stampStyle = "FIELD_CARD",
        capturedAtMillis = millis,
    )

    @Test
    fun groupPhotosByDate_separatesTodayYesterdayAndOlder() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 25, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayMorning = (nowCal.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 9) }.timeInMillis
        val yesterdayTime = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }.timeInMillis
        val olderTime = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -5) }.timeInMillis

        val groups = groupPhotosByDate(
            photos = listOf(
                photoAt(1, nowCal.timeInMillis),
                photoAt(2, todayMorning),
                photoAt(3, yesterdayTime),
                photoAt(4, olderTime),
            ),
            nowMillis = nowCal.timeInMillis,
        )

        assertEquals(3, groups.size)
        assertEquals("Today", groups[0].dateLabel)
        assertEquals("2026-11-25", groups[0].dateKey)
        assertEquals(2, groups[0].photos.size)
        assertEquals("Yesterday", groups[1].dateLabel)
        assertEquals("2026-11-24", groups[1].dateKey)
        assertEquals(1, groups[1].photos.size)
        assertEquals("2026-11-20", groups[2].dateKey)
        assertEquals(1, groups[2].photos.size)
    }

    @Test
    fun filterAndSortPhotos_filtersByExactDateAndRespectsSortOrder() {
        val tz = TimeZone.getTimeZone("UTC")
        val day1Morning = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 10, 8, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val day1Evening = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 10, 18, 15, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val day2Noon = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 11, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val photos = listOf(photoAt(1, day1Morning), photoAt(2, day1Evening), photoAt(3, day2Noon))

        val dec10Only = GalleryDateEngine.filterAndSortPhotos(
            photos = photos,
            selectedDateKey = "2026-12-10",
            sortOrder = GallerySortOrder.NEWEST_FIRST,
            timeZone = tz,
        )
        assertEquals(listOf(2L, 1L), dec10Only.map { it.id })

        val oldestFirstAll = GalleryDateEngine.filterAndSortPhotos(
            photos = photos,
            selectedDateKey = null,
            sortOrder = GallerySortOrder.OLDEST_FIRST,
            timeZone = tz,
        )
        assertEquals(listOf(1L, 2L, 3L), oldestFirstAll.map { it.id })
    }

    @Test
    fun datePickerUtcMillis_roundTripsWithoutTimezoneShift() {
        val utcMillis = GalleryDateEngine.dateKeyToUtcPickerMillis("2026-12-11")
        assertNotNull(utcMillis)
        assertEquals("2026-12-11", GalleryDateEngine.utcPickerMillisToDateKey(utcMillis!!))
    }

    @Test
    fun formatDateFolderName_usesIsoDatePattern() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 11, 10, 20, 30)
            set(Calendar.MILLISECOND, 0)
        }
        assertEquals("2026-12-11", StampImageProcessor.formatDateFolderName(cal.timeInMillis))
    }
}
