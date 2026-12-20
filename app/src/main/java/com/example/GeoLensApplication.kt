package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.ads.AdManager
import java.io.File

class GeoLensApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        // Clear any empty/truncated WebView variations seed files left by prior runs before WebView starts
        purgeInvalidWebViewVariationSeeds()
        // Lightweight lifecycle & configuration attach (does not block cold startup or GPS/Camera)
        AdManager.attachApplication(this)
    }

    private fun purgeInvalidWebViewVariationSeeds() {
        runCatching {
            val webViewDir = File(applicationInfo.dataDir, "app_webview")
            if (!webViewDir.isDirectory) return
            listOf("variations_seed", "variations_seed_new").forEach { fileName ->
                val seedFile = File(webViewDir, fileName)
                // A valid signed Chromium variations seed is several KB; empty/truncated files lack a signature
                if (seedFile.isFile && seedFile.length() < 64L) {
                    seedFile.delete()
                }
            }
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "locashot_image_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .allowRgb565(true)
            .bitmapFactoryMaxParallelism(3)
            .crossfade(true)
            .respectCacheHeaders(false)
            .build()
    }
}
