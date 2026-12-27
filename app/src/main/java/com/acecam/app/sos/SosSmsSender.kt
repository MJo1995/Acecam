package com.acecam.app.sos

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

sealed class SmsSendResult {
    data object Sent : SmsSendResult()
    data object PermissionMissing : SmsSendResult()
    data object InvalidPhone : SmsSendResult()
    data object NoDefaultSim : SmsSendResult()
    data object NoService : SmsSendResult()
    data class Failed(val reason: String, val errorCode: Int? = null) : SmsSendResult()
}

data class SmsSequenceResult(
    val primaryResult: SmsSendResult,
    val results: List<SmsSendResult>
) {
    val isPrimarySent: Boolean get() = primaryResult is SmsSendResult.Sent
}

/**
 * Dual-SIM aware, verified background SMS dispatcher with:
 * - Real modem `sentIntent` confirmation (detects Dual-SIM `noDefault`, `NO_SERVICE`, carrier errors)
 * - Safe `divideMessage` fallback against OEM `SecurityException` bugs
 * - Ordered carrier-safe multi-step dispatch: URL-free SMS #1 (user SOS), then SMS #2 (GPS + Maps guide),
 *   and optional SMS #3 (pure-ASCII map link) with 3s spacing
 */
object SosSmsSender {

    const val DEFAULT_SEQUENCE_DELAY_MS = 3_000L

    private val requestCounter = AtomicInteger(1000)

    fun hasSmsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Returns true on multi-SIM phones where the user has NOT selected a default SMS SIM ("Ask every time").
     * Requires ZERO additional permissions.
     */
    fun isDualSimWithoutDefaultSmsSim(context: Context): Boolean {
        return runCatching {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                ?: return@runCatching false
            val simSlots = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                tm.activeModemCount
            } else {
                @Suppress("DEPRECATION")
                tm.phoneCount
            }
            if (simSlots < 2) return@runCatching false
            SubscriptionManager.getDefaultSmsSubscriptionId() == SubscriptionManager.INVALID_SUBSCRIPTION_ID
        }.getOrDefault(false)
    }

    /**
     * Sends an SMS and awaits the modem/SMSC `sentIntent` callback up to [timeoutMs].
     */
    suspend fun sendSmsVerified(
        context: Context,
        rawPhone: String,
        message: String,
        timeoutMs: Long = 10_000L,
        isSos: Boolean = true
    ): SmsSendResult {
        val appCtx = context.applicationContext
        if (!hasSmsPermission(appCtx)) return SmsSendResult.PermissionMissing
        val phone = SosPhoneFormatter.normalizePhone(rawPhone)
        if (phone.isEmpty()) return SmsSendResult.InvalidPhone
        if (message.isBlank()) return SmsSendResult.Failed("Empty message")

        val smsManager = resolveSmsManager(appCtx)
            ?: return SmsSendResult.Failed("SMS service unavailable")
        val parts = safeDivideMessage(smsManager, message)
        if (parts.isEmpty()) return SmsSendResult.Failed("Empty message parts")
        if (!SmsBurstGuard.tryAcquire(appCtx, parts.size, isSos = isSos)) {
            return SmsSendResult.Failed("SMS_BURST_LIMIT")
        }

        val sendId = requestCounter.incrementAndGet()
        val action = "${appCtx.packageName}.SMS_SENT_$sendId"
        val completion = CompletableDeferred<SmsSendResult>()
        val remainingParts = AtomicInteger(parts.size)
        var firstFailure: SmsSendResult? = null

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val result = mapSentBroadcastResult(resultCode, intent)
                if (result !is SmsSendResult.Sent && firstFailure == null) {
                    firstFailure = result
                }
                if (remainingParts.decrementAndGet() <= 0) {
                    completion.complete(firstFailure ?: SmsSendResult.Sent)
                }
            }
        }

        return try {
            ContextCompat.registerReceiver(
                appCtx,
                receiver,
                IntentFilter(action),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )

            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_MUTABLE
                } else {
                    0
                }

            if (parts.size == 1) {
                val sentIntent = Intent(action).setPackage(appCtx.packageName)
                val sentPi = PendingIntent.getBroadcast(appCtx, sendId, sentIntent, flags)
                smsManager.sendTextMessage(phone, null, parts[0], sentPi, null)
            } else {
                val sentIntents = ArrayList<PendingIntent>(parts.size)
                for (index in parts.indices) {
                    val sentIntent = Intent(action)
                        .setPackage(appCtx.packageName)
                        .putExtra("part_index", index)
                    val partReqCode = sendId * 10 + index
                    sentIntents.add(PendingIntent.getBroadcast(appCtx, partReqCode, sentIntent, flags))
                }
                smsManager.sendMultipartTextMessage(phone, null, parts, sentIntents, null)
            }

            // If modem takes > timeoutMs to ACK, assume submitted so SOS flow never stalls indefinitely
            withTimeoutOrNull(timeoutMs) { completion.await() } ?: SmsSendResult.Sent
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: SecurityException) {
            SmsSendResult.PermissionMissing
        } catch (e: Exception) {
            SmsSendResult.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            runCatching { appCtx.unregisterReceiver(receiver) }
        }
    }

    /**
     * Sends an ordered sequence of independent single-part SMS messages with a carrier-safe
     * delay between each message (default 2.5s):
     * - SMS #1: User's URL-free SOS message (<= 70 chars)
     * - SMS #2: Self-explanatory GPS coordinates + Google Maps paste guide (when GPS available)
     * - SMS #3 (optional): Pure-ASCII Google Maps link (only when smsIncludeMapLink == true)
     */
    suspend fun sendSosSmsSequence(
        context: Context,
        rawPhone: String,
        messages: List<String>,
        delayBetweenMs: Long = DEFAULT_SEQUENCE_DELAY_MS,
        isSos: Boolean = true
    ): SmsSequenceResult {
        val nonBlank = messages.map { it.trim() }.filter { it.isNotEmpty() }
        if (nonBlank.isEmpty()) {
            val emptyFailure = SmsSendResult.Failed("Empty message")
            return SmsSequenceResult(primaryResult = emptyFailure, results = listOf(emptyFailure))
        }

        val results = ArrayList<SmsSendResult>(nonBlank.size)
        val firstRes = sendSmsVerified(context, rawPhone, nonBlank[0], isSos = isSos)
        results.add(firstRes)
        if (firstRes !is SmsSendResult.Sent || nonBlank.size == 1) {
            return SmsSequenceResult(primaryResult = firstRes, results = results)
        }

        for (index in 1 until nonBlank.size) {
            delay(delayBetweenMs)
            val nextRes = sendSmsVerified(context, rawPhone, nonBlank[index], isSos = isSos)
            results.add(nextRes)
        }
        return SmsSequenceResult(primaryResult = firstRes, results = results)
    }

    /**
     * Dispatches [messages] cleanly across 1 or more deduplicated emergency contacts.
     * Interleaves by message index (SMS #1 -> Contact 1, then Contact 2; then SMS #2 -> Contact 1,
     * then Contact 2) with carrier-safe spacing so all contacts get the urgent alert right away.
     */
    suspend fun sendSosSmsToRecipients(
        context: Context,
        rawPhones: List<String>,
        messages: List<String>,
        delayBetweenMs: Long = DEFAULT_SEQUENCE_DELAY_MS,
        isSos: Boolean = true
    ): SmsSequenceResult {
        val recipients = SosPhoneFormatter.resolveDistinctPhones(*rawPhones.toTypedArray())
        if (recipients.isEmpty()) {
            val invalid = SmsSendResult.InvalidPhone
            return SmsSequenceResult(primaryResult = invalid, results = listOf(invalid))
        }
        if (recipients.size == 1) {
            return sendSosSmsSequence(context, recipients[0], messages, delayBetweenMs, isSos = isSos)
        }

        val nonBlank = messages.map { it.trim() }.filter { it.isNotEmpty() }
        if (nonBlank.isEmpty()) {
            val emptyFailure = SmsSendResult.Failed("Empty message")
            return SmsSequenceResult(primaryResult = emptyFailure, results = listOf(emptyFailure))
        }

        // With 2 contacts, 1.5s between different recipients still guarantees >= 3.0s between
        // consecutive messages to the SAME recipient (0s P1, 1.5s P2, 3.0s P1, 4.5s P2).
        val stepDelayMs = (delayBetweenMs / recipients.size).coerceAtLeast(1_500L)
        val results = ArrayList<SmsSendResult>(nonBlank.size * recipients.size)
        var firstSuccess: SmsSendResult? = null
        var firstFailure: SmsSendResult? = null
        var isFirstTransmission = true

        for (msg in nonBlank) {
            var anySentThisStep = false
            for (phone in recipients) {
                if (!isFirstTransmission) {
                    delay(stepDelayMs)
                }
                isFirstTransmission = false
                val res = sendSmsVerified(context, phone, msg, isSos = isSos)
                results.add(res)
                if (res is SmsSendResult.Sent) {
                    anySentThisStep = true
                    if (firstSuccess == null) firstSuccess = res
                } else if (firstFailure == null) {
                    firstFailure = res
                }
                // Stop early on modem-level blockers (no permission / no default SIM / airplane mode)
                if (res is SmsSendResult.PermissionMissing ||
                    res is SmsSendResult.NoDefaultSim ||
                    res is SmsSendResult.NoService
                ) {
                    return SmsSequenceResult(primaryResult = firstSuccess ?: res, results = results)
                }
            }
            if (!anySentThisStep) {
                break
            }
        }

        return SmsSequenceResult(
            primaryResult = firstSuccess ?: firstFailure ?: SmsSendResult.Failed("Unknown error"),
            results = results
        )
    }

    internal fun mapSentBroadcastResult(resultCode: Int, intent: Intent?): SmsSendResult {
        return when (resultCode) {
            Activity.RESULT_OK -> SmsSendResult.Sent
            SmsManager.RESULT_ERROR_NO_SERVICE,
            SmsManager.RESULT_ERROR_RADIO_OFF -> SmsSendResult.NoService
            SmsManager.RESULT_ERROR_GENERIC_FAILURE -> {
                val noDefault = intent?.getBooleanExtra("noDefault", false) == true
                if (noDefault) {
                    SmsSendResult.NoDefaultSim
                } else {
                    val errCode = intent?.getIntExtra("errorCode", -1)?.takeIf { it >= 0 }
                    val detail = if (errCode != null) "GENERIC_FAILURE ($errCode)" else "GENERIC_FAILURE"
                    SmsSendResult.Failed(detail, errCode)
                }
            }
            SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> SmsSendResult.Failed("LIMIT_EXCEEDED", resultCode)
            SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED -> SmsSendResult.Failed("SHORT_CODE_BLOCKED", resultCode)
            SmsManager.RESULT_ERROR_NULL_PDU -> SmsSendResult.Failed("NULL_PDU", resultCode)
            else -> {
                val noDefault = intent?.getBooleanExtra("noDefault", false) == true
                if (noDefault) {
                    SmsSendResult.NoDefaultSim
                } else {
                    SmsSendResult.Failed("ERROR_$resultCode", resultCode)
                }
            }
        }
    }

    /**
     * Guarded wrapper around `SmsManager.divideMessage` (protects against known OEM SecurityExceptions
     * when `READ_PHONE_STATE` is not held).
     */
    private fun safeDivideMessage(smsManager: SmsManager, message: String): ArrayList<String> {
        val divided = runCatching { smsManager.divideMessage(message) }.getOrNull()
        if (!divided.isNullOrEmpty()) {
            return divided
        }
        return fallbackSplitSms(message)
    }

    /**
     * Pure encoding-aware SMS chunker used as fallback if `divideMessage()` fails on an OEM ROM.
     * Uses 160/153 chars for basic ASCII/GSM-7 messages and 70/67 chars for Unicode (Arabic/UCS-2).
     */
    internal fun fallbackSplitSms(message: String): ArrayList<String> {
        if (message.isEmpty()) return arrayListOf()
        val isBasicAscii = message.all { it.code in 0x0A..0x7E }
        val singleLimit = if (isBasicAscii) 160 else 70
        val multiLimit = if (isBasicAscii) 153 else 67
        if (message.length <= singleLimit) {
            return arrayListOf(message)
        }
        val parts = ArrayList<String>()
        var idx = 0
        while (idx < message.length) {
            val end = (idx + multiLimit).coerceAtMost(message.length)
            parts.add(message.substring(idx, end))
            idx = end
        }
        return parts
    }

    private fun resolveSmsManager(context: Context): SmsManager? {
        val smsSubId = runCatching {
            SubscriptionManager.getDefaultSmsSubscriptionId()
        }.getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)

        val resolvedSubId = if (smsSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            smsSubId
        } else {
            runCatching {
                SubscriptionManager.getDefaultSubscriptionId()
            }.getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)
        }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val base = context.getSystemService(SmsManager::class.java)
            if (base != null && resolvedSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                runCatching { base.createForSubscriptionId(resolvedSubId) }.getOrDefault(base)
            } else {
                base
            }
        } else {
            @Suppress("DEPRECATION")
            if (resolvedSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                runCatching { SmsManager.getSmsManagerForSubscriptionId(resolvedSubId) }
                    .getOrDefault(SmsManager.getDefault())
            } else {
                SmsManager.getDefault()
            }
        }
    }
}
