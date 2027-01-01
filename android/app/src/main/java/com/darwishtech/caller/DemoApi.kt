package com.darwishtech.caller

import kotlinx.coroutines.delay

/**
 * Stands in for the server in builds made without a server address, so the caller card can be tried
 * on a real phone. Nothing leaves the phone, and every name it returns says that it is an example.
 */
class DemoApi : Api {
    private var me = Me("+201000001234", "EG", null, showNameOnCall = true, searchable = true, shareNames = false)
    private var myCard: CallCard? = null
    private var asking = listOf(NameRequest("1", "مثال: سارة", "+201000000012", false))

    override suspend fun sendCode(phone: String, country: String): String {
        me = me.copy(phone = Phones.e164(phone, country) ?: throw ApiException(400, "الرقم مش صحيح."), country = country)
        return "123456"
    }
    override suspend fun verify(phone: String, country: String, code: String) =
        if (code == "123456") "demo" else throw ApiException(400, "الكود غلط أو وقته خلص.")
    override suspend fun me() = me.copy(waitingRequests = asking.count { !it.accepted })
    override suspend fun update(name: String?, showNameOnCall: Boolean?, searchable: Boolean?): Me {
        me = me.copy(name = name ?: me.name, showNameOnCall = showNameOnCall ?: me.showNameOnCall, searchable = searchable ?: me.searchable)
        return me()
    }
    override suspend fun callCard() = myCard
    override suspend fun setCallCard(card: CallCard?) {
        myCard = card
        me = me.copy(callCard = card != null)
    }
    override suspend fun setSharing(enabled: Boolean, consentVersion: String) { me = me.copy(shareNames = enabled) }
    override suspend fun uploadNames(contacts: List<PhoneName>) = Unit
    override suspend fun myNames() = MyNames(7, listOf(NameGroup("مثال: أحمد الشغل", 4), NameGroup("مثال: أبو حميد", 2), NameGroup("مثال: حمادة", 1)))
    override suspend fun lookup(phone: String, duringCall: Boolean): Caller {
        delay(400)
        return when (phone.lastOrNull()) {
            '0', '2', '4', '6' -> Caller(Kind.PERSON, "اسم تجريبي", if (duringCall) "هنا بيظهر سبب المكالمة" else null, card = if (duringCall) CallCard("هنا بتظهر الوظيفة", "والشركة", null) else null)
            '1', '3' -> Caller(Kind.BUSINESS, "نشاط تجريبي", if (duringCall) "هنا بيظهر سبب المكالمة" else null)
            '5' -> Caller(Kind.SCAM, complaint = Complaint.SCAM, reporters = 58)
            else -> Caller(Kind.UNKNOWN)
        }
    }
    override suspend fun sendCallReason(phone: String, reason: String) = Unit
    override suspend fun report(phone: String, complaint: Complaint) = Unit
    override suspend fun withdrawReport(phone: String) = Unit
    override suspend fun setShowViews(enabled: Boolean, consentVersion: String) { me = me.copy(showViews = enabled) }
    override suspend fun views() = if (me.showViews) listOf(ProfileView("مثال: كريم", System.currentTimeMillis())) else emptyList()
    override suspend fun requestName(phone: String) = Unit
    override suspend fun requests() = asking
    override suspend fun answerRequest(id: String, accept: Boolean) {
        asking = if (accept) asking.map { if (it.id == id) it.copy(accepted = true) else it } else asking.filter { it.id != id }
    }
    override suspend fun export() = "{}"
    override suspend fun logout() = Unit
    override suspend fun deleteAccount() = Unit
}
