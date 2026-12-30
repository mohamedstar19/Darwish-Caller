package com.darwishtech.caller

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HttpApiTest {
    private val server = MockWebServer()
    private lateinit var api: HttpApi

    @Before fun start() {
        server.start()
        api = HttpApi(server.url("/").toString()) { "secret" }
    }
    @After fun stop() = server.close()

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse(code = code, body = body))

    @Test fun `looks a caller up`() = runBlocking {
        answer("""{"kind":"scam","name":null,"reason":null,"scam":{"top":"threat","reporters":12}}""")
        assertEquals(Caller(Kind.SCAM, complaint = Complaint.THREAT, reporters = 12), api.lookup("+201001234567", duringCall = true))
        val request = server.takeRequest()
        // An unescaped plus would reach the server as a space.
        assertEquals("/v1/lookup?phone=%2B201001234567&context=call", request.target)
        assertEquals("Bearer secret", request.headers["Authorization"])
    }

    @Test fun `treats a missing name as missing, not as the word null`() = runBlocking {
        answer("""{"kind":"unknown","name":null,"reason":null,"scam":null}""")
        assertNull(api.lookup("+201001234567", duringCall = false).name)
    }

    @Test fun `passes the server's message on`() = runBlocking {
        answer("""{"code":"bad_code","message":"الكود غلط"}""", 400)
        try {
            api.verify("01001234567", "EG", "000000")
            fail("expected an error")
        } catch (e: ApiException) {
            assertEquals(400, e.status)
            assertEquals("الكود غلط", e.message)
        }
    }

    @Test fun `reports an unreachable server`() = runBlocking {
        server.close()
        try {
            api.me()
            fail("expected an error")
        } catch (e: ApiException) {
            assertEquals(0, e.status)
        }
    }

    @Test fun `sends only the fields that changed`() = runBlocking {
        answer("""{"phone":"+201001234567","country":"EG","displayName":"سارة","plan":"free","showNameOnCall":false,"searchable":true,"shareNames":false}""")
        assertEquals("سارة", api.update(showNameOnCall = false).name)
        assertEquals("""{"showNameOnCall":false}""", server.takeRequest().body?.utf8())
    }
}
