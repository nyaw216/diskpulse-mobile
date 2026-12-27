package io.github.nyaw216.diskpulse

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import java.util.Locale

class App : Application() {
    val pulse by lazy { Pulse(this) }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) Thumbs.clear()
    }
}

enum class Theme { SYSTEM, LIGHT, DARK }

/** Setelan, hanya di HP ini. */
class Prefs(context: Context) {
    private val store = context.getSharedPreferences("pulse", Context.MODE_PRIVATE)

    /** Kosong berarti mengikuti HP. */
    var language: String by text("language", "")
    var theme: Theme
        get() = Theme.entries.firstOrNull { it.name == store.getString("theme", null) } ?: Theme.SYSTEM
        set(value) = store.edit().putString("theme", value.name).apply()
    var permanent: Boolean by flag("permanent")
    var reminder: Boolean by flag("reminder")
    var reminded: Boolean by flag("reminded")
    var started: Boolean by flag("started")
    /** Panduan awal sudah pernah ditampilkan, atau dilewati. */
    var guided: Boolean by flag("guided")
    /** Kapan cache semua aplikasi terakhir dibersihkan dari sini. */
    var cacheCleared: Long by number("cacheCleared")
    /** Cache yang tersisa setelah terakhir dibersihkan. Jumlah itu tidak dijanjikan lagi. */
    var cacheStays: Long by number("cacheStays")
    /** Pekerjaan yang selesai selagi ditinggal dan hasilnya belum dilihat. */
    var unseen: Long by number("unseen")
    var locked: Set<String> by names("locked")
    /** Yang centangnya dilepas di Bersihkan. */
    var skipped: Set<String> by names("skipped")

    /** Bahasa Indonesia bila bahasa atau wilayah HP-nya Indonesia. */
    val locale: Locale
        get() {
            val chosen = language.ifEmpty {
                val system = android.content.res.Resources.getSystem().configuration.locales
                if ((0 until system.size()).any { system[it].language in setOf("in", "id") } || system[0].country == "ID") "in" else "en"
            }
            return if (chosen == "in") Locale.forLanguageTag("id-ID") else Locale.ENGLISH
        }

    private fun flag(key: String) = object : kotlin.properties.ReadWriteProperty<Any, Boolean> {
        override fun getValue(thisRef: Any, property: kotlin.reflect.KProperty<*>) = store.getBoolean(key, false)
        override fun setValue(thisRef: Any, property: kotlin.reflect.KProperty<*>, value: Boolean) = store.edit().putBoolean(key, value).apply()
    }

    private fun number(key: String) = object : kotlin.properties.ReadWriteProperty<Any, Long> {
        override fun getValue(thisRef: Any, property: kotlin.reflect.KProperty<*>) = store.getLong(key, 0)
        override fun setValue(thisRef: Any, property: kotlin.reflect.KProperty<*>, value: Long) = store.edit().putLong(key, value).apply()
    }

    private fun names(key: String) = object : kotlin.properties.ReadWriteProperty<Any, Set<String>> {
        override fun getValue(thisRef: Any, property: kotlin.reflect.KProperty<*>) = store.getStringSet(key, null).orEmpty().toSet()
        override fun setValue(thisRef: Any, property: kotlin.reflect.KProperty<*>, value: Set<String>) = store.edit().putStringSet(key, value).apply()
    }

    private fun text(key: String, default: String) = object : kotlin.properties.ReadWriteProperty<Any, String> {
        override fun getValue(thisRef: Any, property: kotlin.reflect.KProperty<*>) = store.getString(key, null) ?: default
        override fun setValue(thisRef: Any, property: kotlin.reflect.KProperty<*>, value: String) = store.edit().putString(key, value).apply()
    }
}

/** Hanya bahasanya yang ditimpa. Konfigurasi yang disalin utuh akan membekukan ukuran layar, sehingga HP yang diputar atau dilipat tidak terbaca. */
fun Context.inLanguage(locale: Locale): Context = createConfigurationContext(Configuration().apply { setLocale(locale) })
