package com.smartir.remote.data.repo

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore("settings")

data class AppSettings(
    val theme: Int = 0, val haptic: Boolean = true, val volumeKeys: Boolean = true, val keepScreenOn: Boolean = true,
)

/** Interrupted scan, restored after app/process restart. */
data class ScanSession(
    val category: String, val command: String, val delayMs: Long,
    /** the last profile that was tested; its position is looked up again because the list can change */
    val profileId: String, val index: Int, val includeRelated: Boolean, val allowPower: Boolean, val brand: String,
)

@Singleton
class SettingsStore @Inject constructor(@ApplicationContext private val ctx: Context) {
    private object K {
        val theme = intPreferencesKey("theme")
        val haptic = booleanPreferencesKey("haptic")
        val delay = longPreferencesKey("scan_delay_v3")
        val seedSig = stringPreferencesKey("seed_sig")
        val volKeys = booleanPreferencesKey("vol_keys")
        val keepOn = booleanPreferencesKey("keep_on")
        val onboarded = booleanPreferencesKey("onboarded")
        val sCat = stringPreferencesKey("s_cat")
        val sCmd = stringPreferencesKey("s_cmd")
        val sDelay = longPreferencesKey("s_delay")
        val sPid = stringPreferencesKey("s_pid")
        val sIdx = intPreferencesKey("s_idx")
        val sRel = booleanPreferencesKey("s_rel")
        val sPower = booleanPreferencesKey("s_power")
        val sBrand = stringPreferencesKey("s_brand")
    }

    val settings: Flow<AppSettings> = ctx.dataStore.data.map {
        AppSettings(it[K.theme] ?: 0, it[K.haptic] ?: true, it[K.volKeys] ?: true, it[K.keepOn] ?: true)
    }
    val onboarded: Flow<Boolean> = ctx.dataStore.data.map { it[K.onboarded] ?: false }

    suspend fun setTheme(v: Int) { ctx.dataStore.edit { it[K.theme] = v } }
    suspend fun setHaptic(v: Boolean) { ctx.dataStore.edit { it[K.haptic] = v } }
    suspend fun setOnboarded() { ctx.dataStore.edit { it[K.onboarded] = true } }
    suspend fun setVolumeKeys(v: Boolean) { ctx.dataStore.edit { it[K.volKeys] = v } }
    suspend fun setKeepOn(v: Boolean) { ctx.dataStore.edit { it[K.keepOn] = v } }

    /** Scan speed of ordinary devices; air conditioners always start with their own slower value. */
    suspend fun scanDelay(): Long? = ctx.dataStore.data.first()[K.delay]
    suspend fun setScanDelay(v: Long) { ctx.dataStore.edit { it[K.delay] = v } }

    suspend fun seedSignature(): String? = ctx.dataStore.data.first()[K.seedSig]
    suspend fun setSeedSignature(v: String) { ctx.dataStore.edit { it[K.seedSig] = v } }

    suspend fun session(): ScanSession? {
        val p = ctx.dataStore.data.first()
        return ScanSession(
            category = p[K.sCat] ?: return null, command = p[K.sCmd] ?: return null, delayMs = p[K.sDelay] ?: return null,
            profileId = p[K.sPid] ?: return null, index = p[K.sIdx] ?: return null, includeRelated = p[K.sRel] ?: true,
            allowPower = p[K.sPower] ?: false, brand = p[K.sBrand].orEmpty(),
        )
    }

    suspend fun saveSession(s: ScanSession) {
        ctx.dataStore.edit {
            it[K.sCat] = s.category; it[K.sCmd] = s.command; it[K.sDelay] = s.delayMs; it[K.sPid] = s.profileId
            it[K.sIdx] = s.index; it[K.sRel] = s.includeRelated; it[K.sPower] = s.allowPower; it[K.sBrand] = s.brand
        }
    }

    suspend fun clearSession() { ctx.dataStore.edit { it.remove(K.sPid) } }
}
