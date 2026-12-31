package com.darwishtech.caller.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darwishtech.caller.AppModel
import com.darwishtech.caller.Phones

@Composable
fun Root(model: AppModel) = AppTheme {
    Column(Modifier.fillMaxSize().background(Ground)) {
        if (model.app.demo) {
            Text(
                "نسخة تجربة من غير سيرفر: الأسماء اللي هتظهر مجرد أمثلة",
                Modifier.fillMaxWidth().background(Ink).statusBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp),
                color = Color.White, fontSize = 13.sp, lineHeight = 20.sp,
            )
        }
        when {
            !model.signedIn -> SignIn(model)
            !model.setupDone -> Setup(model)
            else -> Main(model)
        }
    }
}

@Composable
fun ErrorLine(model: AppModel) {
    model.error?.let { Text(it, color = Red, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 24.sp) }
}

private enum class Step { NUMBER, COUNTRY, CODE }

@Composable
fun SignIn(model: AppModel) {
    var step by rememberSaveable { mutableStateOf(Step.NUMBER) }
    var country by rememberSaveable { mutableStateOf("EG") }
    var phone by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var testCode by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(step != Step.NUMBER) { step = Step.NUMBER }

    Column(Modifier.fillMaxSize().background(Faience).then(if (model.app.demo) Modifier else Modifier.statusBarsPadding()).imePadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(12.dp)) {
            Headline("مين؟", size = 24)
            Headline("اعرف مين بيتصل، ومسجلينك إيه", size = 38)
            Tags()
        }
        Column(
            Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).navigationBarsPadding().padding(24.dp),
            Arrangement.spacedBy(14.dp),
        ) {
            when (step) {
                Step.NUMBER -> {
                    Subhead("سجّل برقم موبايلك")
                    val dial = Phones.countries.first { it.code == country }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Field(
                            phone, { phone = it }, "رقم الموبايل", Modifier.weight(1f), digits = true,
                            keyboard = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                        )
                        QuietButton("${dial.name} \u200E${dial.dial}", Modifier.padding(top = 8.dp)) { step = Step.COUNTRY }
                    }
                    ErrorLine(model)
                    PrimaryButton(if (model.busy) "ثانية واحدة" else "ابعت كود التأكيد", enabled = !model.busy && phone.count(Char::isDigit) >= 7) {
                        model.sendCode(phone, country) { testCode = it; code = ""; step = Step.CODE }
                    }
                    Note("مش بنرفع الأسماء اللي على موبايلك غير لو وافقت في الخطوة الجاية.")
                }
                Step.COUNTRY -> {
                    Subhead("اختار بلدك")
                    Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        Phones.countries.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { c -> Choice("${c.name} \u200E${c.dial}", c.code == country, Modifier.weight(1f), Deep) { country = c.code; step = Step.NUMBER } }
                            }
                        }
                    }
                }
                Step.CODE -> {
                    Subhead("اكتب الكود اللي وصلك")
                    Note(testCode?.let { "نسخة تجربة، والكود: $it" } ?: "بعتناه على واتساب الرقم ده.")
                    Field(
                        code, { code = it.filter(Char::isDigit).take(6) }, "كود من 6 أرقام", digits = true,
                        keyboard = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    )
                    ErrorLine(model)
                    PrimaryButton(if (model.busy) "ثانية واحدة" else "تأكيد", enabled = !model.busy && code.length == 6) { model.verify(phone, country, code) }
                    TextButton({ model.error = null; step = Step.NUMBER }) { Text("غيّر الرقم", color = Deep) }
                }
            }
        }
    }
}

/** Decoration: the many names one person is saved under. */
@Composable
private fun Tags() = Box(Modifier.fillMaxWidth().height(190.dp).clearAndSetSemantics {}) {
    @Composable
    fun tag(text: String, x: Int, y: Int, angle: Float, back: Color, front: Color, size: Int) = Text(
        text, Modifier.offset(x.dp, y.dp).rotate(angle).background(back, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
        color = front, fontFamily = Alexandria, fontWeight = FontWeight.Bold, fontSize = size.sp, maxLines = 1,
    )
    tag("أحمد الشغل", 0, 12, -5f, Color.White, Ink, 22)
    tag("أبو حميد", 190, 2, 4f, Ink, Color.White, 20)
    tag("الباشمهندس أحمد", 46, 70, 2f, Blue, Color.White, 23)
    tag("أحمد جارنا", 6, 128, -3f, Ink, Color.White, 18)
    tag("حمادة", 180, 126, 5f, Color.White, Ink, 20)
}

@Composable
fun Setup(model: AppModel) {
    var name by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().then(if (model.app.demo) Modifier else Modifier.statusBarsPadding()).navigationBarsPadding().imePadding().padding(horizontal = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 28.dp, bottom = 12.dp), Arrangement.spacedBy(16.dp)) {
            Headline("إنت اللي بتقرر التطبيق يشوف إيه")
            Field(name, { name = it.take(60) }, "اسمك اللي هيظهر وإنت بتتصل", keyboard = KeyboardOptions(imeAction = ImeAction.Done))
            CallerIdSteps(model)
            SharingSwitch(model)
        }
        ErrorLine(model)
        Note("تقدر تغيّر ده في أي وقت من صفحة الخصوصية.", Modifier.padding(vertical = 8.dp))
        PrimaryButton(if (model.busy) "ثانية واحدة" else "يلا نبدأ", Modifier.padding(bottom = 16.dp), enabled = !model.busy && name.isNotBlank()) { model.finishSetup(name) }
    }
}

/** The two things Android needs for the card: being told about calls, and drawing over the call screen. */
@Composable
fun CallerIdSteps(model: AppModel) {
    val context = LocalContext.current
    val role = rememberLauncherForActivityResult(StartActivityForResult()) { model.refresh() }
    Column {
        PermissionRow(Icons.PHONE, "هوية المتصل", "التطبيق يعرف لما رقم غريب يتصل. تطبيق المكالمات بتاعك زي ما هو.", model.canScreen) {
            role.launch(context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
        }
        PermissionRow(Icons.CARD, "كارت فوق المكالمة", "كارت صغير باسم المتصل يظهر وقت الرنة. هتفتح لك صفحة، اختار منها \"مين؟\" واسمح له.", model.canOverlay) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null)))
        }
    }
}

@Composable
private fun PermissionRow(icon: String, title: String, note: String, done: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).background(Pale, RoundedCornerShape(12.dp)), Alignment.Center) { Icon(icon, size = 22) }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Note(note)
        }
        if (done) Text("شغال", color = Deep, fontWeight = FontWeight.SemiBold) else QuietButton("فعّل", onClick = onClick)
    }
    HorizontalDivider(color = Line)
}

private const val SHARING = "أي حد مسجل عندك يقدر يشوف إنت كاتب اسمه إيه، من غير ما يعرف إنه منك. بتوافق مرة واحدة ومش هنسألك تاني."

/** What people agree to, so it says what leaves the phone. Update CONSENT_VERSION with it. */
private const val SHARING_CONSENT = "$SHARING عشان ده يشتغل، بنرفع الأسماء والأرقام اللي على موبايلك. لو قفلتها، بتتمسح من عندنا."

/** With [short], the whole consent text shows only when turning it on. */
@Composable
fun SharingSwitch(model: AppModel, short: Boolean = false) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        refused = !granted
        if (granted) model.setSharing(true)
    }
    fun turnOn() = if (model.app.contacts.allowed) model.setSharing(true) else ask.launch(Manifest.permission.READ_CONTACTS)
    SettingRow(
        "مشاركة الأسماء اللي عندك",
        if (short) SHARING else SHARING_CONSENT,
        model.me?.shareNames == true, enabled = !model.busy && model.me != null,
    ) { on -> if (!on) model.setSharing(false) else if (short) confirming = true else turnOn() }
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text("تشارك الأسماء اللي عندك؟", fontFamily = Alexandria, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 32.sp) },
        text = { Text(SHARING_CONSENT) },
        confirmButton = { TextButton({ confirming = false; turnOn() }) { Text("موافق", color = Deep) } },
        dismissButton = { TextButton({ confirming = false }) { Text("مش دلوقتي", color = Muted) } },
        containerColor = Color.White, titleContentColor = Ink, textContentColor = Ink,
    )
    if (refused) Note("محتاجين إذن الأسماء عشان نفعّلها. تقدر تسمح بيه من إعدادات الموبايل.", color = Red)
}
