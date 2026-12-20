package com.sadalisan.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

class SP<T : Any>(
    private val sp: SharedPreferences,
    private val key: String,
    private val def: T
) : ReadWriteProperty<Any?, T> {
    private val st = mutableStateOf(read())

    @Suppress("UNCHECKED_CAST")
    private fun read(): T = when (def) {
        is String -> sp.getString(key, def) as T
        is Int -> sp.getInt(key, def) as T
        is Boolean -> sp.getBoolean(key, def) as T
        else -> def
    }

    override fun getValue(thisRef: Any?, property: KProperty<*>): T = st.value

    override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
        st.value = value
        val e = sp.edit()
        when (value) {
            is String -> e.putString(key, value)
            is Int -> e.putInt(key, value)
            is Boolean -> e.putBoolean(key, value)
        }
        e.apply()
    }
}

class AppSettings(sp: SharedPreferences) {
    var appLang by SP(sp, "appLang", "ar")
    var theme by SP(sp, "theme", 0)            // 0 auto, 1 light, 2 dark
    var srcLang by SP(sp, "srcLang", "en")
    var tgtLang by SP(sp, "tgtLang", "ar")
    var fontSize by SP(sp, "fontSize", 20)
    var bgOpacity by SP(sp, "bgOpacity", 75)
    var position by SP(sp, "position", 0)      // 0 bottom, 1 top
    var textColor by SP(sp, "textColor", 0)    // 0 white, 1 cream, 2 mint
    var showOriginal by SP(sp, "showOriginal", true)
    var liveMode by SP(sp, "liveMode", true)
    var saveHistory by SP(sp, "saveHistory", true)
    var wifiOnly by SP(sp, "wifiOnly", true)
    var onboarded by SP(sp, "onboarded", false)
}

object Cfg {
    lateinit var s: AppSettings
    fun init(ctx: Context) {
        if (!::s.isInitialized) {
            s = AppSettings(ctx.applicationContext.getSharedPreferences("sada", Context.MODE_PRIVATE))
        }
    }
}

object Bus {
    var running by mutableStateOf(false)
    var stage by mutableStateOf(0)       // 0 idle, 1 loading, 2 listening
    var error by mutableStateOf("")
    var original by mutableStateOf("")
    var translated by mutableStateOf("")
    var rev by mutableStateOf(0)
    var tr by mutableStateOf("")         // "", busy, done, fail
    val progress = mutableStateMapOf<String, Int>()
}
