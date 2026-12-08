package com.example

import com.example.data.GpsPhotoEntity
import com.example.ui.screens.groupPhotosByDate
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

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
        surveyNumber = "142/2B",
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
        assertEquals(2, groups[0].photos.size)
        assertEquals("Yesterday", groups[1].dateLabel)
        assertEquals(1, groups[1].photos.size)
        assertEquals(1, groups[2].photos.size)
    }
}
