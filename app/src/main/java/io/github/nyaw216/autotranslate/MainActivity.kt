package io.github.nyaw216.autotranslate

import android.animation.ValueAnimator
import android.app.StatusBarManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.SharedPreferences
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import io.github.nyaw216.autotranslate.caption.CaptionService
import io.github.nyaw216.autotranslate.caption.IzinCaption
import io.github.nyaw216.autotranslate.caption.TombolCaption
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PAKET_AWAL = linkedMapOf("id" to "Indonesia", "en" to "Inggris", "ja" to "Jepang", "ko" to "Korea", "zh" to "Mandarin")

private data class Keadaan(
    val asisten: Boolean = false,
    /** Masih terpilih sebagai asisten, tetapi Android tidak lagi menjalankannya, misalnya sesudah "Paksa berhenti". */
    val terlepas: Boolean = false,
    /** null bila Android tidak mau memberi tahu. Sesi terjemahan akan menjelaskannya sendiri. */
    val gambarLayar: Boolean? = null,
    val gelembungBoleh: Boolean = false,
    val gelembung: Boolean = true,
    val bahasa: Set<String> = emptySet(),
    val gemma: Boolean = false,
    val tujuan: Tujuan = Tujuan.INDONESIA,
) {
    val kurang get() = PAKET_AWAL.keys - bahasa
}

private class Langkah(val judul: String, val penjelasan: String, val tombol: String, val beres: Boolean, val aksi: () -> Unit)

class MainActivity : ComponentActivity() {
    private var keadaan by mutableStateOf<Keadaan?>(null)
    private var mengunduh by mutableStateOf<String?>(null)
    private var gagal by mutableStateOf(false)

    /** Gelembung bisa dimatikan dengan menyeretnya selagi layar ini terbuka. */
    private val pantau = SharedPreferences.OnSharedPreferenceChangeListener { s, kunci ->
        if (kunci == GELEMBUNG) keadaan = keadaan?.copy(gelembung = s.getBoolean(GELEMBUNG, true))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setelan().registerOnSharedPreferenceChangeListener(pantau)
        enableEdgeToEdge()
        setContent { Tema { Surface(Modifier.fillMaxSize()) { keadaan?.let { Halaman(it) } } } }
    }

    override fun onDestroy() {
        setelan().unregisterOnSharedPreferenceChangeListener(pantau)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        AsistenService.aktif?.segarkan()
        lifecycleScope.launch { periksa() }
    }

    private suspend fun periksa() {
        keadaan = Keadaan(
            asisten = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT),
            gambarLayar = runCatching { Settings.Secure.getInt(contentResolver, "assist_screenshot_enabled", 1) == 1 }.getOrNull(),
            gelembungBoleh = Settings.canDrawOverlays(this),
            gelembung = setelan().getBoolean(GELEMBUNG, true),
            bahasa = runCatching { PaketBahasa.terpasang() }.getOrDefault(emptySet()),
            gemma = Gemma.ada(this),
            tujuan = tujuan,
        )
        if (keadaan!!.asisten && AsistenService.aktif == null) {
            delay(2_500) // Android biasanya menyusul sebentar setelah aplikasinya dibuka
            keadaan = keadaan!!.copy(terlepas = AsistenService.aktif == null)
        }
        if (keadaan!!.asisten) Gemma.hangatkan(this) // pemuatan pertama setelah dipasang bisa lebih dari setengah menit
    }

    private fun langkah(k: Keadaan) = listOf(
        Langkah(
            "Jadikan asisten",
            if (k.terlepas) "Pilih asisten lain dulu, lalu pilih ${getString(R.string.app_name)} lagi."
            else if (k.asisten) "Tinggal nyalakan “Gunakan screenshot”." else "Pilih ${getString(R.string.app_name)}, lalu nyalakan “Gunakan screenshot”.",
            "Buka setelan asisten", k.asisten && !k.terlepas && k.gambarLayar != false,
        ) { startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) },
        Langkah("Izinkan gelembung", "Cari ${getString(R.string.app_name)} di daftar, lalu izinkan.", "Buka izin gelembung", k.gelembungBoleh) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:$packageName".toUri()))
        },
        Langkah(
            "Unduh bahasa",
            if (gagal) "Unduhan terputus. Periksa internet, lalu coba lagi."
            else k.kurang.filter { it != "id" }.joinToString { PAKET_AWAL.getValue(it) } + ". Sekitar ${30 * k.kurang.size} MB.",
            "Unduh bahasa", k.kurang.isEmpty(), ::unduh,
        ),
    )

    private fun unduh() {
        if (mengunduh != null) return
        lifecycleScope.launch {
            gagal = false
            try {
                for (kode in keadaan!!.kurang) {
                    mengunduh = PAKET_AWAL[kode]
                    PaketBahasa.unduh(kode)
                }
            } catch (e: Exception) {
                Log.e(TAG, "paket bahasa gagal diunduh", e)
                gagal = true
            } finally {
                mengunduh = null
            }
            periksa()
        }
    }

    @RequiresApi(33)
    private fun pasangTombol() {
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, TombolCaption::class.java), "Caption", Icon.createWithResource(this, R.drawable.ic_notifikasi), mainExecutor,
        ) { hasil ->
            if (hasil == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) Toast.makeText(this, "Tombolnya sudah terpasang.", Toast.LENGTH_SHORT).show()
        }
    }

    @Composable
    private fun Halaman(k: Keadaan) {
        val langkah = langkah(k)
        val sekarang = langkah.firstOrNull { !it.beres }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.weight(1f).widthIn(max = 560.dp).verticalScroll(rememberScrollState())) {
                Contoh(hidup = sekarang != null, Modifier.padding(top = 16.dp)) { AsistenService.aktif?.panggil() }
                Text(
                    if (k.terlepas) "Android melepas asistennya" else if (sekarang != null) "Tiga langkah, sekali saja" else if (k.gelembung) "Siap dipakai" else "Gelembung mati",
                    Modifier.padding(top = 28.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                )
                if (sekarang == null) Siap(k) else Column(Modifier.padding(top = 16.dp, bottom = 16.dp)) {
                    langkah.forEachIndexed { i, l -> BarisLangkah(i + 1, l, l === sekarang, bisa = mengunduh == null) }
                }
            }
            val caption by CaptionService.menyala.collectAsState()
            if (sekarang != null || CaptionService.ada(this@MainActivity)) Button(
                onClick = sekarang?.aksi ?: { startActivity(IzinCaption.niat(this@MainActivity)) },
                enabled = mengunduh == null,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.padding(vertical = 16.dp).widthIn(max = 560.dp).fillMaxWidth().heightIn(min = 56.dp),
            ) { Text(mengunduh?.let { "Mengunduh bahasa $it…" } ?: sekarang?.tombol ?: if (caption) "Matikan caption video" else "Nyalakan caption video", fontSize = 16.sp, fontWeight = FontWeight.Medium) }
        }
    }

    @Composable
    private fun Siap(k: Keadaan) {
        Text(
            if (k.gelembung) if (CaptionService.ada(this)) "Di aplikasi mana pun, ketuk gelembung untuk menerjemahkan layar, tahan untuk caption video."
                else "Di aplikasi mana pun, ketuk gelembung untuk menerjemahkan layar."
            else "Nyalakan gelembungnya untuk mulai menerjemahkan.",
            Modifier.padding(top = 8.dp, bottom = 16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Terjemahkan ke")
        PilihTujuan(k.tujuan, Modifier.padding(top = 8.dp, bottom = 16.dp)) { tujuan = it; keadaan = k.copy(tujuan = it) }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().clickable { startActivity(TeksActivity.niat(this@MainActivity)) }.heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Ketik atau tempel teks", Modifier.weight(1f))
            Image(painterResource(R.drawable.ic_lanjut), null, Modifier.size(24.dp), colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurfaceVariant))
        }
        HorizontalDivider()
        val ubah: (Boolean) -> Unit = { ya ->
            setelan().edit { putBoolean(GELEMBUNG, ya) }
            AsistenService.aktif?.segarkan()
        }
        Row(
            Modifier.fillMaxWidth().toggleable(k.gelembung, role = Role.Switch, onValueChange = ubah).heightIn(min = 64.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Gelembung", Modifier.weight(1f))
            Switch(k.gelembung, onCheckedChange = null)
        }
        HorizontalDivider()
        if (CaptionService.ada(this) && Build.VERSION.SDK_INT >= 33) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Tombol caption di panel cepat", Modifier.weight(1f))
                TextButton(::pasangTombol) { Text("Pasang") }
            }
            HorizontalDivider()
        }
        BarisInfo("Bahasa tanpa internet", k.bahasa.filter { it != "id" }.map { PAKET_AWAL[it] ?: it }.sorted().joinToString())
        HorizontalDivider()
        BarisInfo("Terjemahan AI di HP", if (k.gemma) "Aktif" else "Belum terpasang")
    }
}

@Composable
fun PilihTujuan(kini: Tujuan, modifier: Modifier = Modifier, ubah: (Tujuan) -> Unit) = SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
    val warna = MaterialTheme.colorScheme
    Tujuan.entries.forEachIndexed { i, t ->
        SegmentedButton(
            selected = t == kini, onClick = { ubah(t) }, shape = SegmentedButtonDefaults.itemShape(i, Tujuan.entries.size), modifier = Modifier.heightIn(min = 48.dp), icon = {},
            colors = SegmentedButtonDefaults.colors(activeContainerColor = warna.primary, activeContentColor = warna.onPrimary, inactiveContainerColor = warna.surface, inactiveContentColor = warna.onSurface, activeBorderColor = warna.outlineVariant, inactiveBorderColor = warna.outlineVariant),
        ) { Text(t.nama) }
    }
}

@Composable
private fun BarisInfo(judul: String, nilai: String) = Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
) {
    Text(judul, Modifier.weight(1f))
    Text(nilai, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
}

@Composable
private fun BarisLangkah(nomor: Int, l: Langkah, sekarang: Boolean, bisa: Boolean) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = sekarang && bisa, onClick = l.aksi).padding(vertical = 10.dp).semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(16.dp),
) {
    val warna = MaterialTheme.colorScheme
    Box(
        Modifier.size(32.dp).clip(CircleShape).background(if (l.beres || sekarang) warna.primary else warna.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (l.beres) Image(painterResource(R.drawable.ic_centang), "Selesai", Modifier.size(20.dp), colorFilter = ColorFilter.tint(warna.onPrimary))
        else Text("$nomor", color = if (sekarang) warna.onPrimary else warna.onSurfaceVariant, fontWeight = FontWeight.Medium)
    }
    Column(Modifier.padding(top = 4.dp)) {
        Text(l.judul, fontWeight = if (sekarang) FontWeight.Medium else FontWeight.Normal, color = if (l.beres) warna.onSurfaceVariant else warna.onSurface)
        if (sekarang) Text(l.penjelasan, Modifier.padding(top = 2.dp), color = warna.onSurfaceVariant)
    }
}

/** Panel kecil yang memperlihatkan hasilnya. Setelah siap, teks Jepangnya dibiarkan untuk dicoba dengan gelembung. */
@Composable
private fun Contoh(hidup: Boolean, modifier: Modifier, terjemahkan: () -> Unit) {
    var jadi by remember { mutableStateOf(hidup) }
    LaunchedEffect(hidup) {
        jadi = hidup
        while (hidup && ValueAnimator.areAnimatorsEnabled()) { delay(2_200); jadi = !jadi }
    }
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colorResource(R.color.tinta)).padding(vertical = 44.dp, horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White).clickable(enabled = !hidup, onClickLabel = "Terjemahkan layar ini", onClick = terjemahkan).padding(horizontal = 36.dp, vertical = 24.dp), contentAlignment = Alignment.Center) {
            Crossfade(jadi, animationSpec = tween(220), label = "contoh") {
                Text(
                    if (it) "Mau pergi ke mana?" else "どこへ行くつもりなの？",
                    color = colorResource(R.color.tinta), fontSize = 20.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun Tema(isi: @Composable () -> Unit) {
    val tinta = colorResource(R.color.tinta)
    val kuning = colorResource(R.color.kuning)
    MaterialTheme(
        if (isSystemInDarkTheme()) darkColorScheme(
            primary = kuning, onPrimary = tinta, background = Color(0xFF0E0F13), surface = Color(0xFF0E0F13), onSurface = Color(0xFFF1F1EE),
            onBackground = Color(0xFFF1F1EE), surfaceVariant = Color(0xFF26282F), onSurfaceVariant = Color(0xFFB4B6BD), outlineVariant = Color(0xFF26282F),
        ) else lightColorScheme(
            primary = tinta, onPrimary = kuning, background = Color.White, surface = Color.White, onSurface = tinta,
            onBackground = tinta, surfaceVariant = Color(0xFFE9EAED), onSurfaceVariant = Color(0xFF565A64), outlineVariant = Color(0xFFE9EAED),
        ),
        content = isi,
    )
}
