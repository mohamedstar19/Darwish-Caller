package com.darwishtech.caller

import android.app.role.RoleManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.AudioManager
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl

/** Walks through the demo build and keeps a picture of every screen in build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class ScreensTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val app get() = ui.activity.application as CallerApp

    @Before fun prepare() {
        assumeTrue("These run on the demo, so build without -PapiUrl", app.demo)
        ShadowSettings.setCanDrawOverlays(true)
        app.store.clear() // Robolectric keeps files between the tests of one class.
    }

    @After fun clear() = app.store.clear()

    private fun save(bitmap: Bitmap, name: String) =
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun shot(name: String) {
        ui.waitForIdle()
        val view = ui.activity.window.decorView
        save(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }, name)
    }

    private fun waitFor(text: String) = ui.waitUntil(10_000) {
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun tap(text: String) = ui.onNodeWithText(text).performClick()
    private fun type(label: String, text: String) = ui.onNode(hasText(label) and hasSetTextAction()).performTextInput(text)

    private fun signIn() {
        type("رقم الموبايل", "01001234567")
        tap("ابعت كود التأكيد")
        waitFor("اكتب الكود اللي وصلك")
        type("كود من 6 أرقام", "123456")
        tap("تأكيد")
        waitFor("إنت اللي بتقرر")
        type("اسمك اللي هيظهر وإنت بتتصل", "كريم عادل")
    }

    private fun card(): View? = Shadow.extract<ShadowWindowManagerImpl>(app.getSystemService(WindowManager::class.java)).views
        .lastOrNull { (it.layoutParams as? WindowManager.LayoutParams)?.type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY }

    private fun shotCard(name: String) {
        val view = card()!!
        view.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap).apply { drawColor(Color.parseColor("#26343A")) })
        save(bitmap, name)
    }

    @Test fun `walks through the app`() {
        shot("01-sign-in")
        ui.onNodeWithText("مصر", substring = true).performClick()
        shot("02-country")
        tap("مصر \u200E+20")
        signIn()
        shot("03-setup")
        tap("يلا نبدأ")
        waitFor("مين كلمك؟")
        shot("04-home-empty")

        listOf("+201000000002", "+201000000003", "+201000000005", "+201000000008").forEach { phone ->
            app.onIncomingCall(phone)
            ui.waitUntil(10_000) {
                ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
                app.store.calls().any { it.phone == phone }
            }
        }
        shadowOf(app.getSystemService(RoleManager::class.java)).addHeldRole(RoleManager.ROLE_CALL_SCREENING)
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitFor("نشاط تجريبي")
        shot("05-home-calls")
        tap("احتمال نصب")
        waitFor("عدد اللي بلغوا")
        shot("06-number")
        ui.onNodeWithText("نصب").performScrollTo().performClick()
        ui.onNodeWithText("ابعت البلاغ").performScrollTo().performClick()
        waitFor("وصلنا بلاغك")
        ui.onNodeWithContentDescription("رجوع").performClick()

        tap("مسجلينك إيه")
        waitFor("مثال: أبو حميد")
        shot("07-names")
        tap("كارتي")
        waitFor("ابعت بياناتي")
        shot("08-card")
        tap("الخصوصية")
        waitFor("بياناتك تحت إيدك")
        shot("09-privacy")
        ui.onNodeWithText("امسح رقمي").performScrollTo().performClick()
        shot("10-privacy-end")
        tap("أيوه، امسح")
        waitFor("سجّل برقم موبايلك")
        assertEquals(null, app.store.token)
        assertTrue(app.store.calls().isEmpty())
    }

    @Test fun `shows the caller card and takes it away when the ringing stops`() {
        app.store.token = "demo"
        val audio = app.getSystemService(AudioManager::class.java)
        audio.mode = AudioManager.MODE_RINGTONE
        app.onIncomingCall("+201000000005")
        ui.waitUntil(5_000) { ShadowLooper.runUiThreadTasks(); card() != null }
        shotCard("card-0-loading")
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        shotCard("card-1-scam")
        audio.mode = AudioManager.MODE_IN_CALL
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertEquals(null, card())

        app.previewCard(Caller(Kind.PERSON, "كريم عادل", "بخصوص الشقة اللي معروضة للإيجار"))
        shotCard("card-2-person")
        app.previewCard(Caller(Kind.BUSINESS, "صيدلية النور", "طلبك جاهز، والمندوب قدام البيت"))
        shotCard("card-3-business")
        app.previewCard(Caller(Kind.UNKNOWN))
        shotCard("card-4-unknown")
        ShadowLooper.idleMainLooper(9, TimeUnit.SECONDS)
        assertEquals(null, card())
    }

    @Test fun `shows no card when nobody is signed in or drawing is not allowed`() {
        app.onIncomingCall("+201000000005")
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertEquals(null, card())
        app.store.token = "demo"
        ShadowSettings.setCanDrawOverlays(false)
        app.onIncomingCall("+201000000005")
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertEquals(null, card())
    }

    @Test fun `writes home numbers the local way`() {
        assertEquals("010 01234567", Phones.pretty("+201001234567", "EG"))
        assertEquals("+966 50 123 4567", Phones.pretty("+966501234567", "EG"))
        assertEquals("+20 10 01234567", Phones.pretty("+201001234567", "SA"))
        assertEquals("50012345", Phones.pretty("+96550012345", "KW").filter(Char::isDigit))
        assertEquals("70 123 456", Phones.pretty("+96170123456", "LB"))
        assertEquals("16000", Phones.pretty("16000", "EG"))
        assertEquals("+201001234567", Phones.e164("٠١٠٠١٢٣٤٥٦٧", "EG"))
    }

    @Test fun `blocks a number however it is written`() {
        app.store.blocked = setOf("+201001234567")
        assertTrue(app.isBlocked("01001234567"))
        assertTrue(app.isBlocked("+201001234567"))
        assertEquals(false, app.isBlocked("01001234568"))
    }
}
