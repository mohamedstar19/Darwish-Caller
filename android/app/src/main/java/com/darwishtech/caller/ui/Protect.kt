package com.darwishtech.caller.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darwishtech.caller.AppModel
import com.darwishtech.caller.FakeCallService
import com.darwishtech.caller.Phones
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Everything the phone does by itself about calls. None of it leaves the phone. */
@Composable
fun Protect(model: AppModel) = Page(model, "الحظر والأدوات", onBack = { model.protecting = false }) {
    val rules = model.rules
    if (!model.canScreen) Note("الحظر محتاج تفعّل هوية المتصل الأول، من صفحة الخصوصية.", color = Red)
    Column {
        SettingRow("احظر اللي عليهم بلاغات", "الرقم اللي الناس بلغت عنه وراجعنا بلاغاته، مكالمته تتقفل لوحدها. محتاج نت وقت المكالمة.", rules.scam, model.canScreen) { model.changeRules(rules.copy(scam = it)) }
        SettingRow("احظر الأرقام المخفية", "خلي بالك: مستشفيات وبنوك ساعات بتتصل برقم مخفي.", rules.hidden, model.canScreen) { model.changeRules(rules.copy(hidden = it)) }
    }
    Prefixes(model)
    Blocked(model)
    Announce(model)
    FakeCall(model)
}

@Composable
private fun Entry(text: String, remove: String, onRemove: () -> Unit) = Column {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        PhoneText(text)
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onRemove), Alignment.Center) { Icon(Icons.TRASH, Red, 22, remove) }
    }
    HorizontalDivider(color = Line)
}

@Composable
private fun Prefixes(model: AppModel) = Panel {
    var text by rememberSaveable { mutableStateOf("") }
    var wrong by rememberSaveable { mutableStateOf(false) }
    fun add() {
        val prefix = Phones.prefix(text, model.country)
        wrong = prefix == null
        if (prefix != null) {
            model.changeRules(model.rules.copy(prefixes = model.rules.prefixes + prefix))
            text = ""
        }
    }
    Subhead("احظر أرقام بتبدأ بـ")
    Note("مثلًا 0155 أو \u2066+44\u2069. اللي مسجلين عندك مابيتحظروش.")
    Field(text, { text = it.take(12); wrong = false }, "بداية الرقم", digits = true, keyboard = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { add() }))
    if (wrong) Note("اكتب 3 أرقام على الأقل، أو + وبعدها كود دولة غير بلدك.", color = Red)
    QuietButton("ضيف", Modifier.fillMaxWidth(), enabled = model.canScreen && text.isNotBlank()) { add() }
    model.rules.prefixes.sorted().forEach { prefix -> Entry(prefix, "شيل $prefix") { model.changeRules(model.rules.copy(prefixes = model.rules.prefixes - prefix)) } }
}

@Composable
private fun Blocked(model: AppModel) = Panel {
    Subhead("الأرقام المحظورة")
    if (model.blocked.isEmpty()) Note("مفيش أرقام محظورة. عشان تحظر رقم، افتحه من المكالمات أو دوّر عليه.")
    model.blocked.sorted().forEach { phone -> Entry(Phones.pretty(phone, model.country), "شيل الحظر عن $phone") { model.setBlocked(phone, false) } }
}

@Composable
private fun Announce(model: AppModel) = Panel {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var missing by rememberSaveable { mutableStateOf(false) }
    fun tryOut() {
        scope.launch { busy = true; missing = !model.app.voice.tryOut("كريم عادل"); busy = false }
    }
    SettingRow("انطق اسم المتصل", "الموبايل يقول الاسم بصوت عالي وهو بيرن. مش بيشتغل في الوضع الصامت.", model.rules.announce) { on ->
        model.changeRules(model.rules.copy(announce = on))
        if (on) tryOut() else missing = false
    }
    QuietButton("جرّب الصوت", Modifier.fillMaxWidth(), enabled = !busy) { tryOut() }
    if (missing) {
        Note("موبايلك مفيهوش صوت عربي. نزّله من إعدادات الصوت، وجرّب تاني.", color = Red)
        QuietButton("افتح إعدادات الصوت", Modifier.fillMaxWidth()) {
            try { context.startActivity(Intent("com.android.settings.TTS_SETTINGS")) } catch (_: ActivityNotFoundException) { context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
        }
    }
}

private enum class Wait(val label: String, val seconds: Int) { SOON("10 ثواني", 10), ONE("دقيقة", 60), TWO("دقيقتين", 120) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FakeCall(model: AppModel) = Panel {
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf("المدير") }
    var wait by rememberSaveable { mutableStateOf(Wait.SOON) }
    Subhead("مكالمة وهمية")
    Note("عايز تقوم من قعدة؟ موبايلك هيرن كأن حد بيكلمك. محدش بيتصل بجد.")
    Field(name, { name = it.take(40) }, "اسم اللي بيتصل", keyboard = KeyboardOptions(imeAction = ImeAction.Done))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Wait.entries.forEach { w -> Choice("بعد ${w.label}", w == wait) { wait = w } } }
    when {
        FakeCallService.pending -> QuietButton("الغي المكالمة الوهمية", Modifier.fillMaxWidth(), color = Red) { FakeCallService.cancel(context) }
        !model.canOverlay -> Note("محتاجة تفعّل \"كارت فوق المكالمة\" الأول، من صفحة الخصوصية.", color = Red)
        else -> PrimaryButton("رن عليا", enabled = name.isNotBlank()) { FakeCallService.start(context, name.trim(), wait.seconds) }
    }
}

@Composable
fun FakeCallScreen(name: String, onAnswer: () -> Unit, onEnd: () -> Unit) {
    var answered by rememberSaveable { mutableStateOf(false) }
    var seconds by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(answered) {
        if (!answered) {
            delay(40_000)
            onEnd()
        } else while (true) {
            delay(1_000)
            seconds++
        }
    }
    Column(Modifier.fillMaxSize().background(Ink).systemBarsPadding().padding(horizontal = 32.dp, vertical = 56.dp), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (answered) "%d:%02d".format(java.util.Locale.ENGLISH, seconds / 60, seconds % 60) else "مكالمة واردة", color = Color.White, fontSize = 18.sp)
            Text(name, color = Color.White, fontFamily = Alexandria, fontWeight = FontWeight.ExtraBold, fontSize = 38.sp, lineHeight = 52.sp, textAlign = TextAlign.Center)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
            RoundButton("اقفل", Red, 135f, onEnd)
            if (!answered) RoundButton("رد", Color(0xFF1E8E3E), 0f) { answered = true; onAnswer() }
        }
    }
}

@Composable
private fun RoundButton(label: String, color: Color, turn: Float, onClick: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(Modifier.size(76.dp).clip(CircleShape).background(color).clickable(role = Role.Button, onClickLabel = label, onClick = onClick), Alignment.Center) {
        Box(Modifier.rotate(turn)) { Icon(Icons.PHONE, Color.White, 32, label) }
    }
    Text(label, color = Color.White, fontSize = 15.sp)
}
