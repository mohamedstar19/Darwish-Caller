package com.darwishtech.caller

import android.app.Application
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CallerApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store by lazy { Store(this) }
    val contacts by lazy { Contacts(this) }
    val demo = BuildConfig.API_URL.isEmpty()
    var api: Api = if (demo) DemoApi() else HttpApi(BuildConfig.API_URL) { store.token }
    val voice by lazy { Voice(this) }
    private val card by lazy { CallerCard(this) }

    fun isBlocked(number: String): Boolean {
        val blocked = store.blocked
        return blocked.isNotEmpty() && (Phones.e164(number, store.country) ?: number) in blocked
    }

    /**
     * A call is coming in. [number] is empty when the caller hides it. The result says whether to block the call,
     * and whoever asked may settle it first. Shows who it is, unless the number is already in the address book.
     */
    fun onIncomingCall(number: String): CompletableDeferred<Boolean> {
        val block = CompletableDeferred<Boolean>()
        scope.launch {
            try {
                handleCall(number, block)
            } finally {
                block.complete(false)
            }
        }
        return block
    }

    private suspend fun handleCall(number: String, block: CompletableDeferred<Boolean>) {
        val rules = store.rules
        if (number.isBlank()) {
            if (rules.hidden && block.complete(true)) remember("", Caller(Kind.UNKNOWN), blocked = true)
            return
        }
        if (isBlocked(number)) {
            if (block.complete(true)) remember(number, Caller(Kind.UNKNOWN), blocked = true)
            return
        }
        val saved = withContext(Dispatchers.IO) { contacts.nameOf(number) }
        if (saved != null) {
            block.complete(false)
            voice.announce(saved)
            return
        }
        if (rules.prefixes.any { Phones.startsWith(number, it, store.country) }) {
            if (block.complete(true)) remember(number, Caller(Kind.UNKNOWN), blocked = true)
            return
        }
        if (store.token == null) return

        card.show(number)
        var caller = lookup(number)
        if (caller?.kind == Kind.SCAM && rules.scam && block.complete(true)) {
            card.close()
            remember(number, caller, blocked = true)
            return
        }
        block.complete(false)
        card.update(number, caller)
        if (caller == null) {
            // A phone that was asleep gets its network back a moment after the screen lights up.
            delay(RETRY_MS)
            caller = lookup(number)
            if (caller != null) card.update(number, caller)
        }
        if (caller != null && caller.kind != Kind.UNKNOWN) voice.announce(caller.title)
        remember(number, caller ?: Caller(Kind.UNKNOWN))
    }

    private suspend fun remember(number: String, caller: Caller, blocked: Boolean = false) = withContext(Dispatchers.IO) {
        store.addCall(SeenCall(Phones.e164(number, store.country) ?: number, caller, System.currentTimeMillis(), blocked = blocked))
    }

    private suspend fun lookup(number: String) = try {
        api.lookup(number, duringCall = true)
    } catch (_: ApiException) {
        null
    }

    fun previewCard(caller: Caller) {
        card.show("0100 000 1234", preview = true)
        card.update("0100 000 1234", caller)
    }

    private companion object {
        const val RETRY_MS = 2_000L
    }
}
