package com.darwishtech.caller

import android.telecom.Call
import android.telecom.CallScreeningService

class CallerService : CallScreeningService() {
    override fun onScreenCall(call: Call.Details) {
        // Hidden numbers arrive without a handle.
        val number = call.handle?.takeIf { it.scheme == "tel" }?.schemeSpecificPart?.takeIf { it.isNotBlank() }
        val incoming = call.callDirection == Call.Details.DIRECTION_INCOMING
        val app = application as CallerApp
        val blocked = incoming && number != null && app.isBlocked(number)

        // Answered before the lookup, so the phone never waits for the network to start ringing.
        respondToCall(call, CallResponse.Builder().setDisallowCall(blocked).setRejectCall(blocked).setSkipNotification(blocked).build())
        if (incoming && number != null && !blocked) app.onIncomingCall(number)
    }
}
