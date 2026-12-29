package io.github.nyaw216.autotranslate

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

fun Context.setelan(): SharedPreferences = getSharedPreferences("setelan", Context.MODE_PRIVATE)

/** Gelembung dinyalakan user. Bawaannya menyala. */
const val GELEMBUNG = "gelembung"

/** Tombol caption sudah ada di panel cepat. */
const val PETAK = "petak"

/** Bahasa hasil terjemahan. [sendiri] adalah bahasa yang dibiarkan apa adanya. */
enum class Tujuan(val kode: String, val nama: String, val sendiri: Set<String>) {
    INDONESIA("id", "Indonesia", setOf("id", "ms")),
    INGGRIS("en", "Inggris", setOf("en"));

    val lain get() = if (this == INDONESIA) INGGRIS else INDONESIA
}

const val TUJUAN = "tujuan"

var Context.tujuan: Tujuan
    get() = Tujuan.entries.firstOrNull { it.kode == setelan().getString(TUJUAN, null) } ?: Tujuan.INDONESIA
    set(t) = setelan().edit { putString(TUJUAN, t.kode) }
