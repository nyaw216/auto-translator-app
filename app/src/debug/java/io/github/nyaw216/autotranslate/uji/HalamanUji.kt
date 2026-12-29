package io.github.nyaw216.autotranslate.uji

import android.app.Activity
import android.os.Bundle
import android.webkit.WebView
import java.io.File

/** Membuka halaman di files/uji sebagai pengganti browser: am start -n <paket>/.uji.HalamanUji --es buka ja.html */
class HalamanUji : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(WebView(this).apply {
            fitsSystemWindows = true
            settings.allowFileAccess = true
            settings.mediaPlaybackRequiresUserGesture = false // video.html berputar sendiri
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            loadUrl(File(filesDir, "uji/" + File(intent.getStringExtra("buka")!!).name).toURI().toString())
        })
    }
}
