package com.darwishtech.caller.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darwishtech.caller.AppModel
import com.darwishtech.caller.Caller
import com.darwishtech.caller.Complaint
import com.darwishtech.caller.Kind
import com.darwishtech.caller.NameMatch
import com.darwishtech.caller.Phones
import com.darwishtech.caller.SeenCall
import com.darwishtech.caller.Tab
import com.darwishtech.caller.callTime

@Composable
fun Main(model: AppModel) {
    val number = model.openNumber
    if (number != null) {
        BackHandler { model.openNumber = null }
        NumberScreen(model, number)
        return
    }
    if (model.protecting) {
        BackHandler { model.protecting = false }
        Protect(model)
        return
    }
    BackHandler(model.tab != Tab.HOME) { model.tab = Tab.HOME }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (model.tab) {
                Tab.HOME -> Home(model)
                Tab.NAMES -> Names(model)
                Tab.CARD -> MyCard(model)
                Tab.PRIVACY -> Privacy(model)
            }
        }
        HorizontalDivider(color = Line)
        Row(Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding().padding(8.dp), Arrangement.spacedBy(4.dp)) {
            TabButton(model, Tab.HOME, "المكالمات", Icons.PHONE)
            TabButton(model, Tab.NAMES, "مسجلينك إيه", Icons.TAG, model.me?.waitingRequests ?: 0)
            TabButton(model, Tab.CARD, "كارتي", Icons.CARD)
            TabButton(model, Tab.PRIVACY, "الخصوصية", Icons.SHIELD)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabButton(model: AppModel, tab: Tab, label: String, icon: String, waiting: Int = 0) {
    val on = model.tab == tab
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (on) Pale else Color.Transparent)
            .selectable(on, role = Role.Tab) { model.error = null; model.tab = tab }.padding(vertical = 8.dp),
        Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally,
    ) {
        Box {
            Icon(icon, if (on) Ink else Muted, 22)
            if (waiting > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-3).dp).size(10.dp).background(Red, CircleShape).semantics { contentDescription = "فيه طلبات مستنياك: $waiting" })
        }
        Text(label, color = if (on) Ink else Muted, fontSize = 12.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** The demo banner already sits under the status bar, so only the normal build pads for it. */
@Composable
private fun Modifier.top(model: AppModel) = if (model.app.demo) this else statusBarsPadding()

@Composable
internal fun Page(model: AppModel, title: String, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().top(model).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp), Arrangement.spacedBy(18.dp)) {
        if (onBack != null) Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = onBack), Alignment.CenterStart) { Icon(Icons.BACK, Ink, 26, "رجوع") }
        Headline(title)
        content()
    }

// ---- Calls and search ----
private enum class Filter(val label: String) { ALL("الكل"), STRANGERS("معروفين لينا"), SCAM("نصب وإزعاج") }

@Composable
fun Home(model: AppModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    val number = Phones.latinDigits(query).takeIf { q -> q.count(Char::isDigit) >= 7 && q.all { it.isDigit() || it in "+ -()" } }
    val found = remember(query, model.contacts) {
        if (query.isBlank() || number != null) emptyList() else model.contacts.asSequence().filter { NameMatch.matches(it.name, query) }.distinctBy { it.phone.filter(Char::isDigit) }.take(50).toList()
    }
    val calls = model.calls.filter {
        when (filter) {
            Filter.ALL -> true
            Filter.STRANGERS -> it.caller.kind == Kind.PERSON || it.caller.kind == Kind.BUSINESS
            Filter.SCAM -> it.caller.kind == Kind.SCAM
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxWidth().background(Faience).top(model).padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Headline("مين كلمك؟", size = 28)
                QuietButton("الحظر والأدوات") { model.protecting = true }
            }
            Field(query, { query = it }, "دوّر برقم أو اسم", placeholder = "أحمد أو Ahmed", keyboard = KeyboardOptions(imeAction = ImeAction.Search), leading = { Icon(Icons.SEARCH) })
            if (query.isBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Filter.entries.forEach { f -> Choice(f.label, f == filter) { filter = f } } }
            }
        }
        LazyColumn(Modifier.fillMaxSize().background(Color.White)) {
            if (!model.callerIdReady) item {
                Column(Modifier.background(PaleRed).padding(20.dp)) {
                    Text("كارت المتصل لسه مش شغال", color = Red, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    CallerIdSteps(model)
                }
            }
            when {
                number != null -> item {
                    Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp)) {
                        PhoneText(Phones.pretty(number, model.country), size = 22)
                        PrimaryButton("اعرف مين صاحب الرقم") { model.openNumber = number }
                    }
                }
                query.isNotBlank() -> {
                    items(found) { c -> PersonRow(c.name, Phones.pretty(c.phone, model.country), "", Kind.PERSON, phone = true) { model.openNumber = c.phone } }
                    if (found.isEmpty()) item {
                        Note(if (model.app.contacts.allowed) "مفيش حد بالاسم ده عندك. لو معاك الرقم، اكتبه كامل." else "البحث بالاسم بيدوّر في الأسماء اللي على موبايلك، ومحتاج إذن الأسماء. لو معاك الرقم، اكتبه كامل.", Modifier.padding(24.dp))
                    }
                }
                calls.isEmpty() -> item {
                    Note(if (model.calls.isEmpty()) "لسه محدش غريب كلمك. أول ما رقم مش مسجل عندك يتصل، هتلاقيه هنا." else "مفيش مكالمات من النوع ده.", Modifier.padding(24.dp))
                }
                else -> {
                    item {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceBetween) {
                            TextButton({ deleting = !deleting }) { Text(if (deleting) "تمام" else "امسح من القايمة", color = Deep) }
                            if (deleting) TextButton({ confirming = true }) { Text(if (filter == Filter.ALL) "امسح الكل" else "امسح كل دول", color = Red) }
                        }
                        HorizontalDivider(color = Line)
                    }
                    items(calls, key = { it.id }) { c -> CallRow(model, c, deleting) }
                }
            }
        }
    }
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text("تمسح ${if (calls.size == 1) "المكالمة دي" else "المكالمات دي"} من القايمة؟", fontFamily = Alexandria, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 32.sp) },
        text = { Text("هتتمسح من التطبيق بس. سجل المكالمات بتاع الموبايل والأرقام اللي حظرتها زي ما هم.") },
        confirmButton = { TextButton({ model.deleteCalls(calls); confirming = false; deleting = false }) { Text("امسح", color = Red) } },
        dismissButton = { TextButton({ confirming = false }) { Text("سيبهم", color = Muted) } },
        containerColor = Color.White, titleContentColor = Ink, textContentColor = Ink,
    )
}

@Composable
private fun CallRow(model: AppModel, call: SeenCall, deleting: Boolean) {
    val time = remember(call.time) { callTime(call.time) }
    val hidden = call.phone.isEmpty()
    PersonRow(if (hidden) "رقم مخفي" else call.caller.title, if (hidden) "" else Phones.pretty(call.phone, model.country), if (call.blocked) "اتحظرت، $time" else time, call.caller.kind, phone = true, onDelete = { model.deleteCalls(listOf(call)) }.takeIf { deleting }) { if (!hidden) model.openNumber = call.phone }
}

private fun colors(kind: Kind) = when (kind) {
    Kind.PERSON -> Faience to Ink
    Kind.BUSINESS -> Blue to Color.White
    Kind.SCAM -> Red to Color.White
    Kind.UNKNOWN -> Neutral to Ink
}

@Composable
private fun PersonRow(name: String, detail: String, time: String, kind: Kind, phone: Boolean, onDelete: (() -> Unit)? = null, onClick: () -> Unit) {
    val (back, front) = colors(kind)
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).background(back, RoundedCornerShape(14.dp)), Alignment.Center) {
            when (kind) {
                Kind.SCAM -> Icon(Icons.WARNING, front, 22)
                else -> Text(if (kind == Kind.UNKNOWN) "؟" else name.take(1), color = front, fontFamily = Alexandria, fontWeight = FontWeight.Bold, fontSize = 19.sp)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(name, color = if (kind == Kind.SCAM) Red else Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isEmpty()) Unit else if (phone) PhoneText(detail, size = 14, color = Muted) else Note(detail)
        }
        if (onDelete != null) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onDelete), Alignment.Center) { Icon(Icons.TRASH, Red, 22, "امسح $name") }
        } else if (time.isNotEmpty()) Text(time, color = Muted, fontSize = 13.sp)
    }
    HorizontalDivider(color = Line)
}

// ---- One number ----
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NumberScreen(model: AppModel, phone: String) {
    val context = LocalContext.current
    var caller by remember(phone) { mutableStateOf(model.calls.find { it.phone == phone }?.caller) }
    var complaint by rememberSaveable(phone) { mutableStateOf<Complaint?>(null) }
    var reported by rememberSaveable(phone) { mutableStateOf(false) }
    var reason by rememberSaveable(phone) { mutableStateOf("") }
    val saved = remember(phone) { model.app.contacts.nameOf(phone) }
    LaunchedEffect(phone) { model.lookup(phone) { caller = it } }

    val kind = caller?.kind ?: Kind.UNKNOWN
    val (back, front) = colors(if (kind == Kind.UNKNOWN && saved != null) Kind.PERSON else kind)
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxWidth().background(back).top(model).padding(start = 20.dp, end = 20.dp, bottom = 22.dp), Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(48.dp).clickable(role = Role.Button) { model.openNumber = null }, Alignment.CenterStart) { Icon(Icons.BACK, front, 26, "رجوع") }
            Text(
                if (kind == Kind.UNKNOWN) saved ?: if (caller == null) "بندوّر على الرقم" else caller!!.title else caller!!.title,
                color = front, fontFamily = Alexandria, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 41.sp,
            )
            PhoneText(Phones.pretty(phone, model.country), size = 19, color = front)
            val about = when (kind) {
                Kind.PERSON -> "كتب اسمه بنفسه، ورقمه متأكد."
                Kind.BUSINESS -> "نشاط موثق."
                Kind.SCAM -> listOfNotNull(caller?.complaint?.warning, "عدد اللي بلغوا: ${caller?.reporters}").joinToString(". ")
                Kind.UNKNOWN -> if (saved != null) "مسجل عندك على الموبايل." else if (caller != null) "الرقم مش على التطبيق، أو صاحبه مخفي اسمه." else null
            }
            about?.let { Note(it, color = front) }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(20.dp), Arrangement.spacedBy(18.dp)) {
            ErrorLine(model)
            if (kind == Kind.UNKNOWN && saved == null && caller != null) AskWho(model, phone)
            Panel {
                Subhead("اتصل بيه")
                Field(reason, { reason = it.take(80) }, "سبب المكالمة (اختياري)", placeholder = "بخصوص الشقة", keyboard = KeyboardOptions(imeAction = ImeAction.Done))
                Note("لو عنده التطبيق، السبب هيظهر له قبل ما يرد.")
                PrimaryButton("اتصل", enabled = !model.busy) {
                    model.call(phone, reason) { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null))) }
                }
            }
            Panel {
                if (reported) {
                    Subhead("وصلنا بلاغك، شكرًا")
                    Note("هنراجعه قبل ما يتحسب على الرقم، عشان محدش يتظلم ببلاغ كيدي.")
                    TextButton({ model.withdrawReport(phone) { reported = false } }, enabled = !model.busy) { Text("الغي البلاغ", color = Deep) }
                } else {
                    Subhead("ضايقك؟ بلّغ عنه")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Complaint.entries.forEach { c -> Choice(c.label, c == complaint, accent = Red) { complaint = c } }
                    }
                    PrimaryButton(if (complaint == null) "اختار السبب الأول" else "ابعت البلاغ", enabled = !model.busy && complaint != null) {
                        model.report(phone, complaint!!) { reported = true }
                    }
                }
            }
            SettingRow("احظر الرقم", if (model.canScreen) "مش هيرن عندك تاني." else "محتاج تفعّل هوية المتصل الأول.", model.isBlocked(phone), enabled = model.canScreen) { model.setBlocked(phone, it) }
        }
    }
}

// ---- What people call me ----
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Names(model: AppModel) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { model.loadMyNames() }
    val mine = model.myNames
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(Faience).top(model).padding(20.dp), Arrangement.spacedBy(14.dp)) {
            Headline("مسجلينك إيه؟")
            when {
                mine == null -> Text(if (model.error == null) "بنجمع الأسماء" else "مش عارفين نجيب الأسماء دلوقتي.")
                mine.names.isEmpty() -> Text("لسه محدش من اللي مسجلينك شارك الأسماء. ادعي أصحابك، وأول ما يوافقوا هتظهر هنا لوحدها.")
                else -> {
                    val current = mine.names.find { it.name == picked } ?: mine.names.first()
                    Text("عدد اللي مسجلينك وموجودين هنا: ${mine.total}. دوس على أي اسم.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        mine.names.forEachIndexed { i, group ->
                            val on = group == current
                            Row(
                                Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) Ink else Color.White).selectable(on, role = Role.RadioButton) { picked = group.name }
                                    .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 6.dp),
                                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
                            ) {
                                val front = if (on) Color.White else Ink
                                Text(group.name, Modifier.weight(1f, fill = false), color = front, fontFamily = Alexandria, fontWeight = FontWeight.Bold, fontSize = (if (i == 0) 24 else 19).sp, lineHeight = 34.sp)
                                Text("${group.count}", color = front, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            }
                        }
                    }
                    Text(if (current.count == 1) "واحد بس مسجلك كده" else "${current.count} مسجلينك كده", fontWeight = FontWeight.SemiBold)
                    Text("مش بنقول مين بالظبط، عشان محدش يتحرج.")
                }
            }
        }
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp)) {
            ErrorLine(model)
            Requests(model)
            Views(model)
            Subhead("ادعي أصحابك")
            Note("أول ما يدخلوا ويوافقوا، الاسم يظهر لك هنا لوحده.")
            PrimaryButton("ابعت دعوة") { context.shareText("جرّب تطبيق مين؟ بيعرّفك مين بيتصل بيك، والناس مسجلينك عندهم إيه.") }
        }
    }
}

internal fun android.content.Context.shareText(text: String) =
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))

// ---- Privacy ----
@Composable
fun Privacy(model: AppModel) = Page(model, "بياناتك تحت إيدك") {
    val context = LocalContext.current
    val me = model.me
    var confirming by rememberSaveable { mutableStateOf(false) }
    var saved by rememberSaveable { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) model.export { text -> context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }; saved = true }
    }
    ErrorLine(model)
    Column {
        SettingRow("اسمي يظهر وأنا بتصل", "للي مش مسجلني عندهم", me?.showNameOnCall == true, me != null && !model.busy) { model.setShowName(it) }
        CallCardSwitch(model)
        SettingRow("أظهر في البحث", "لو حد كتب رقمي كامل", me?.searchable == true, me != null && !model.busy) { model.setSearchable(it) }
        SharingSwitch(model, short = true)
    }
    Panel {
        Subhead("كارت المتصل")
        CallerIdSteps(model)
        if (model.canOverlay) {
            Note("جرّب شكل الكارت:")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietButton("شخص") { model.app.previewCard(Caller(Kind.PERSON, "كريم عادل", "بخصوص الشقة اللي معروضة للإيجار")) }
                QuietButton("نشاط") { model.app.previewCard(Caller(Kind.BUSINESS, "صيدلية النور", "طلبك جاهز، والمندوب قدام البيت")) }
                QuietButton("نصب") { model.app.previewCard(Caller(Kind.SCAM, complaint = Complaint.SCAM, reporters = 58)) }
            }
        }
    }
    QuietButton(if (saved) "النسخة اتحفظت" else "نزّل نسخة من بياناتي", Modifier.fillMaxWidth(), enabled = !model.busy) { save.launch("meen-data.json") }
    QuietButton("تسجيل خروج", Modifier.fillMaxWidth(), enabled = !model.busy) { model.signOut() }
    Panel {
        if (!confirming) {
            Subhead("امسح رقمي نهائيًا")
            Note("هنمسح حسابك واسمك وكل الأسماء اللي شاركتها، ومش هتظهر لحد تاني.")
            QuietButton("امسح رقمي", Modifier.fillMaxWidth(), color = Red) { confirming = true }
        } else {
            Subhead("متأكد؟ مش هنقدر نرجّعه")
            PrimaryButton("أيوه، امسح", enabled = !model.busy, color = Red) { model.deleteAccount() }
            QuietButton("سيبه", Modifier.fillMaxWidth()) { confirming = false }
        }
    }
}
