package com.darwishtech.caller

import kotlinx.coroutines.delay

/** Why the server gave no answer about a caller. */
enum class Failure { OFFLINE, SERVER, SIGNED_OUT, LIMIT }

/**
 * Asks who is calling, and asks again while [ringing]: a phone that was asleep often needs a few
 * seconds to get back online, so the first request fails although nothing is wrong.
 * Returns null when no answer came. [onFailure] is told about every failed try.
 */
suspend fun lookupWhileRinging(
    api: Api,
    number: String,
    ringing: () -> Boolean,
    beforeTry: () -> Unit = {},
    onFailure: (Failure) -> Unit = {},
): Caller? {
    var wait = 500L
    while (true) {
        beforeTry()
        val failure = try {
            return api.lookup(number, duringCall = true)
        } catch (e: ApiException) {
            when {
                e.status == 0 -> Failure.OFFLINE
                e.status == 401 || e.status == 403 -> Failure.SIGNED_OUT
                e.status == 429 -> Failure.LIMIT
                else -> Failure.SERVER
            }
        }
        onFailure(failure)
        if (failure == Failure.SIGNED_OUT || failure == Failure.LIMIT) return null
        delay(wait)
        if (!ringing()) return null
        wait = (wait * 2).coerceAtMost(3_000)
    }
}
