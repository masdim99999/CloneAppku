package com.geminispace.cloner

import android.app.Application
import android.webkit.WebView

class GeminiSpaceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val processName = Application.getProcessName()
        if (processName.contains(":")) {
            val suffix = processName.substringAfter(":")
            try {
                WebView.setDataDirectorySuffix(suffix)
            } catch (_: IllegalStateException) {
                // WebView sudah terinisialisasi sebelumnya di proses ini
            }
        }
    }
}
