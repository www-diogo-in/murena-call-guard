package org.murenacallguard.app

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "murena_call_guard_prefs")

data class GuardSettings(
    val guardEnabled: Boolean = true,
    val blockNonContacts: Boolean = true,
    val blockPrivateNumbers: Boolean = true,
    val allowPortugueseLandlines: Boolean = false,
    val allowNonPortugueseNumbers: Boolean = false,
    val autoReplySmsEnabled: Boolean = true,
    val autoReplyMessage: String = "Olá, só aceito chamadas de contactos guardados. Por favor, envie uma mensagem a explicar o motivo da chamada.",
    val smsCooldownMinutes: Int = 60,
    val silenceNotification: Boolean = false,
    val skipCallLog: Boolean = false
)

data class BlockedCallLog(
    val timestampMillis: Long,
    val callerDisplay: String,
    val reason: String,
    val smsSent: Boolean
)

class GuardSettingsStore(private val context: Context) {
    private object Keys {
        val GUARD_ENABLED = booleanPreferencesKey("guard_enabled")
        val BLOCK_NON_CONTACTS = booleanPreferencesKey("block_non_contacts")
        val BLOCK_PRIVATE = booleanPreferencesKey("block_private")
        val ALLOW_PT_LANDLINES = booleanPreferencesKey("allow_pt_landlines")
        val ALLOW_NON_PT = booleanPreferencesKey("allow_non_pt")
        val AUTO_REPLY_SMS = booleanPreferencesKey("auto_reply_sms")
        val AUTO_REPLY_MSG = stringPreferencesKey("auto_reply_msg")
        val SMS_COOLDOWN_MIN = intPreferencesKey("sms_cooldown_min")
        val SILENCE_NOTIFICATION = booleanPreferencesKey("silence_notification")
        val SKIP_CALL_LOG = booleanPreferencesKey("skip_call_log")
        val BLOCKED_LOGS_JSON = stringPreferencesKey("blocked_logs_json")
        val SMS_SENT_TIMESTAMPS_JSON = stringPreferencesKey("sms_sent_timestamps_json")
    }

    val settingsFlow: Flow<GuardSettings> = context.dataStore.data.map { prefs ->
        GuardSettings(
            guardEnabled = prefs[Keys.GUARD_ENABLED] ?: true,
            blockNonContacts = prefs[Keys.BLOCK_NON_CONTACTS] ?: true,
            blockPrivateNumbers = prefs[Keys.BLOCK_PRIVATE] ?: true,
            allowPortugueseLandlines = prefs[Keys.ALLOW_PT_LANDLINES] ?: false,
            allowNonPortugueseNumbers = prefs[Keys.ALLOW_NON_PT] ?: false,
            autoReplySmsEnabled = prefs[Keys.AUTO_REPLY_SMS] ?: true,
            autoReplyMessage = prefs[Keys.AUTO_REPLY_MSG]
                ?: "Olá, só aceito chamadas de contactos guardados. Por favor, envie uma mensagem a explicar o motivo da chamada.",
            smsCooldownMinutes = prefs[Keys.SMS_COOLDOWN_MIN] ?: 60,
            silenceNotification = prefs[Keys.SILENCE_NOTIFICATION] ?: false,
            skipCallLog = prefs[Keys.SKIP_CALL_LOG] ?: false
        )
    }

    val logsFlow: Flow<List<BlockedCallLog>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.BLOCKED_LOGS_JSON] ?: "[]"
        runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        BlockedCallLog(
                            timestampMillis = obj.optLong("ts", 0L),
                            callerDisplay = obj.optString("caller", "Unknown"),
                            reason = obj.optString("reason", ""),
                            smsSent = obj.optBoolean("sms", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun getSnapshot(): GuardSettings = settingsFlow.first()

    suspend fun setGuardEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GUARD_ENABLED] = enabled }
    }

    suspend fun setBlockNonContacts(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BLOCK_NON_CONTACTS] = enabled }
    }

    suspend fun setBlockPrivateNumbers(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BLOCK_PRIVATE] = enabled }
    }

    suspend fun setAllowPortugueseLandlines(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ALLOW_PT_LANDLINES] = enabled }
    }

    suspend fun setAllowNonPortugueseNumbers(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ALLOW_NON_PT] = enabled }
    }

    suspend fun setAutoReplySmsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_REPLY_SMS] = enabled }
    }

    suspend fun setAutoReplyMessage(message: String) {
        context.dataStore.edit { it[Keys.AUTO_REPLY_MSG] = message.trim() }
    }

    suspend fun setSmsCooldownMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.SMS_COOLDOWN_MIN] = minutes.coerceAtLeast(0) }
    }

    suspend fun setSilenceNotification(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SILENCE_NOTIFICATION] = enabled }
    }

    suspend fun setSkipCallLog(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SKIP_CALL_LOG] = enabled }
    }

    suspend fun shouldSendSmsNow(phoneNumber: String, cooldownMinutes: Int): Boolean {
        if (cooldownMinutes <= 0) return true
        val raw = context.dataStore.data.first()[Keys.SMS_SENT_TIMESTAMPS_JSON] ?: "{}"
        val lastSent = runCatching { JSONObject(raw).optLong(phoneNumber, 0L) }.getOrDefault(0L)
        val elapsedMs = System.currentTimeMillis() - lastSent
        return elapsedMs >= cooldownMinutes * 60_000L
    }

    suspend fun recordSmsSent(phoneNumber: String) {
        context.dataStore.edit { prefs ->
            val map = runCatching {
                JSONObject(prefs[Keys.SMS_SENT_TIMESTAMPS_JSON] ?: "{}")
            }.getOrElse { JSONObject() }
            map.put(phoneNumber, System.currentTimeMillis())
            prefs[Keys.SMS_SENT_TIMESTAMPS_JSON] = map.toString()
        }
    }

    suspend fun appendLog(entry: BlockedCallLog) {
        context.dataStore.edit { prefs ->
            val existing = runCatching {
                JSONArray(prefs[Keys.BLOCKED_LOGS_JSON] ?: "[]")
            }.getOrElse { JSONArray() }

            val updated = JSONArray()
            updated.put(
                JSONObject().apply {
                    put("ts", entry.timestampMillis)
                    put("caller", entry.callerDisplay)
                    put("reason", entry.reason)
                    put("sms", entry.smsSent)
                }
            )
            for (i in 0 until minOf(existing.length(), 49)) {
                updated.put(existing.get(i))
            }
            prefs[Keys.BLOCKED_LOGS_JSON] = updated.toString()
        }
    }

    suspend fun clearLogs() {
        context.dataStore.edit { it[Keys.BLOCKED_LOGS_JSON] = "[]" }
    }
}
