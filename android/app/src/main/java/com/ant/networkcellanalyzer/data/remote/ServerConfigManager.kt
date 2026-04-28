package com.ant.networkcellanalyzer.data.remote

import android.content.Context
import com.ant.networkcellanalyzer.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ServerConfigManager @Inject constructor(@ApplicationContext private val context: Context) {

    private val prefs = context.getSharedPreferences("server_config", Context.MODE_PRIVATE)

    var baseUrl: String
        get() = prefs.getString(KEY_BASE_URL, BuildConfig.SERVER_BASE_URL) ?: BuildConfig.SERVER_BASE_URL
        set(value) {
            val normalised = value.trim().trimEnd('/') + "/"
            prefs.edit().putString(KEY_BASE_URL, normalised).apply()
        }

    fun reset() {
        prefs.edit().remove(KEY_BASE_URL).apply()
    }

    companion object {
        private const val KEY_BASE_URL = "base_url"
    }
}
