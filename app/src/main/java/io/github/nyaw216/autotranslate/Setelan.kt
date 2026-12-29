package io.github.nyaw216.autotranslate

import android.content.Context
import android.content.SharedPreferences

fun Context.setelan(): SharedPreferences = getSharedPreferences("setelan", Context.MODE_PRIVATE)

/** Gelembung dinyalakan user. Bawaannya menyala. */
const val GELEMBUNG = "gelembung"
