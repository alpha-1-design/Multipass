package com.multipass.lockscreen.service

import android.os.Build

import android.telecom.Call
import android.telecom.CallScreeningService
import com.multipass.lockscreen.data.FocusProfile

/**
 * No-disturb for calls. This does not pretend the phone is switched off; it
 * silences the ring while a focus session runs or while the shield is left on.
 * The call still reaches the phone and stays in the call log.
 */
class FocusCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // Call screening is Android 10+; allow the call on older devices.
            respondToCall(callDetails, CallResponse.Builder().setDisallowCall(false).build())
            return
        }

        val profile = FocusProfile(applicationContext)
        val shouldSilence = callDetails.callDirection == Call.Details.DIRECTION_INCOMING &&
            (profile.sessionActive() || profile.callShieldEnabled)

        val response = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSilenceCall(shouldSilence)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()

        respondToCall(callDetails, response)
    }
}
