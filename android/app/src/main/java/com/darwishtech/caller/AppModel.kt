package com.darwishtech.caller

import android.app.Application
import android.app.role.RoleManager
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab { HOME, NAMES, CARD, PRIVACY }

/** Changes whenever the sharing text shown to the user changes, so each consent can be tied to its wording. */
const val CONSENT_VERSION = "2026-12"

/** The same for the text about who opened whose number. */
const val VIEWS_CONSENT_VERSION = "2027-01"

class AppModel(application: Application) : AndroidViewModel(application) {
    val app = application as CallerApp
    private val store = app.store

    var signedIn by mutableStateOf(store.token != null); private set
    var setupDone by mutableStateOf(store.setupDone); private set
    var me by mutableStateOf<Me?>(null); private set
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)

    var tab by mutableStateOf(Tab.HOME)
    var openNumber by mutableStateOf<String?>(null)
    var protecting by mutableStateOf(false)

    var canScreen by mutableStateOf(false); private set
    var canOverlay by mutableStateOf(false); private set
    val callerIdReady get() = canScreen && canOverlay

    var calls by mutableStateOf<List<SeenCall>>(emptyList()); private set
    var contacts by mutableStateOf<List<PhoneName>>(emptyList()); private set
    var myNames by mutableStateOf<MyNames?>(null); private set
    var views by mutableStateOf<List<ProfileView>>(emptyList()); private set
    var requests by mutableStateOf<List<NameRequest>>(emptyList()); private set
    var blocked by mutableStateOf(store.blocked); private set
    var rules by mutableStateOf(store.rules); private set
    var card by mutableStateOf(store.card); private set
    var photo by mutableStateOf(store.photo); private set

    val country get() = me?.country ?: store.country

    /** Something the user asked for. Buttons wait until it is done. */
    private fun work(block: suspend () -> Unit) {
        viewModelScope.launch {
            busy = true
            error = null
            load(block)
            busy = false
        }
    }

    /** Fetching in the background. The screen stays usable meanwhile. */
    private fun fetch(block: suspend () -> Unit) {
        viewModelScope.launch { load(block) }
    }

    private suspend fun load(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: ApiException) {
            if (e.status == 401 && signedIn) forget()
            error = e.message
        }
    }

    /** Called each time the app comes to the front: permissions and calls may have changed meanwhile. */
    fun refresh() {
        canScreen = app.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        canOverlay = Settings.canDrawOverlays(app)
        if (!signedIn) return
        viewModelScope.launch {
            calls = withContext(Dispatchers.IO) { store.calls() }
            contacts = withContext(Dispatchers.IO) { app.contacts.all() }
        }
        fetch {
            val fresh = app.api.me()
            me = fresh
            store.country = fresh.country
            if (fresh.callCard && store.card == Card() && store.photo == null) restoreCard()
            if (fresh.shareNames && System.currentTimeMillis() - store.namesUploadedAt > DAY_MS) uploadNames()
        }
    }

    // ---- Sign in ----
    fun sendCode(phone: String, country: String, onSent: (testCode: String?) -> Unit) = work {
        onSent(app.api.sendCode(Phones.latinDigits(phone), country))
    }

    fun verify(phone: String, country: String, code: String) = work {
        store.token = app.api.verify(Phones.latinDigits(phone), country, Phones.latinDigits(code))
        store.country = country
        signedIn = true
        refresh()
    }

    fun finishSetup(name: String) = work {
        me = app.api.update(name = name.trim())
        store.setupDone = true
        setupDone = true
    }

    private fun forget() {
        store.clear()
        signedIn = false
        setupDone = false
        me = null
        calls = emptyList()
        myNames = null
        views = emptyList()
        requests = emptyList()
        blocked = emptySet()
        rules = Rules()
        protecting = false
        card = Card()
        photo = null
        openNumber = null
        tab = Tab.HOME
    }

    fun signOut() = work {
        app.api.logout()
        forget()
    }

    fun deleteAccount() = work {
        app.api.deleteAccount()
        forget()
    }

    // ---- Profile and privacy ----
    /** The name lives on the server, so callers see it. The rest stays on the phone, except what the user shows when calling. */
    fun saveCard(name: String, newCard: Card, newPhoto: ByteArray?, onDone: () -> Unit) = work {
        if (name.trim() != me?.name) me = app.api.update(name = name.trim())
        if (me?.callCard == true) app.api.setCallCard(callCardOf(newCard, newPhoto))
        store.card = newCard
        card = newCard
        store.photo = newPhoto
        photo = newPhoto
        onDone()
    }

    /** Hidden details stay hidden here as well. */
    private suspend fun callCardOf(card: Card, photo: ByteArray?) = withContext(Dispatchers.Default) {
        val shown = card.visible(me?.phone.orEmpty())
        CallCard(shown[CardField.JOB], shown[CardField.COMPANY], photo?.let(::callPhoto))
    }

    fun setCallCard(on: Boolean) = work {
        app.api.setCallCard(if (on) callCardOf(card, photo) else null)
        me = me?.copy(callCard = on)
    }

    /** After signing in again, so that the next edit does not wipe what is still shown to others. */
    private suspend fun restoreCard() {
        val saved = app.api.callCard() ?: return
        card = Card(listOfNotNull(saved.job?.let { CardField.JOB to it }, saved.company?.let { CardField.COMPANY to it }).toMap())
        photo = saved.photo
        store.card = card
        store.photo = photo
    }

    fun previewCallCard() = viewModelScope.launch { app.previewCard(Caller(Kind.PERSON, me?.name, card = callCardOf(card, photo))) }

    fun setShowName(on: Boolean) = work { me = app.api.update(showNameOnCall = on) }
    fun setSearchable(on: Boolean) = work { me = app.api.update(searchable = on) }

    /** Turning it on expects contacts permission to be granted already. */
    fun setSharing(on: Boolean) = work {
        app.api.setSharing(on, CONSENT_VERSION)
        me = me?.copy(shareNames = on)
        store.namesUploadedAt = 0
        if (on) uploadNames()
    }

    private suspend fun uploadNames() {
        // An empty list would wipe what is on the server, which is wrong when the permission was only taken away.
        if (!app.contacts.allowed) return
        contacts = withContext(Dispatchers.IO) { app.contacts.all() }
        app.api.uploadNames(contacts.take(MAX_NAMES))
        store.namesUploadedAt = System.currentTimeMillis()
    }

    fun export(write: (String) -> Unit) = work {
        val text = app.api.export()
        withContext(Dispatchers.IO) { write(text) }
    }

    // ---- Calls ----
    /** Only from the list on this phone. Blocks and reports stay. */
    fun deleteCalls(gone: List<SeenCall>) {
        val ids = gone.map { it.id }.toSet()
        calls = calls.filterNot { it.id in ids }
        viewModelScope.launch(Dispatchers.IO) { store.deleteCalls(ids) }
    }

    // ---- Names and numbers ----
    fun loadMyNames() = fetch {
        myNames = app.api.myNames()
        requests = app.api.requests()
        views = app.api.views()
    }

    fun setShowViews(on: Boolean) = work {
        app.api.setShowViews(on, VIEWS_CONSENT_VERSION)
        me = me?.copy(showViews = on)
        views = app.api.views()
    }

    fun requestName(phone: String, onDone: () -> Unit) = work { app.api.requestName(phone); onDone() }

    fun answerRequest(request: NameRequest, accept: Boolean) = work {
        app.api.answerRequest(request.id, accept)
        requests = app.api.requests()
        me = me?.copy(waitingRequests = requests.count { !it.accepted })
    }

    fun lookup(phone: String, onResult: (Caller) -> Unit) = fetch { onResult(app.api.lookup(phone, duringCall = false)) }

    fun report(phone: String, complaint: Complaint, onDone: () -> Unit) = work { app.api.report(phone, complaint); onDone() }
    fun withdrawReport(phone: String, onDone: () -> Unit) = work { app.api.withdrawReport(phone); onDone() }

    fun setBlocked(phone: String, on: Boolean) {
        val key = Phones.e164(phone, country) ?: phone
        store.blocked = if (on) store.blocked + key else store.blocked - key
        blocked = store.blocked
    }

    fun changeRules(new: Rules) {
        store.rules = new
        rules = new
    }

    fun isBlocked(phone: String) = (Phones.e164(phone, country) ?: phone) in blocked

    /** Sends the reason first, so it is waiting when the other phone rings. */
    fun call(phone: String, reason: String, dial: () -> Unit) = work {
        if (reason.isNotBlank()) app.api.sendCallReason(phone, reason.trim())
        dial()
    }

    private companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val MAX_NAMES = 10_000
    }
}
