package com.klei.gallery.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class LabFlags(
    val unlocked: Boolean = false,
    val filmstrip: Boolean = true,
    val nesting: Boolean = true,
    val techOverlay: Boolean = false,
)

/** Settings kept in Keystore-backed encrypted preferences: the hidden Gallery Labs state and its toggles. */
@Singleton
class SecureStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        "klei_secure",
        MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
        context,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    private fun read() = LabFlags(
        unlocked = prefs.getBoolean(UNLOCKED, false),
        filmstrip = prefs.getBoolean(FILMSTRIP, true),
        nesting = prefs.getBoolean(NESTING, true),
        techOverlay = prefs.getBoolean(TECH, false),
    )

    private val _labs = MutableStateFlow(read())
    val labs: StateFlow<LabFlags> = _labs

    fun set(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
        _labs.value = read()
    }

    companion object {
        const val UNLOCKED = "labs_unlocked"
        const val FILMSTRIP = "labs_filmstrip"
        const val NESTING = "labs_nesting"
        const val TECH = "labs_tech"
    }
}
