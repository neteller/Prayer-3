package app.expressiveclock.ui.sheets

import android.content.res.AssetManager
import app.expressiveclock.core.CatalogueCity
import app.expressiveclock.core.readCityCatalogue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.zip.GZIPInputStream

internal object OfflineCityCatalogue {
    @Volatile private var cached: List<CatalogueCity>? = null
    private val loadLock = Mutex()

    suspend fun load(assets: AssetManager): List<CatalogueCity> = withContext(Dispatchers.IO) {
        cached ?: loadLock.withLock {
            cached ?: GZIPInputStream(assets.open("world-cities.tsv.gzip")).reader(Charsets.UTF_8).use { reader ->
                readCityCatalogue(reader) { id ->
                    runCatching { ZoneId.of(id) }.getOrElse {
                        // Android's ICU may retain an older canonical spelling (e.g. Kiev/Kyiv).
                        ZoneId.of(android.icu.util.TimeZone.getCanonicalID(id) ?: id)
                    }
                }
            }.also { cached = it }
        }
    }
}
