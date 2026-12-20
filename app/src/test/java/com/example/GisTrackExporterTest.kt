package com.example

import com.example.data.GpsPhotoEntity
import com.example.service.GisExportFormat
import com.example.service.GisTrackExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource

class GisTrackExporterTest {

    private fun photo(
        id: Long,
        lat: Double? = 37.774900,
        lon: Double? = -122.419400,
        alt: Double? = 15.5,
        capturedAtMillis: Long = 1733565600000L + id * 60_000L,
        address: String = "Market St",
        locality: String = "San Francisco, CA",
        city: String = "San Francisco",
        note: String = "",
        displayName: String = "GPSGeoShot_$id.jpg",
    ) = GpsPhotoEntity(
        id = id,
        mediaUri = "content://media/external/images/media/$id",
        displayName = displayName,
        latitude = lat,
        longitude = lon,
        altitudeMeters = alt,
        accuracyMeters = 3.5f,
        headingDegrees = 90f,
        addressLine = address,
        localityLine = locality,
        city = city,
        region = "CA",
        surveyNumber = "",
        note = note,
        stampStyle = "FIELD_CARD",
        capturedAtMillis = capturedAtMillis,
    )

    private fun parseXml(xml: String) =
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(InputSource(StringReader(xml)))

    @Test
    fun `analyzePhotos filters invalid GPS, sorts chronologically, and computes track distance`() {
        val photos = listOf(
            // Deliberately out of chronological order
            photo(id = 2, lat = 0.01, lon = 0.0, alt = 250.0, capturedAtMillis = 2_000_000L),
            photo(id = 3, lat = null, lon = null, alt = null, capturedAtMillis = 1_500_000L),
            photo(id = 4, lat = 95.0, lon = 10.0, alt = 100.0, capturedAtMillis = 1_600_000L),
            photo(id = 5, lat = Double.NaN, lon = 10.0, alt = 100.0, capturedAtMillis = 1_700_000L),
            photo(id = 1, lat = 0.0, lon = 0.0, alt = 100.0, capturedAtMillis = 1_000_000L),
        )

        val summary = GisTrackExporter.analyzePhotos(photos)

        assertEquals(5, summary.totalInputPhotos)
        assertEquals(2, summary.geoTaggedPhotos.size)
        assertEquals(3, summary.skippedWithoutGps)
        assertTrue(summary.canIncludeTrack)
        assertEquals(listOf(1L, 2L), summary.geoTaggedPhotos.map { it.id })
        assertEquals(100.0, summary.minAltitudeMeters!!, 0.01)
        assertEquals(250.0, summary.maxAltitudeMeters!!, 0.01)
        // 0.01 deg latitude along meridian is ~1111.95 m
        assertTrue(
            "Expected ~1112m distance, got ${summary.trackDistanceMeters}",
            summary.trackDistanceMeters in 1105.0..1120.0,
        )
    }

    @Test
    fun `generateKml produces valid KML 2_2 XML with lon-lat-alt order, ExtendedData, and Track`() {
        val photos = listOf(
            photo(
                id = 2,
                lat = 37.775900,
                lon = -122.418400,
                alt = 22.0,
                capturedAtMillis = 1733565660000L,
                address = "Site B & C",
                note = "Check <drain> \"pipe\" 'north'",
            ),
            photo(
                id = 1,
                lat = 37.774900,
                lon = -122.419400,
                alt = 15.5,
                capturedAtMillis = 1733565600000L,
                address = "Site A",
            ),
        )

        val kml = GisTrackExporter.generateKml(
            photos = photos,
            documentTitle = "Survey <2026> & Notes",
            includeTrack = true,
        )

        val doc = parseXml(kml)
        assertEquals("kml", doc.documentElement.localName)
        assertEquals("http://www.opengis.net/kml/2.2", doc.documentElement.namespaceURI)

        // Verify escaping and chronological ordering (lon,lat,alt in KML)
        assertTrue(kml.contains("<name>Survey &lt;2026&gt; &amp; Notes</name>"))
        assertTrue(kml.contains("<coordinates>-122.419400,37.774900,15.50</coordinates>"))
        assertTrue(kml.contains("<coordinates>-122.418400,37.775900,22.00</coordinates>"))
        assertTrue(kml.contains("Check &lt;drain&gt; &quot;pipe&quot; &apos;north&apos;"))
        assertTrue(kml.contains("<ExtendedData>"))
        assertTrue(kml.contains("<Data name=\"file_name\"><value>GPSGeoShot_1.jpg</value></Data>"))
        assertTrue(kml.contains("<LineString>"))
        assertTrue(kml.contains("<name>Photo Track</name>"))

        // First waypoint must be chronologically earlier photo (id = 1)
        val idxFirst = kml.indexOf("GPSGeoShot_1.jpg")
        val idxSecond = kml.indexOf("GPSGeoShot_2.jpg")
        assertTrue(idxFirst in 1 until idxSecond)
    }

    @Test
    fun `generateKml omits LineString when includeTrack is false or only one photo exists`() {
        val twoPhotos = listOf(
            photo(id = 1, lat = 37.7749, lon = -122.4194),
            photo(id = 2, lat = 37.7759, lon = -122.4184),
        )
        val kmlNoTrack = GisTrackExporter.generateKml(twoPhotos, includeTrack = false)
        assertNotNull(parseXml(kmlNoTrack))
        assertFalse(kmlNoTrack.contains("<LineString>"))

        val singleKml = GisTrackExporter.generateKml(listOf(twoPhotos.first()), includeTrack = true)
        assertNotNull(parseXml(singleKml))
        assertFalse(singleKml.contains("<LineString>"))
    }

    @Test
    fun `generateGpx produces valid GPX 1_1 XML with metadata bounds, waypoints, and track`() {
        val photos = listOf(
            photo(
                id = 1,
                lat = 12.971599,
                lon = 77.594563,
                alt = 918.4,
                capturedAtMillis = 1733565600000L,
                address = "MG Road & Brigade",
            ),
            photo(
                id = 2,
                lat = 12.980000,
                lon = 77.605000,
                alt = null,
                capturedAtMillis = 1733565900000L,
                address = "Indiranagar",
            ),
        )

        val gpx = GisTrackExporter.generateGpx(
            photos = photos,
            documentTitle = "Bengaluru Field Track",
            includeTrack = true,
            exportedAtMillis = 1733566000000L,
        )

        val doc = parseXml(gpx)
        assertEquals("gpx", doc.documentElement.localName)
        assertEquals("http://www.topografix.com/GPX/1/1", doc.documentElement.namespaceURI)

        assertTrue(
            gpx.contains(
                "<bounds minlat=\"12.971599\" minlon=\"77.594563\" maxlat=\"12.980000\" maxlon=\"77.605000\" />",
            ),
        )
        assertTrue(gpx.contains("<wpt lat=\"12.971599\" lon=\"77.594563\">"))
        assertTrue(gpx.contains("<ele>918.40</ele>"))
        assertTrue(gpx.contains("<name>MG Road &amp; Brigade</name>"))
        assertTrue(gpx.contains("<trk>"))
        assertTrue(gpx.contains("<trkseg>"))
        assertTrue(gpx.contains("<trkpt lat=\"12.980000\" lon=\"77.605000\">"))
        assertTrue(gpx.contains("<time>${GisTrackExporter.formatIsoUtc(1733565600000L)}</time>"))
    }

    @Test
    fun `generateGpx omits track block when includeTrack is false or single waypoint`() {
        val photos = listOf(
            photo(id = 1, lat = 12.971599, lon = 77.594563),
            photo(id = 2, lat = 12.980000, lon = 77.605000),
        )
        val gpxNoTrack = GisTrackExporter.generateGpx(photos, includeTrack = false)
        assertNotNull(parseXml(gpxNoTrack))
        assertFalse(gpxNoTrack.contains("<trk>"))

        val singleGpx = GisTrackExporter.generateGpx(listOf(photos.first()), includeTrack = true)
        assertNotNull(parseXml(singleGpx))
        assertFalse(singleGpx.contains("<trk>"))
    }

    @Test
    fun `buildDefaultFileName sanitizes unsafe characters and appends format extension`() {
        val kmlName = GisTrackExporter.buildDefaultFileName(
            baseName = "Field Survey: Dec 15 / Site #1!",
            format = GisExportFormat.KML,
        )
        assertEquals("Field_Survey_Dec_15_Site_1.kml", kmlName)

        val fallback = GisTrackExporter.buildDefaultFileName(
            baseName = "   ///   ",
            format = GisExportFormat.GPX,
            nowMillis = 1733565600000L,
        )
        assertTrue(fallback.startsWith("GPSGeoShot_Track_"))
        assertTrue(fallback.endsWith(".gpx"))
    }

    @Test
    fun `formatDistance formats meters and kilometers cleanly`() {
        assertEquals("0 m", GisTrackExporter.formatDistance(0.0))
        assertEquals("450 m", GisTrackExporter.formatDistance(450.2))
        assertEquals("2.35 km", GisTrackExporter.formatDistance(2350.0))
    }
}
