package app.expressiveclock.data

import app.expressiveclock.core.WorldCity
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

class WorldCityCodecTest {
    @Test fun legacyClocksRetainTheirNamesAndStableIdentities() {
        val json = """[{"zone":"Europe/London","city":"London","region":"United Kingdom"}]"""
        val saved = parseCities(json).single()
        assertEquals("London", saved.city)
        assertNull(saved.catalogueId)
        assertEquals(listOf(saved), parseCities(encodeCities(listOf(saved))))
        assertEquals(saved.id, parseCities(encodeCities(listOf(saved))).single().id)
    }

    @Test fun citiesSharingAZoneRoundTripIndependentlyWithCoordinates() {
        val mumbai = WorldCity(ZoneId.of("Asia/Kolkata"), "Mumbai", "Maharashtra, India", "geonames:1275339", 19.07283, 72.88261)
        val delhi = WorldCity(mumbai.zone, "Delhi", "Delhi, India", "geonames:1273294", 28.65195, 77.23149)
        val saved = listOf(mumbai, delhi)
        val decoded = parseCities(encodeCities(saved))
        assertEquals(saved, decoded)
        assertNotEquals(decoded[0].id, decoded[1].id)
        assertEquals(listOf(delhi), parseCities(encodeCities(decoded.filterNot { it.id == mumbai.id })))
    }
}
