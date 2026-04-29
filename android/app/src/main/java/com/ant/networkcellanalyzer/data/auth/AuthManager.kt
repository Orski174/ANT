package com.ant.networkcellanalyzer.data.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton

private const val PREFS_FILE = "ant_secure_prefs"

@Singleton
class AuthManager @Inject constructor(@ApplicationContext private val context: Context) {

    private val prefs: SharedPreferences by lazy { openOrRecreate() }

    private fun openOrRecreate(): SharedPreferences {
        return try {
            createEncryptedPrefs()
        } catch (_: GeneralSecurityException) {
            // AEAD tag verification failed — prefs were encrypted with a different key
            // (e.g. app reinstalled with a new signing key). Delete and start fresh;
            // the user will simply need to log in again.
            deletePrefsFile()
            createEncryptedPrefs()
        } catch (_: IOException) {
            deletePrefsFile()
            createEncryptedPrefs()
        }
    }

    private fun deletePrefsFile() {
        File(context.filesDir.parent, "shared_prefs/$PREFS_FILE.xml").delete()
    }

    private fun createEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            PREFS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    var token: String?
        get() = prefs.getString(KEY_TOKEN, null)
        set(value) = if (value != null) prefs.edit().putString(KEY_TOKEN, value).apply()
                     else prefs.edit().remove(KEY_TOKEN).apply()

    val isLoggedIn: Boolean get() = token != null

    fun logout() { token = null }

    companion object {
        private const val KEY_TOKEN = "auth_token"
    }
}
