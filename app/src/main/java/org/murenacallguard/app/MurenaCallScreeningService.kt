package org.murenacallguard.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MurenaCallScreeningService : CallScreeningService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onScreenCall(callDetails: Call.Details) {
        if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val store = GuardSettingsStore(applicationContext)

        serviceScope.launch {
            val settings = store.getSnapshot()
            if (!settings.guardEnabled) {
                respondToCall(callDetails, CallResponse.Builder().build())
                return@launch
            }

            val rawNumber = callDetails.handle?.schemeSpecificPart
                ?.substringBefore(";")
                ?.trim()
                .orEmpty()
            val presentation = callDetails.handlePresentation
            val isPrivate = rawNumber.isEmpty() || presentation != TelecomManager.PRESENTATION_ALLOWED

            val isException = !isPrivate && (
                (settings.allowPortugueseLandlines && isPortugueseLandline(rawNumber)) ||
                    (settings.allowNonPortugueseNumbers && isNonPortugueseNumber(rawNumber))
                )

            val blockReason: String? = when {
                isPrivate && settings.blockPrivateNumbers -> "Private / hidden number"
                isException -> null
                !isPrivate && settings.blockNonContacts && !ContactsHelper.isNumberInContacts(applicationContext, rawNumber) ->
                    "Not in contacts"
                else -> null
            }

            if (blockReason == null) {
                respondToCall(callDetails, CallResponse.Builder().build())
                return@launch
            }

            val rejectResponse = CallResponse.Builder()
                .setDisallowCall(true)
                .setRejectCall(true)
                .setSkipCallLog(settings.skipCallLog)
                .setSkipNotification(settings.silenceNotification)
                .build()
            respondToCall(callDetails, rejectResponse)

            var smsSent = false
            if (!isPrivate && settings.autoReplySmsEnabled && settings.autoReplyMessage.isNotBlank()) {
                val hasSmsPermission = ContextCompat.checkSelfPermission(
                    applicationContext,
                    Manifest.permission.SEND_SMS
                ) == PackageManager.PERMISSION_GRANTED

                if (hasSmsPermission && store.shouldSendSmsNow(rawNumber, settings.smsCooldownMinutes)) {
                    smsSent = sendSmsReply(rawNumber, settings.autoReplyMessage)
                    if (smsSent) {
                        store.recordSmsSent(rawNumber)
                    }
                }
            }

            store.appendLog(
                BlockedCallLog(
                    timestampMillis = System.currentTimeMillis(),
                    callerDisplay = if (isPrivate) "Private / Hidden" else rawNumber,
                    reason = blockReason,
                    smsSent = smsSent
                )
            )
        }
    }

    private fun sendSmsReply(phoneNumber: String, message: String): Boolean {
        return runCatching {
            val smsManager = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                applicationContext.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }) ?: return false
            val parts = smsManager.divideMessage(message)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(phoneNumber, null, message, null, null)
            }
            true
        }.getOrDefault(false)
    }

    private fun normalizePhone(raw: String): String {
        return raw.replace(Regex("""[\s\-().]"""), "")
    }

    private fun isPortugueseLandline(raw: String): Boolean {
        val n = normalizePhone(raw)
        return n.startsWith("+3512") ||
            n.startsWith("003512") ||
            (n.startsWith("2") && n.length == 9 && n.all { it.isDigit() })
    }

    private fun isNonPortugueseNumber(raw: String): Boolean {
        val n = normalizePhone(raw)
        return when {
            n.startsWith("+") -> !n.startsWith("+351")
            n.startsWith("00") -> !n.startsWith("00351")
            else -> false
        }
    }
}
