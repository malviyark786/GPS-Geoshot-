package com.example

import com.example.data.CoordinateSearchFilter
import com.example.data.CoordinateSearchRadius
import com.example.data.GallerySearchEngine
import com.example.data.GallerySearchScope
import com.example.data.GpsPhotoEntity
import com.example.data.LocationFacetKind
import com.example.data.LocationFilterFacet
import com.example.data.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GallerySearchEngineTest {

    private val bengaluruPhoto = GpsPhotoEntity(
        id = 1L,
        mediaUri = "content://media/1",
        displayName = "GPS_1.jpg",
        latitude = 12.9716,
        longitude = 77.5946,
        altitudeMeters = 920.0,
        accuracyMeters = 5f,
        headingDegrees = 45f,
        addressLine = "MG Road",
        localityLine = "Bengaluru, Karnataka, 560001",
        city = "Bengaluru",
        region = "Karnataka, India",
        surveyNumber = "142/2B",
        note = "Site A",
        stampStyle = "FIELD_CARD",
        capturedAtMillis = 1_700_000_000_000L,
    )

    private val bengaluruNearbyPhoto = GpsPhotoEntity(
        id = 2L,
        mediaUri = "content://media/2",
        displayName = "GPS_2.jpg",
        latitude = 12.9740,
        longitude = 77.5960,
        altitudeMeters = 918.0,
        accuracyMeters = 6f,
        headingDegrees = 90f,
        addressLine = "Cubbon Park",
        localityLine = "Bengaluru, Karnataka, 560001",
        city = "",
        region = "",
        surveyNumber = "",
        note = "Park check",
        stampStyle = "FIELD_CARD",
        capturedAtMillis = 1_700_000_050_000L,
    )

    private val sanFranciscoPhoto = GpsPhotoEntity(
        id = 3L,
        mediaUri = "content://media/3",
        displayName = "GPS_3.jpg",
        latitude = 37.7749,
        longitude = -122.4194,
        altitudeMeters = 15.0,
        accuracyMeters = 4f,
        headingDegrees = 180f,
        addressLine = "Market St",
        localityLine = "San Francisco, California, 94103",
        city = "San Francisco",
        region = "California, United States",
        surveyNumber = "",
        note = "Downtown survey",
        stampStyle = "SURVEY_STRIP",
        capturedAtMillis = 1_700_000_100_000L,
    )

    private val samplePhotos = listOf(bengaluruPhoto, bengaluruNearbyPhoto, sanFranciscoPhoto)

    @Test
    fun parseCoordinatePair_supportsDecimalSpaceHemisphereAndDms() {
        val commaPair = GallerySearchEngine.parseCoordinatePair("12.9716, 77.5946")
        assertNotNull(commaPair)
        assertEquals(12.9716, commaPair!!.first, 0.0001)
        assertEquals(77.5946, commaPair.second, 0.0001)

        val spacePair = GallerySearchEngine.parseCoordinatePair("37.7749 -122.4194")
        assertNotNull(spacePair)
        assertEquals(37.7749, spacePair!!.first, 0.0001)
        assertEquals(-122.4194, spacePair.second, 0.0001)

        val hemispherePair = GallerySearchEngine.parseCoordinatePair("33.8688° S, 151.2093° E")
        assertNotNull(hemispherePair)
        assertEquals(-33.8688, hemispherePair!!.first, 0.0001)
        assertEquals(151.2093, hemispherePair.second, 0.0001)

        val dmsPair = GallerySearchEngine.parseCoordinatePair("""12°58'17.8"N 77°35'40.6"E""")
        assertNotNull(dmsPair)
        assertEquals(12.9716, dmsPair!!.first, 0.001)
        assertEquals(77.5946, dmsPair.second, 0.001)

        assertNull(GallerySearchEngine.parseCoordinatePair("95.0, 77.5"))
        assertNull(GallerySearchEngine.parseCoordinatePair("Bengaluru, Karnataka"))
    }

    @Test
    fun searchByCity_matchesStoredAndLegacyLocalityPhotos() {
        val result = GallerySearchEngine.searchAndFilter(
            photos = samplePhotos,
            query = "Bengaluru",
            scope = GallerySearchScope.CITY,
        )
        assertEquals(listOf(1L, 2L), result.photos.map { it.id })
    }

    @Test
    fun searchByRegion_isolatesRegionMatches() {
        val result = GallerySearchEngine.searchAndFilter(
            photos = samplePhotos,
            query = "California",
            scope = GallerySearchScope.REGION,
        )
        assertEquals(listOf(3L), result.photos.map { it.id })

        // Street-only text should not match when strictly filtering by REGION
        val streetInRegion = GallerySearchEngine.searchAndFilter(
            photos = samplePhotos,
            query = "MG Road",
            scope = GallerySearchScope.REGION,
        )
        assertTrue(streetInRegion.photos.isEmpty())
    }

    @Test
    fun searchByMultiTokenCityAndRegion_matchesCombinedLocation() {
        val result = GallerySearchEngine.searchAndFilter(
            photos = samplePhotos,
            query = "San Francisco California",
            scope = GallerySearchScope.ALL,
        )
        assertEquals(listOf(3L), result.photos.map { it.id })
    }

    @Test
    fun searchByInlineCoordinatePair_filtersByRadiusAndSortsNearestFirst() {
        val result = GallerySearchEngine.searchAndFilter(
            photos = samplePhotos,
            query = "12.9738, 77.5959",
            scope = GallerySearchScope.ALL,
            defaultCoordinateRadius = CoordinateSearchRadius.R_1KM,
        )
        assertNotNull(result.activeCoordinateCenter)
        assertEquals(listOf(2L, 1L), result.photos.map { it.id })
        assertTrue(result.distancesByPhotoId[2L]!! < result.distancesByPhotoId[1L]!!)
    }

    @Test
    fun explicitCoordinateFilter_respectsTightRadius() {
        val tightFilter = CoordinateSearchFilter(
            latitude = 12.9716,
            longitude = 77.5946,
            radius = CoordinateSearchRadius.R_100M,
        )
        val result = GallerySearchEngine.searchAndFilter(
            photos = samplePhotos,
            query = "",
            scope = GallerySearchScope.ALL,
            explicitCoordinateFilter = tightFilter,
        )
        assertEquals(listOf(1L), result.photos.map { it.id })
    }

    @Test
    fun extractLocationFacets_groupsCitiesAndRegionsAndSkipsPostalCodes() {
        val facets = GallerySearchEngine.extractLocationFacets(samplePhotos)
        val names = facets.map { it.name }
        assertTrue("Bengaluru" in names)
        assertTrue("Karnataka" in names)
        assertTrue("San Francisco" in names)
        assertTrue("California" in names)
        assertTrue("560001" !in names)
        assertTrue("94103" !in names)

        val bengaluruFacet = facets.first { it.name == "Bengaluru" }
        assertEquals(LocationFacetKind.CITY, bengaluruFacet.kind)
        assertEquals(2, bengaluruFacet.count)
    }

    @Test
    fun facetFilter_filtersBySelectedRegionChip() {
        val regionFacet = LocationFilterFacet("Karnataka", LocationFacetKind.REGION, 2)
        val result = GallerySearchEngine.searchAndFilter(
            photos = samplePhotos,
            query = "",
            scope = GallerySearchScope.ALL,
            selectedLocationFacet = regionFacet,
        )
        assertEquals(listOf(1L, 2L), result.photos.map { it.id })
    }

    @Test
    fun formatDistance_supportsMetricAndImperial() {
        assertEquals("250 m", GallerySearchEngine.formatDistance(250.0, UnitSystem.METRIC))
        assertEquals("1.5 km", GallerySearchEngine.formatDistance(1500.0, UnitSystem.METRIC))
        assertEquals("328 ft", GallerySearchEngine.formatDistance(100.0, UnitSystem.IMPERIAL))
        assertEquals("1.0 mi", GallerySearchEngine.formatDistance(1609.344, UnitSystem.IMPERIAL))
    }
}
