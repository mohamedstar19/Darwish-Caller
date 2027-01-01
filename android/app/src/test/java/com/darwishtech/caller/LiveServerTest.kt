package com.darwishtech.caller

import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Runs the app's client against a real server. Skipped unless LIVE_API_URL names a development one. */
@RunWith(RobolectricTestRunner::class)
class LiveServerTest {
    private val url: String? = System.getenv("LIVE_API_URL")

    private class Person(url: String) {
        val phone = "010" + Random.nextInt(10_000_000, 99_999_999)
        var token: String? = null
        val api = HttpApi(url) { token }
        suspend fun join(name: String) = apply {
            token = api.verify(phone, "EG", api.sendCode(phone, "EG")!!)
            api.update(name = name)
        }
    }

    @Test fun `two people see each other the way the app promises`() = runBlocking {
        assumeNotNull(url)
        val sara = Person(url!!).join("سارة")
        val omar = Person(url).join("عمر")
        val omarNumber = omar.api.me().phone

        sara.api.setSharing(true, CONSENT_VERSION)
        sara.api.uploadNames(listOf(PhoneName(omar.phone, "عمر الشغل")))
        assertEquals(MyNames(1, listOf(NameGroup("عمر الشغل", 1))), omar.api.myNames())

        omar.api.sendCallReason(sara.api.me().phone, "بخصوص الشقة")
        assertEquals(Caller(Kind.PERSON, "عمر", "بخصوص الشقة"), sara.api.lookup(omarNumber, duringCall = true))

        val photo = ByteArray(30_000) { it.toByte() }.also { listOf(0xFF, 0xD8, 0xFF).forEachIndexed { i, b -> it[i] = b.toByte() } }
        omar.api.setCallCard(CallCard("مهندس", null, photo))
        assertTrue(omar.api.me().callCard)
        for (card in listOf(sara.api.lookup(omarNumber, duringCall = true).card!!, omar.api.callCard()!!)) {
            assertEquals("مهندس", card.job)
            assertArrayEquals(photo, card.photo)
        }
        assertEquals(null, sara.api.lookup(omarNumber, duringCall = false).card)
        omar.api.setCallCard(null)
        assertEquals(null, sara.api.lookup(omarNumber, duringCall = true).card)

        sara.api.report(omarNumber, Complaint.ADS)
        sara.api.withdrawReport(omarNumber)
        assertTrue(sara.api.export().contains("سارة"))

        assertEquals(emptyList<ProfileView>(), omar.api.views())
        listOf(sara, omar).forEach { it.api.setShowViews(true, VIEWS_CONSENT_VERSION) }
        sara.api.lookup(omarNumber, duringCall = false)
        omar.api.views().single().let { assertEquals("سارة", it.name); assertTrue(Math.abs(it.time - System.currentTimeMillis()) < 60_000) }

        omar.api.update(searchable = false)
        sara.api.requestName(omarNumber)
        assertEquals(1, omar.api.me().waitingRequests)
        omar.api.answerRequest(omar.api.requests().single().id, true)
        assertTrue(omar.api.requests().single().accepted)
        assertEquals("عمر", sara.api.lookup(omarNumber, duringCall = false).name)

        sara.api.setSharing(false, CONSENT_VERSION)
        assertEquals(0, omar.api.myNames().total)

        omar.api.deleteAccount()
        assertEquals(Kind.UNKNOWN, sara.api.lookup(omarNumber, duringCall = true).kind)
        sara.api.deleteAccount()
    }
}
