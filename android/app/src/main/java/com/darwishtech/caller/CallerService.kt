package com.darwishtech.caller

import android.telecom.Call
import android.telecom.CallScreeningService
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class CallerService : CallScreeningService() {
    override fun onScreenCall(call: Call.Details) {
        // Hidden numbers arrive without a handle.
        val number = call.handle?.takeIf { it.scheme == "tel" }?.schemeSpecificPart?.takeIf { it.isNotBlank() }
        val incoming = call.callDirection == Call.Details.DIRECTION_INCOMING
        val app = application as CallerApp
        val blocked = incoming && number != null && app.isBlocked(number)

        val response = CallResponse.Builder().setDisallowCall(blocked).setRejectCall(blocked).setSkipNotification(blocked).build()
        if (!incoming || number == null || blocked) return respondToCall(call, response)

        // The system lets go of the app once it answers, and a sleeping phone then cuts its network.
        // So the lookup gets a head start, short enough that the ringing is never held up for long.
        val lookup = app.onIncomingCall(number)
        app.scope.launch {
            withTimeoutOrNull(HEAD_START_MS) { lookup.join() }
            respondToCall(call, response)
        }
    }

    private companion object {
        /** Android stops waiting after 5 seconds, and starting the app takes part of that. */
        const val HEAD_START_MS = 2_000L
    }
}
