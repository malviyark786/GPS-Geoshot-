package com.example.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class GallerySortOrder(val label: String) {
    NEWEST_FIRST("Newest"),
    OLDEST_FIRST("Oldest"),
}

data class DateFolderSummary(
    val dateKey: String,
    val displayLabel: String,
    val shortChipLabel: String,
    val photoCount: Int,
)

data class PhotoDateGroup(
    val dateKey: String,
    val dateLabel: String,
    val photos: List<GpsPhotoEntity>,
)

/**
 * Pure date-wise photo organization and filtering engine for GPS GeoShot Gallery.
 * Groups photos by local calendar date (`yyyy-MM-dd`) and converts cleanly to/from
 * Material 3 DatePicker UTC midnight timestamps without timezone off-by-one shifts.
 *
 * Uses per-batch reusable formatters and Date buffers to avoid O(N) SimpleDateFormat
 * allocations when grouping large photo libraries.
 */
object GalleryDateEngine {

    private val UTC_ZONE: TimeZone = TimeZone.getTimeZone("UTC")

    private val utcKeyFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = UTC_ZONE
                isLenient = false
            }
    }

    private fun newKeyFormatter(timeZone: TimeZone): SimpleDateFormat =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            this.timeZone = timeZone
        }

    fun toDateKey(
        millis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String = newKeyFormatter(timeZone).format(Date(millis))

    /**
     * Material 3 DatePicker returns timestamps at UTC midnight (00:00:00 UTC) for the picked date.
     * Formatting in UTC extracts the exact calendar day chosen by the user regardless of device offset.
     */
    fun utcPickerMillisToDateKey(utcMillis: Long): String =
        requireNotNull(utcKeyFormatter.get()).format(Date(utcMillis))

    fun dateKeyToUtcPickerMillis(dateKey: String): Long? =
        runCatching { requireNotNull(utcKeyFormatter.get()).parse(dateKey)?.time }.getOrNull()

    fun formatDateKeyDisplay(
        dateKey: String,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val keyFmt = newKeyFormatter(timeZone)
        val (todayKey, yesterdayKey) = resolveTodayAndYesterdayKeys(nowMillis, timeZone, keyFmt)
        val displayFmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).apply {
            this.timeZone = UTC_ZONE
        }
        return formatDateKeyDisplayInternal(dateKey, todayKey, yesterdayKey, displayFmt)
    }

    fun formatDateKeyShortChip(
        dateKey: String,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val keyFmt = newKeyFormatter(timeZone)
        val (todayKey, yesterdayKey) = resolveTodayAndYesterdayKeys(nowMillis, timeZone, keyFmt)
        val nowYear = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }.get(Calendar.YEAR)
        val sameYearFmt = SimpleDateFormat("dd MMM", Locale.getDefault()).apply {
            this.timeZone = UTC_ZONE
        }
        val otherYearFmt = SimpleDateFormat("dd MMM yy", Locale.getDefault()).apply {
            this.timeZone = UTC_ZONE
        }
        return formatDateKeyShortChipInternal(dateKey, todayKey, yesterdayKey, nowYear, sameYearFmt, otherYearFmt)
    }

    fun extractDateFolders(
        photos: List<GpsPhotoEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        sortOrder: GallerySortOrder = GallerySortOrder.NEWEST_FIRST,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): List<DateFolderSummary> {
        if (photos.isEmpty()) return emptyList()
        val keyFmt = newKeyFormatter(timeZone)
        val reusableDate = Date()
        val countsByDate = HashMap<String, Int>()
        for (photo in photos) {
            reusableDate.time = photo.capturedAtMillis
            val key = keyFmt.format(reusableDate)
            countsByDate[key] = (countsByDate[key] ?: 0) + 1
        }
        val sortedKeys = when (sortOrder) {
            GallerySortOrder.NEWEST_FIRST -> countsByDate.keys.sortedDescending()
            GallerySortOrder.OLDEST_FIRST -> countsByDate.keys.sorted()
        }
        val (todayKey, yesterdayKey) = resolveTodayAndYesterdayKeys(nowMillis, timeZone, keyFmt)
        val nowYear = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }.get(Calendar.YEAR)
        val displayFmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).apply {
            this.timeZone = UTC_ZONE
        }
        val sameYearFmt = SimpleDateFormat("dd MMM", Locale.getDefault()).apply {
            this.timeZone = UTC_ZONE
        }
        val otherYearFmt = SimpleDateFormat("dd MMM yy", Locale.getDefault()).apply {
            this.timeZone = UTC_ZONE
        }
        return sortedKeys.map { key ->
            DateFolderSummary(
                dateKey = key,
                displayLabel = formatDateKeyDisplayInternal(key, todayKey, yesterdayKey, displayFmt),
                shortChipLabel = formatDateKeyShortChipInternal(
                    key,
                    todayKey,
                    yesterdayKey,
                    nowYear,
                    sameYearFmt,
                    otherYearFmt,
                ),
                photoCount = countsByDate[key] ?: 0,
            )
        }
    }

    fun filterAndSortPhotos(
        photos: List<GpsPhotoEntity>,
        selectedDateKey: String?,
        sortOrder: GallerySortOrder = GallerySortOrder.NEWEST_FIRST,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): List<GpsPhotoEntity> {
        val filtered = if (selectedDateKey.isNullOrBlank()) {
            photos
        } else {
            val keyFmt = newKeyFormatter(timeZone)
            val reusableDate = Date()
            photos.filter {
                reusableDate.time = it.capturedAtMillis
                keyFmt.format(reusableDate) == selectedDateKey
            }
        }
        return when (sortOrder) {
            GallerySortOrder.NEWEST_FIRST -> filtered.sortedByDescending { it.capturedAtMillis }
            GallerySortOrder.OLDEST_FIRST -> filtered.sortedBy { it.capturedAtMillis }
        }
    }

    fun groupPhotosByDate(
        photos: List<GpsPhotoEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        sortOrder: GallerySortOrder = GallerySortOrder.NEWEST_FIRST,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): List<PhotoDateGroup> {
        if (photos.isEmpty()) return emptyList()
        val sorted = when (sortOrder) {
            GallerySortOrder.NEWEST_FIRST -> photos.sortedByDescending { it.capturedAtMillis }
            GallerySortOrder.OLDEST_FIRST -> photos.sortedBy { it.capturedAtMillis }
        }
        val keyFmt = newKeyFormatter(timeZone)
        val reusableDate = Date()
        val grouped = LinkedHashMap<String, MutableList<GpsPhotoEntity>>()
        for (photo in sorted) {
            reusableDate.time = photo.capturedAtMillis
            val key = keyFmt.format(reusableDate)
            grouped.getOrPut(key) { mutableListOf() }.add(photo)
        }
        val (todayKey, yesterdayKey) = resolveTodayAndYesterdayKeys(nowMillis, timeZone, keyFmt)
        val displayFmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).apply {
            this.timeZone = UTC_ZONE
        }
        return grouped.entries.map { (dateKey, list) ->
            PhotoDateGroup(
                dateKey = dateKey,
                dateLabel = formatDateKeyDisplayInternal(dateKey, todayKey, yesterdayKey, displayFmt),
                photos = list,
            )
        }
    }

    private fun resolveTodayAndYesterdayKeys(
        nowMillis: Long,
        timeZone: TimeZone,
        keyFormatter: SimpleDateFormat,
    ): Pair<String, String> {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        val todayKey = keyFormatter.format(cal.time)
        cal.add(Calendar.DAY_OF_YEAR, -1)
        val yesterdayKey = keyFormatter.format(cal.time)
        return todayKey to yesterdayKey
    }

    private fun formatDateKeyDisplayInternal(
        dateKey: String,
        todayKey: String,
        yesterdayKey: String,
        displayFormatter: SimpleDateFormat,
    ): String {
        if (dateKey == todayKey) return "Today"
        if (dateKey == yesterdayKey) return "Yesterday"
        val parsed = parseDateKeyInUtc(dateKey) ?: return dateKey
        return displayFormatter.format(parsed)
    }

    private fun formatDateKeyShortChipInternal(
        dateKey: String,
        todayKey: String,
        yesterdayKey: String,
        nowYear: Int,
        sameYearFormatter: SimpleDateFormat,
        otherYearFormatter: SimpleDateFormat,
    ): String {
        if (dateKey == todayKey) return "Today"
        if (dateKey == yesterdayKey) return "Yesterday"
        val parsed = parseDateKeyInUtc(dateKey) ?: return dateKey
        val targetCal = Calendar.getInstance(UTC_ZONE).apply { time = parsed }
        val formatter = if (targetCal.get(Calendar.YEAR) == nowYear) {
            sameYearFormatter
        } else {
            otherYearFormatter
        }
        return formatter.format(parsed)
    }

    private fun parseDateKeyInUtc(dateKey: String): Date? =
        runCatching { requireNotNull(utcKeyFormatter.get()).parse(dateKey) }.getOrNull()
}
