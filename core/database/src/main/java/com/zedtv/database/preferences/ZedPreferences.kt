package com.zedtv.database.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.zedDataStore: DataStore<Preferences> by preferencesDataStore(name = "zedtv_prefs")

data class ZedAppSettings(
  val deviceId: String = "",
  val deviceName: String = "",
  val defaultPort: Int = 8765,
  val autoReconnect: Boolean = true,
  val hapticFeedback: Boolean = true,
  val allowClipboardSync: Boolean = true,
  val screenShareAudio: Boolean = false,
  val requirePinOnNewPair: Boolean = true,
  val hideIpOnDashboard: Boolean = false,
  val autoStartReceiver: Boolean = true,
  val lastTvId: String = ""
)

class ZedPreferences(private val context: Context) {
  private object Keys {
    val DEVICE_ID = stringPreferencesKey("device_id")
    val DEVICE_NAME = stringPreferencesKey("device_name")
    val DEFAULT_PORT = intPreferencesKey("default_port")
    val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
    val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
    val ALLOW_CLIPBOARD_SYNC = booleanPreferencesKey("allow_clipboard_sync")
    val SCREEN_SHARE_AUDIO = booleanPreferencesKey("screen_share_audio")
    val REQUIRE_PIN_NEW_PAIR = booleanPreferencesKey("require_pin_new_pair")
    val HIDE_IP_ON_DASHBOARD = booleanPreferencesKey("hide_ip_on_dashboard")
    val AUTO_START_RECEIVER = booleanPreferencesKey("auto_start_receiver")
    val LAST_TV_ID = stringPreferencesKey("last_tv_id")
  }

  val settings: Flow<ZedAppSettings> = context.zedDataStore.data.map { prefs ->
    ZedAppSettings(
      deviceId = prefs[Keys.DEVICE_ID] ?: "",
      deviceName = prefs[Keys.DEVICE_NAME] ?: "",
      defaultPort = prefs[Keys.DEFAULT_PORT] ?: 8765,
      autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
      hapticFeedback = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
      allowClipboardSync = prefs[Keys.ALLOW_CLIPBOARD_SYNC] ?: true,
      screenShareAudio = prefs[Keys.SCREEN_SHARE_AUDIO] ?: false,
      requirePinOnNewPair = prefs[Keys.REQUIRE_PIN_NEW_PAIR] ?: true,
      hideIpOnDashboard = prefs[Keys.HIDE_IP_ON_DASHBOARD] ?: false,
      autoStartReceiver = prefs[Keys.AUTO_START_RECEIVER] ?: true,
      lastTvId = prefs[Keys.LAST_TV_ID] ?: ""
    )
  }

  suspend fun ensureDeviceIdentity(defaultName: String): Pair<String, String> {
    val current = context.zedDataStore.data.first()
    val id = current[Keys.DEVICE_ID]?.takeIf { it.isNotBlank() }
      ?: UUID.randomUUID().toString().replace("-", "").take(24)
    val name = current[Keys.DEVICE_NAME]?.takeIf { it.isNotBlank() } ?: defaultName
    if (current[Keys.DEVICE_ID].isNullOrBlank() || current[Keys.DEVICE_NAME].isNullOrBlank()) {
      context.zedDataStore.edit { prefs ->
        prefs[Keys.DEVICE_ID] = id
        prefs[Keys.DEVICE_NAME] = name
      }
    }
    return id to name
  }

  suspend fun setDeviceName(name: String) {
    context.zedDataStore.edit { it[Keys.DEVICE_NAME] = name.trim().take(48) }
  }

  suspend fun setDefaultPort(port: Int) {
    if (port in 1024..65535) {
      context.zedDataStore.edit { it[Keys.DEFAULT_PORT] = port }
    }
  }

  suspend fun setAutoReconnect(enabled: Boolean) {
    context.zedDataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
  }

  suspend fun setHapticFeedback(enabled: Boolean) {
    context.zedDataStore.edit { it[Keys.HAPTIC_FEEDBACK] = enabled }
  }

  suspend fun setAllowClipboardSync(enabled: Boolean) {
    context.zedDataStore.edit { it[Keys.ALLOW_CLIPBOARD_SYNC] = enabled }
  }

  suspend fun setScreenShareAudio(enabled: Boolean) {
    context.zedDataStore.edit { it[Keys.SCREEN_SHARE_AUDIO] = enabled }
  }

  suspend fun setRequirePinOnNewPair(enabled: Boolean) {
    context.zedDataStore.edit { it[Keys.REQUIRE_PIN_NEW_PAIR] = enabled }
  }

  suspend fun setHideIpOnDashboard(enabled: Boolean) {
    context.zedDataStore.edit { it[Keys.HIDE_IP_ON_DASHBOARD] = enabled }
  }

  suspend fun setAutoStartReceiver(enabled: Boolean) {
    context.zedDataStore.edit { it[Keys.AUTO_START_RECEIVER] = enabled }
  }

  suspend fun setLastTvId(tvId: String) {
    context.zedDataStore.edit { it[Keys.LAST_TV_ID] = tvId }
  }
}
