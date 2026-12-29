package io.github.nyaw216.autotranslate.caption

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.RECORD_AUDIO
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import io.github.nyaw216.autotranslate.MainActivity
import io.github.nyaw216.autotranslate.PETAK
import io.github.nyaw216.autotranslate.setelan
import androidx.core.content.edit

/** Layar bening yang meminta izin Android, menyalakan caption, lalu menghilang. */
class IzinCaption : ComponentActivity() {
    private val rekam = registerForActivityResult(StartActivityForResult()) {
        val izin = it.data
        if (izin != null) { CaptionService.mulai(this, izin); setelan().edit { putBoolean(PAHAM, true) } }
        else Toast.makeText(this, "Caption belum menyala. Tanpa izin itu, suara videonya tidak bisa dibaca.", Toast.LENGTH_LONG).show()
        finish()
    }
    private val izin = registerForActivityResult(RequestMultiplePermissions()) {
        if (bolehRekam()) mintaRekam() else {
            Toast.makeText(this, "Izin ini untuk membaca suara video, bukan mikrofon.", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return // dialognya masih terbuka setelah layar diputar
        when {
            CaptionService.menyala.value -> { CaptionService.hentikan(this); finish() }
            !CaptionService.ada(this) || !Settings.canDrawOverlays(this) -> { startActivity(Intent(this, MainActivity::class.java)); finish() }
            bolehRekam() -> mintaRekam()
            else -> izin.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(RECORD_AUDIO, POST_NOTIFICATIONS) else arrayOf(RECORD_AUDIO))
        }
    }

    private fun bolehRekam() = checkSelfPermission(RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun mintaRekam() {
        val m = getSystemService(MediaProjectionManager::class.java)
        if (!setelan().getBoolean(PAHAM, false)) Toast.makeText(this, "Android menyebutnya merekam layar. Yang dibaca hanya suaranya, dan tidak disimpan.", Toast.LENGTH_LONG).show()
        // Seluruh layar, supaya suaranya tetap terbaca saat berpindah aplikasi. Gambarnya tidak diambil.
        rekam.launch(if (Build.VERSION.SDK_INT >= 34) m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) else m.createScreenCaptureIntent())
    }

    companion object {
        private const val PAHAM = "pahamRekam"
        fun niat(ctx: Context): Intent = Intent(ctx, IzinCaption::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/** Tombol "Caption" di panel cepat. */
class TombolCaption : TileService() {
    override fun onTileAdded() = setelan().edit { putBoolean(PETAK, true) }
    override fun onTileRemoved() = setelan().edit { putBoolean(PETAK, false) }

    override fun onStartListening() {
        qsTile?.apply {
            state = if (CaptionService.menyala.value) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated") // versi PendingIntent baru ada sejak Android 14
    override fun onClick() {
        if (CaptionService.menyala.value) {
            CaptionService.hentikan(this)
            qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() }
        } else if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 1, IzinCaption.niat(this), PendingIntent.FLAG_IMMUTABLE))
        } else {
            startActivityAndCollapse(IzinCaption.niat(this))
        }
    }
}
