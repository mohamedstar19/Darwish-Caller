package com.darwishtech.caller

import android.telecom.Call
import android.telecom.CallScreeningService
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class CallerService : CallScreeningService() {
    override fun onScreenCall(call: Call.Details) {
        // Hidden numbers arrive without a handle.
        val handle = call.handle
        val number = handle?.schemeSpecificPart.orEmpty()
        val app = application as CallerApp
        fun respond(block: Boolean) = respondToCall(call, CallResponse.Builder().setDisallowCall(block).setRejectCall(block).setSkipNotification(block).build())
        if (call.callDirection != Call.Details.DIRECTION_INCOMING || (handle != null && handle.scheme != "tel")) return respond(false)

        // The system lets go of the app once it answers, and a sleeping phone then cuts its network.
        // So the lookup gets a head start, short enough that the ringing is never held up for long.
        val block = app.onIncomingCall(number)
        app.scope.launch {
            withTimeoutOrNull(HEAD_START_MS) { block.await() }
            block.complete(false) // Too late to block, so a lookup that is still running must not say it did.
            respond(block.await())
        }
    }

    private companion object {
        /** Android stops waiting after 5 seconds, and starting the app takes part of that. */
        const val HEAD_START_MS = 2_000L
    }
}
