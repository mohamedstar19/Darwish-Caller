package com.darwishtech.caller

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CallerApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store by lazy { Store(this) }
    val contacts by lazy { Contacts(this) }
    val demo = BuildConfig.API_URL.isEmpty()
    var api: Api = if (demo) DemoApi() else HttpApi(BuildConfig.API_URL) { store.token }
    private val card by lazy { CallerCard(this) }

    fun isBlocked(number: String): Boolean {
        val blocked = store.blocked
        return blocked.isNotEmpty() && (Phones.e164(number, store.country) ?: number) in blocked
    }

    /** A call is ringing. Shows who it is, unless the number is already in the address book. */
    fun onIncomingCall(number: String) {
        if (store.token == null) return
        scope.launch {
            if (withContext(Dispatchers.IO) { contacts.nameOf(number) } != null) return@launch
            card.show(number)
            val caller = LookupService.during {
                lookupWhileRinging(
                    api, number,
                    ringing = { card.isShowing(number) },
                    beforeTry = { LookupService.start(this@CallerApp) },
                    onFailure = { card.fail(number, it) },
                )
            }
            if (caller != null) card.update(number, caller)
            withContext(Dispatchers.IO) {
                store.addCall(SeenCall(Phones.e164(number, store.country) ?: number, caller ?: Caller(Kind.UNKNOWN), System.currentTimeMillis()))
            }
        }
    }

    fun previewCard(caller: Caller) {
        card.show("0100 000 1234", preview = true)
        card.update("0100 000 1234", caller)
    }
}
