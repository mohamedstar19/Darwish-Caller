package com.darwishtech.caller

import android.media.AudioManager
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl

@OptIn(ExperimentalCoroutinesApi::class) // For the virtual clock.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // The card loads real fonts.
@Config(sdk = [35])
class CallLookupTest {
    private val number = "+201555599612"
    private val omar = Caller(Kind.PERSON, "عمر")
    private var tries = 0

    /** Fails with [statuses] one after the other, then answers. */
    private fun api(vararg statuses: Int, takes: Long = 0) = object : Api by DemoApi() {
        override suspend fun lookup(phone: String, duringCall: Boolean): Caller {
            delay(takes)
            statuses.getOrNull(tries++)?.let { throw ApiException(it, "") }
            return omar
        }
    }

    @Test fun `asks again until the network is back`() = runTest {
        val failures = mutableListOf<Failure>()
        assertEquals(omar, lookupWhileRinging(api(0, 0, 502), number, ringing = { true }, onFailure = { failures += it }))
        assertEquals(listOf(Failure.OFFLINE, Failure.OFFLINE, Failure.SERVER), failures)
        assertEquals("waits half a second, one, then two", 3_500, currentTime)
    }

    @Test fun `stops when the ringing does`() = runTest {
        assertNull(lookupWhileRinging(api(*IntArray(100)), number, ringing = { currentTime < 10_000 }))
        assertTrue("$currentTime", currentTime in 10_000..13_000)
    }

    @Test fun `does not repeat what cannot work`() = runTest {
        for ((status, reason) in mapOf(401 to Failure.SIGNED_OUT, 403 to Failure.SIGNED_OUT, 429 to Failure.LIMIT)) {
            tries = 0
            val failures = mutableListOf<Failure>()
            assertNull(lookupWhileRinging(api(status), number, ringing = { true }, onFailure = { failures += it }))
            assertEquals(listOf(reason), failures)
            assertEquals(1, tries)
        }
    }

    // ---- The whole way from the call to the card ----
    private val app get() = RuntimeEnvironment.getApplication() as CallerApp
    private val audio get() = app.getSystemService(AudioManager::class.java)

    @Before fun ring() {
        ShadowSettings.setCanDrawOverlays(true)
        app.store.token = "demo"
        audio.mode = AudioManager.MODE_RINGTONE
    }
    @After fun clear() = app.store.clear()

    private fun words(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { words(view.getChildAt(it)) }
        else -> emptyList()
    }
    private fun card() = Shadow.extract<ShadowWindowManagerImpl>(app.getSystemService(WindowManager::class.java)).views.lastOrNull()?.let(::words)
    private fun pass(millis: Long) = ShadowLooper.idleMainLooper(millis, TimeUnit.MILLISECONDS)

    /** Contacts are read on another thread, so give the lookup a moment to begin. */
    private fun call() {
        app.onIncomingCall(number)
        repeat(200) { if (card() == null) { Thread.sleep(10); ShadowLooper.runUiThreadTasks() } }
    }

    @Test fun `shows the name once a phone that was asleep is online`() {
        app.api = api(0, 0, takes = 100)
        call()
        pass(200)
        assertTrue("${card()}", card()!!.containsAll(listOf("مفيش اتصال بالسيرفر", "مقدرناش نعرف مين", "بنحاول تاني طول ما الموبايل بيرن.")))
        pass(3_000)
        assertTrue("${card()}", "عمر" in card()!!)
    }

    @Test fun `says what is wrong instead of blaming the connection`() {
        app.api = api(401)
        call()
        assertTrue("${card()}", "محتاج تسجّل دخول" in card()!!)
        assertFalse("${card()}", "رقم مش معروف" in card()!!)
    }

    @Test fun `keeps a foreground service while looking`() {
        app.api = api(takes = 5_000)
        call()
        assertEquals(LookupService::class.java.name, shadowOf(app).peekNextStartedService()?.component?.className)
        val service = Robolectric.setupService(LookupService::class.java)
        service.onStartCommand(null, 0, 1)
        assertFalse("still looking", shadowOf(service).isStoppedBySelf)
        pass(5_100)
        assertTrue("done", shadowOf(service).isStoppedBySelf)
        service.onDestroy()

        val late = Robolectric.setupService(LookupService::class.java)
        late.onStartCommand(null, 0, 1)
        assertTrue("started after the answer came", shadowOf(late).isStoppedBySelf)
        late.onDestroy()
    }
}
