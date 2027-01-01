package com.darwishtech.caller

import android.app.role.RoleManager
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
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
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.io.File
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import org.robolectric.shadows.ShadowDialog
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
        waitFor("ابعت الكارت كرسالة")
        shot("08-card")
        tap("الخصوصية")
        waitFor("بياناتك تحت إيدك")
        shot("09-privacy")
        // The upload is explained when turning it on, not all the time.
        val upload = "بنرفع الأسماء والأرقام"
        assertEquals(0, ui.onAllNodesWithText(upload, substring = true).fetchSemanticsNodes().size)
        ui.onNodeWithContentDescription("مشاركة الأسماء اللي عندك").performScrollTo().performClick()
        waitFor(upload)
        assertFalse("nothing is shared before agreeing", runBlocking { app.api.me() }.shareNames)
        ui.onAllNodes(isDialog()).onFirst().assertExists()
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
        ShadowDialog.getLatestDialog().window!!.decorView.let { v -> save(Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }, "09-privacy-consent") }
        tap("مش دلوقتي")
        ui.waitForIdle()
        assertFalse(runBlocking { app.api.me() }.shareNames)
        ui.onNodeWithContentDescription("مشاركة الأسماء اللي عندك").performClick()
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_CONTACTS)
        tap("موافق")
        ui.waitUntil(5_000) { ShadowLooper.runUiThreadTasks(); runBlocking { app.api.me() }.shareNames }
        ui.onNodeWithText("امسح رقمي").performScrollTo().performClick()
        shot("10-privacy-end")
        tap("أيوه، امسح")
        waitFor("سجّل برقم موبايلك")
        assertEquals(null, app.store.token)
        assertTrue(app.store.calls().isEmpty())
    }

    /** A drawn face, taller than wide. */
    private fun portrait() = File(app.cacheDir, "portrait.png").also { file ->
        val picture = Bitmap.createBitmap(900, 1400, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(picture)
        fun paint(hex: String) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.parseColor(hex) }
        canvas.drawColor(android.graphics.Color.parseColor("#F2C14E"))
        canvas.drawOval(130f, 880f, 770f, 1700f, paint("#0B6E63"))
        canvas.drawCircle(450f, 610f, 230f, paint("#C98B5E"))
        canvas.drawArc(220f, 370f, 680f, 830f, 180f, 180f, true, paint("#2B1B12"))
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Reads the QR code off the picture of the screen, as another phone's camera would. */
    private fun scan(name: String): String {
        val picture = BitmapFactory.decodeFile("build/screens/$name.png")
        val pixels = IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }
        val image = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(picture.width, picture.height, pixels)))
        return QRCodeReader().decode(image, mapOf(DecodeHintType.TRY_HARDER to true)).text
    }

    // Robolectric's Android 15 cannot open pictures from files.
    @Config(sdk = [36])
    @Test fun `fills in a whole business card`() {
        signIn()
        tap("يلا نبدأ")
        waitFor("مين كلمك؟")
        tap("كارتي")
        waitFor("عدّل البيانات")
        ui.onNodeWithText("عدّل البيانات").performScrollTo().performClick()
        shot("11-card-edit")
        ui.onNodeWithText("ضيف صورتك").performClick()
        ui.waitForIdle()
        val picker = shadowOf(ui.activity).nextStartedActivityForResult.intent
        shadowOf(ui.activity).receiveResult(picker, Activity.RESULT_OK, Intent().setData(Uri.fromFile(portrait())))
        waitFor("شيل الصورة")
        shot("11-card-edit-photo")
        val details = mapOf(
            "الوظيفة" to "مدير المبيعات", "الشركة أو النشاط" to "شركة النور للتجارة", "رقم الواتساب" to "01112345678", "الإيميل" to "karim@example.com",
            "الموقع" to "example.com", "فيسبوك" to "https://www.facebook.com/karim.adel?ref=x", "إنستجرام" to "@karim", "تيك توك" to "karim.adel",
            "تليجرام" to "wrong name!", "عنوان الشغل" to "15 شارع التحرير، الدقي، الجيزة", "عنوان البيت" to "عنوان بيتي الخاص",
        )
        details.forEach { (label, text) -> ui.onNode(hasText(label) and hasSetTextAction()).performScrollTo().performTextInput(text) }
        shot("12-card-edit-filled")
        ui.onNodeWithText("احفظ الكارت").performScrollTo().performClick()
        waitFor("فيه بيانات محتاجة تتصلح فوق.")
        ui.onNode(hasText("تليجرام") and hasSetTextAction()).performScrollTo()
        shot("13-card-edit-wrong")
        ui.onNode(hasText("تليجرام") and hasSetTextAction()).performTextReplacement("t.me/karimadel")
        ui.onNodeWithText("احفظ الكارت").performScrollTo().performClick()
        waitFor("ابعت الكارت كرسالة")
        shot("14-card-full")
        ui.onNodeWithContentDescription("كود QR فيه بياناتك").performScrollTo()
        shot("15-card-full-code")

        val contact = scan("15-card-full-code")
        assertEquals(vCard("كريم عادل", app.store.card.visible("+201001234567")), contact)
        listOf("مدير المبيعات", "wa.me/201112345678", "facebook.com/karim.adel", "tiktok.com/@karim.adel", "t.me/karimadel", "الدقي").forEach { assertTrue(it, contact.contains(it)) }
        assertFalse("the home address starts hidden", contact.contains("بيتي"))

        ui.onNodeWithText("ابعته كجهة اتصال").performScrollTo().performClick()
        ui.waitForIdle()
        val chooser = shadowOf(ui.activity).nextStartedActivity
        val sent = IntentCompat.getParcelableExtra(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!, Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals(vCard("كريم عادل", app.store.card.visible("+201001234567"), app.store.photo!!), app.contentResolver.openInputStream(sent)!!.use { it.reader().readText() })

        assertNull("nothing is sent before it is turned on", runBlocking { app.api.callCard() })
        ui.onNodeWithContentDescription("صورتي وشغلي يظهروا وقت الرنة").performScrollTo()
        shot("16-call-card-switch")
        ui.onNodeWithContentDescription("صورتي وشغلي يظهروا وقت الرنة").performClick()
        waitFor("شوف شكله وقت الرنة")
        assertEquals("مدير المبيعات", runBlocking { app.api.callCard() }!!.job)
        ui.onNodeWithText("شوف شكله وقت الرنة").performScrollTo().performClick()
        ui.waitUntil(5_000) { ShadowLooper.runUiThreadTasks(); card() != null }
        shotCard("card-5-own")
        ShadowLooper.idleMainLooper(9, TimeUnit.SECONDS)

        // Hiding a detail on the card takes it off the ringing card too.
        ui.onNodeWithText("عدّل البيانات").performScrollTo().performClick()
        ui.onNodeWithContentDescription("الوظيفة يظهر على الكارت").performScrollTo().performClick()
        ui.onNodeWithText("احفظ الكارت").performScrollTo().performClick()
        waitFor("ابعت الكارت كرسالة")
        runBlocking { app.api.callCard() }!!.let { assertNull(it.job); assertEquals("شركة النور للتجارة", it.company) }

        // Signing in on a new phone brings back what others still see.
        app.store.clear()
        assertNull("signing out takes the photo away", app.store.photo)
        app.store.token = "demo"
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        ui.waitUntil(5_000) { ShadowLooper.runUiThreadTasks(); app.store.photo != null }
        assertEquals(mapOf(CardField.COMPANY to "شركة النور للتجارة"), app.store.card.values)

        ui.onNodeWithContentDescription("صورتي وشغلي يظهروا وقت الرنة").performScrollTo().performClick()
        ui.waitUntil(5_000) { ShadowLooper.runUiThreadTasks(); runBlocking { app.api.callCard() } == null }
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
        app.previewCard(Caller(Kind.BUSINESS, "صيدلية النور", "طلبك جاهز، والمندوب قدام البيت", card = CallCard("توصيل لحد البيت", null, null)))
        shotCard("card-3-business-job")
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

    @Test fun `asks again when the phone had no network at first`() {
        app.store.token = "demo"
        val working = app.api
        var asked = 0
        app.api = object : Api by working {
            override suspend fun lookup(phone: String, duringCall: Boolean): Caller {
                if (asked++ == 0) throw ApiException(0, "")
                return working.lookup(phone, duringCall)
            }
        }
        app.onIncomingCall("+201000000002")
        ui.waitUntil(10_000) { ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS); app.store.calls().isNotEmpty() }
        assertEquals(2, asked)
        assertEquals(Kind.PERSON, app.store.calls().single().caller.kind)
    }

    /** What the system would be told about a call, as soon as the app knows. */
    private fun blocks(number: String): Boolean {
        val answer = app.onIncomingCall(number)
        ui.waitUntil(10_000) { ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS); answer.isCompleted }
        return runBlocking { answer.await() }
    }

    private fun waitForCalls(count: Int) = ui.waitUntil(10_000) { ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS); app.store.calls().size == count }

    @Test fun `blocks only what the rules say`() {
        app.store.token = "demo"
        val scam = "+201000000005"
        assertFalse(blocks(scam))
        assertFalse(blocks(""))
        waitForCalls(1) // A hidden number that rings leaves nothing worth keeping.

        app.store.rules = Rules(scam = true, hidden = true, prefixes = setOf("0155", "+44"))
        assertTrue(blocks(scam))
        assertNull("no card for a blocked call", card())
        assertTrue(blocks(""))
        assertTrue(blocks("01551234567"))
        assertTrue(blocks("+447911123456"))
        assertFalse(blocks("+201000000002"))
        waitForCalls(6)
        assertEquals(listOf(false, true, true, true, true, false), app.store.calls().map { it.blocked })

        // The system had already let it ring, so it is not recorded as blocked.
        app.onIncomingCall(scam).complete(false)
        waitForCalls(7)
        assertFalse(app.store.calls().first().blocked)
    }

    @Test fun `never blocks someone from the address book by a rule`() {
        app.store.token = "demo"
        app.store.rules = Rules(scam = true, hidden = true, prefixes = setOf("010"))
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_CONTACTS)
        val saved = org.robolectric.fakes.RoboCursor().apply { setColumnNames(listOf("display_name")); setResults(arrayOf(arrayOf("أمي"))) }
        shadowOf(app.contentResolver).setCursor(saved)
        assertFalse(blocks("+201000000005"))
    }

    @Test fun `understands the start of a number`() {
        assertEquals("0155", Phones.prefix("٠١٥٥", "EG"))
        assertEquals("+44", Phones.prefix("0044", "EG"))
        listOf("01", "", "+", "+2", "+20", "abc", "01+5").forEach { assertNull(it, Phones.prefix(it, "EG")) }
        assertTrue(Phones.startsWith("+201551234567", "0155", "EG"))
        assertTrue(Phones.startsWith("01551234567", "0155", "EG"))
        assertTrue(Phones.startsWith("+447911123456", "+44", "EG"))
        assertFalse(Phones.startsWith("+441551234567", "0155", "EG"))
        assertFalse(Phones.startsWith("+201001234567", "0155", "EG"))
        assertFalse("a code abroad is not a start at home", Phones.startsWith("+447911123456", "447", "EG"))
    }

    @Test fun `keeps the calls from before the update`() {
        app.deleteDatabase("old.db")
        app.openOrCreateDatabase("old.db", 0, null).use { db ->
            db.execSQL("CREATE TABLE calls (id INTEGER PRIMARY KEY, phone TEXT NOT NULL, kind TEXT NOT NULL, name TEXT, reason TEXT, complaint TEXT, reporters INTEGER NOT NULL, time INTEGER NOT NULL)")
            db.execSQL("INSERT INTO calls (phone, kind, name, reporters, time) VALUES ('+201000000002', 'PERSON', 'كريم', 0, 5)")
            db.version = 1
        }
        Store(app, "old.db").use { store ->
            assertEquals("كريم", store.calls().single().caller.name)
            assertFalse(store.calls().single().blocked)
        }
    }

    @Test fun `answers requests and shows who looked`() {
        signIn()
        tap("يلا نبدأ")
        waitFor("مين كلمك؟")
        ui.waitUntil(5_000) { ShadowLooper.runUiThreadTasks(); ui.onAllNodes(androidx.compose.ui.test.hasContentDescription("فيه طلبات مستنياك: 1"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        tap("مسجلينك إيه")
        waitFor("مثال: سارة")
        ui.onNodeWithText("وافق").performScrollTo()
        shot("21-requests")
        ui.onNodeWithText("وافق").performClick()
        waitFor("وافقت يشوفوا اسمك")
        assertTrue(runBlocking { app.api.requests() }.single().accepted)
        ui.onNodeWithText("ارجع في كلامك").performScrollTo().performClick()
        ui.waitUntil(5_000) { ShadowLooper.runUiThreadTasks(); runBlocking { app.api.requests() }.isEmpty() }

        waitFor("إنت دلوقتي خفي")
        assertFalse(runBlocking { app.api.me() }.showViews)
        ui.onNodeWithContentDescription("مين شاف بروفايلي").performScrollTo().performClick()
        waitFor("مثال: كريم")
        ui.onNodeWithText("مثال: كريم").performScrollTo()
        shot("22-views")
        assertTrue(runBlocking { app.api.me() }.showViews)

        tap("المكالمات")
        ui.onNode(hasText("دوّر برقم أو اسم") and hasSetTextAction()).performTextInput("01000000008")
        tap("اعرف مين صاحب الرقم")
        waitFor("عايز تعرف ده مين؟")
        shot("23-ask-who")
        ui.onNodeWithText("ابعت طلب تعارف").performScrollTo().performClick()
        waitFor("طلبك اتبعت")
    }

    @Test fun `sets up blocking and tools`() {
        shadowOf(app.getSystemService(RoleManager::class.java)).addHeldRole(RoleManager.ROLE_CALL_SCREENING)
        signIn()
        tap("يلا نبدأ")
        waitFor("مين كلمك؟")
        app.store.blocked = setOf("+201001234567")
        app.store.addCall(SeenCall("", Caller(Kind.UNKNOWN), 1, blocked = true))
        app.store.addCall(SeenCall("+201000000005", Caller(Kind.SCAM, complaint = Complaint.SCAM, reporters = 5), 1, blocked = true))
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitFor("رقم مخفي")
        shot("18-home-blocked")
        tap("الحظر والأدوات")
        ui.onNodeWithContentDescription("احظر اللي عليهم بلاغات").performClick()
        ui.onNode(hasText("بداية الرقم") and hasSetTextAction()).performScrollTo().performTextInput("01")
        ui.onNodeWithText("ضيف").performScrollTo().performClick()
        waitFor("اكتب 3 أرقام على الأقل")
        ui.onNode(hasText("بداية الرقم") and hasSetTextAction()).performTextReplacement("0155")
        ui.onNodeWithText("ضيف").performScrollTo().performClick()
        ui.waitForIdle()
        assertEquals(Rules(scam = true, prefixes = setOf("0155")), app.store.rules)
        shot("19-protect")
        ui.onNodeWithContentDescription("شيل 0155").performScrollTo().performClick()
        ui.waitForIdle()
        assertTrue(app.store.rules.prefixes.isEmpty())
        ui.onNodeWithText("رن عليا").performScrollTo()
        shot("20-protect-end")
        ui.onNodeWithText("رن عليا").performClick()
        ui.waitForIdle()
        assertEquals("المدير", shadowOf(app).nextStartedService.getStringExtra(FakeCallService.NAME))
        ui.onNodeWithContentDescription("رجوع").performScrollTo().performClick()
        waitFor("مين كلمك؟")
    }

    @Test fun `deletes calls from the list`() {
        signIn()
        tap("يلا نبدأ")
        waitFor("مين كلمك؟")
        listOf("+201000000002" to Kind.PERSON, "+201000000005" to Kind.SCAM, "+201000000008" to Kind.UNKNOWN).forEach { (phone, kind) -> app.store.addCall(SeenCall(phone, Caller(kind, if (kind == Kind.PERSON) "اسم تجريبي" else null), 1)) }
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitFor("اسم تجريبي")
        tap("امسح من القايمة")
        shot("17-delete-calls")
        ui.onNodeWithContentDescription("امسح اسم تجريبي").performClick()
        ui.waitUntil(5_000) { ShadowLooper.runUiThreadTasks(); app.store.calls().size == 2 }
        assertEquals(0, ui.onAllNodesWithText("اسم تجريبي").fetchSemanticsNodes().size)

        // With a filter on, only what is showing goes.
        tap("نصب وإزعاج")
        tap("امسح كل دول")
        tap("سيبهم")
        ui.waitForIdle()
        assertEquals(2, app.store.calls().size)
        tap("امسح كل دول")
        tap("امسح")
        ui.waitUntil(5_000) { ShadowLooper.runUiThreadTasks(); app.store.calls().size == 1 }
        assertEquals("+201000000008", app.store.calls().single().phone)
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
