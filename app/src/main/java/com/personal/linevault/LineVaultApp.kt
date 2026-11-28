package com.personal.linevault

import android.app.Application
import java.io.File

class LineVaultApp : Application() {
    override fun onCreate() {
        super.onCreate()
        cleanupPreviewCache()
    }

    private fun cleanupPreviewCache() {
        val previewCache = File(cacheDir, "archive_preview")
        if (!previewCache.exists()) return
        val maxAgeMillis = 24 * 60 * 60 * 1000L
        val now = System.currentTimeMillis()
        previewCache.walkBottomUp().forEach { file ->
            if (file != previewCache && now - file.lastModified() > maxAgeMillis) {
                file.delete()
            }
        }
    }
}
