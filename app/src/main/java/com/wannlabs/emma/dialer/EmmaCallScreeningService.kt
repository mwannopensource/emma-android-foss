package com.wannlabs.emma.dialer

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.Connection
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.ScreenedCallRecord
import java.util.UUID

/**
 * Android System Call Screening & Caller ID Service (ROLE_CALL_SCREENING).
 * Runs before the phone even rings: blocks spam/blocked numbers immediately,
 * silences & queues Emma AI Auto-Screening for unknown callers when enabled,
 * and logs every screened/blocked decision in CallScreeningStore.
 */
class EmmaCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.callDirection != Call.Details.DIRECTION_INCOMING
        ) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val container = EmmaApp.containerOf(applicationContext)
        val rawNumber = callDetails.handle?.schemeSpecificPart.orEmpty()
        val resolvedName = container.commsReader.resolveContactName(rawNumber)
        val isKnown = resolvedName.isNotBlank() && !CallScreeningEngine.numbersMatch(resolvedName, rawNumber)

        val stir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            when (callDetails.callerNumberVerificationStatus) {
                Connection.VERIFICATION_STATUS_PASSED -> "passed"
                Connection.VERIFICATION_STATUS_FAILED -> "failed"
                else -> "unverified"
            }
        } else {
            "unverified"
        }

        val store = container.callScreeningStore
        val blocked = store.blockedNumbers.value.toMutableList()
        if (rawNumber.isNotBlank() && store.isBlocked(rawNumber) && !blocked.contains(rawNumber)) {
            blocked.add(rawNumber)
        }

        val decision = CallScreeningEngine.evaluateIncomingCall(
            rawNumber = rawNumber,
            isKnownContact = isKnown,
            stirVerification = stir,
            mode = store.mode.value,
            blockedNumbers = blocked,
            vipNumbers = store.vipNumbers.value
        )

        CallManager.registerPreScreeningResult(rawNumber, decision)

        val responseBuilder = CallResponse.Builder()
        when (decision.action) {
            ScreeningAction.BLOCK_REJECT -> {
                responseBuilder
                    .setDisallowCall(true)
                    .setRejectCall(true)
                    .setSkipCallLog(false)
                    .setSkipNotification(true)
                store.recordScreenedCall(
                    ScreenedCallRecord(
                        id = UUID.randomUUID().toString(),
                        number = rawNumber.ifBlank { "Private Number" },
                        contactName = resolvedName.ifBlank { rawNumber.ifBlank { "Private Number" } },
                        timestampMs = System.currentTimeMillis(),
                        verdict = decision.verdict,
                        summary = decision.reason,
                        actionTaken = "blocked",
                        stirVerification = stir,
                        riskScore = decision.riskScore
                    )
                )
            }

            ScreeningAction.SILENCE_AND_AUTO_SCREEN -> {
                responseBuilder
                    .setDisallowCall(false)
                    .setRejectCall(false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    responseBuilder.setSilenceCall(true)
                }
            }

            ScreeningAction.ALLOW, ScreeningAction.ALLOW_WITH_SCREEN_BUTTON -> {
                responseBuilder
                    .setDisallowCall(false)
                    .setRejectCall(false)
            }
        }

        respondToCall(callDetails, responseBuilder.build())
    }
}
