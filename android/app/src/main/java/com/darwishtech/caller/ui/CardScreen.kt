package com.darwishtech.caller.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.darwishtech.caller.AppModel
import com.darwishtech.caller.Card
import com.darwishtech.caller.CardField
import com.darwishtech.caller.CardGroup
import com.darwishtech.caller.Me
import com.darwishtech.caller.Phones
import com.darwishtech.caller.cardText
import com.darwishtech.caller.decodePhoto
import com.darwishtech.caller.linkFor
import com.darwishtech.caller.readPhoto
import com.darwishtech.caller.vCard
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MyCard(model: AppModel) {
    val me = model.me
    var editing by rememberSaveable { mutableStateOf(false) }
    if (me != null && editing) {
        BackHandler { editing = false }
        Page(model, "بيانات الكارت") { Editor(model, me) { editing = false } }
    } else {
        Page(model, "كارتي") {
            ErrorLine(model)
            if (me != null) CardView(model, me) { editing = true }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.CardView(model: AppModel, me: Me, onEdit: () -> Unit) {
    val context = LocalContext.current
    val name = me.name.orEmpty()
    val details = model.card.visible(me.phone)
    val contact = vCard(name, details)
    val code = remember(contact) { QRCodeWriter().encode(contact, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 3)) }

    Column(Modifier.fillMaxWidth().background(Blue, RoundedCornerShape(22.dp)).padding(22.dp), Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            model.photo?.let { Photo(it, Modifier.size(84.dp).border(2.dp, Color.White, CircleShape)) }
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(name, color = Color.White, fontFamily = Alexandria, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 40.sp)
                details[CardField.JOB]?.let { Text(it, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
                details[CardField.COMPANY]?.let { Text(it, color = Color.White, fontSize = 17.sp) }
            }
        }
        details.filterKeys { it in listOf(CardField.PHONE, CardField.EMAIL, CardField.WEBSITE) }.forEach { (field, value) ->
            val shown = if (field == CardField.PHONE) Phones.pretty(value, model.country) else value.substringAfter("://")
            PhoneText(shown, Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { context.open(field.linkFor(value)) }.fillMaxWidth().padding(vertical = 4.dp), color = Color.White)
        }
        details.filterKeys { it.group == CardGroup.PLACE }.forEach { (field, value) ->
            Text("${field.label}: $value", color = Color.White, fontSize = 15.sp, lineHeight = 24.sp)
        }
        val accounts = details.filterKeys { it == CardField.WHATSAPP || it.group == CardGroup.SOCIAL }
        if (accounts.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
            accounts.forEach { (field, value) ->
                Box(
                    Modifier.clip(RoundedCornerShape(12.dp)).border(1.5.dp, Color.White, RoundedCornerShape(12.dp)).clickable(role = Role.Button) { context.open(field.linkFor(value)) }
                        .heightIn(min = 44.dp).padding(horizontal = 14.dp),
                    Alignment.Center,
                ) { Text(if (field == CardField.WHATSAPP) "واتساب" else field.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        Qr(code, Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp).widthIn(max = 300.dp).fillMaxWidth())
    }
    Note("أي حد يصوّر الكود بكاميرا موبايله، يقدر يسجل كل البيانات دي عنده على طول." + if (model.photo != null) " الصورة بتوصل لو بعته كجهة اتصال." else "")
    if (code.width > CROWDED) Note("الكود فيه بيانات كتير، وممكن ياخد وقت لحد ما الكاميرا تقراه. لو حصل، اخفي اللي مش محتاجه من التعديل.")
    PrimaryButton("ابعت الكارت كرسالة") { context.shareText(cardText(name, details, model.country)) }
    QuietButton("ابعته كجهة اتصال", Modifier.fillMaxWidth()) { context.shareContact(vCard(name, details, model.photo)) }
    QuietButton("عدّل البيانات", Modifier.fillMaxWidth(), onClick = onEdit)
    Panel {
        CallCardSwitch(model)
        if (me.callCard && model.canOverlay) QuietButton("شوف شكله وقت الرنة", Modifier.fillMaxWidth()) { model.previewCallCard() }
    }
}

/** Showing the photo, job and company to strangers. It works together with showing the name, so it can only be turned on after it. */
@Composable
internal fun CallCardSwitch(model: AppModel) {
    val me = model.me
    val on = me?.callCard == true
    val note = when {
        me?.showNameOnCall == false -> "شغّل \"اسمي يظهر وأنا بتصل\" من الخصوصية الأول."
        else -> "للي مش مسجلني عندهم. بيتحفظوا على السيرفر، وأي حد عنده التطبيق ورقمك ممكن يشوفهم."
    }
    SettingRow("صورتي وشغلي يظهروا وقت الرنة", note, on, me != null && !model.busy && (on || me.showNameOnCall)) { model.setCallCard(it) }
}

@Composable
private fun Editor(model: AppModel, me: Me, onDone: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(me.name.orEmpty()) }
    // Plain maps of text, so that they survive turning the phone.
    var typed by rememberSaveable { mutableStateOf(HashMap(model.card.values.map { (f, v) -> f.name to if (f == CardField.WHATSAPP) Phones.pretty(v, model.country) else v }.toMap())) }
    var hidden by rememberSaveable { mutableStateOf(HashSet(model.card.hidden.map { it.name })) }
    var wrong by rememberSaveable { mutableStateOf(HashSet<String>()) }
    var photo by rememberSaveable { mutableStateOf(model.photo) }
    var photoFailed by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val read = withContext(Dispatchers.IO) { readPhoto(context, uri) }
            photoFailed = read == null
            if (read != null) photo = read
        }
    }

    Note("املا اللي يناسبك بس. الزرار اللي جنب كل بيان بيظهره على الكارت أو يخفيه. البيانات دي محفوظة على موبايلك، ولو سجلت خروج بتتمسح." + if (me.callCard) " صورتك ووظيفتك وشركتك محفوظين على السيرفر كمان، عشان بيظهروا وقت الرنة." else "")
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        photo?.let { Photo(it, Modifier.size(84.dp)) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            QuietButton(if (photo == null) "ضيف صورتك" else "غيّر الصورة", Modifier.fillMaxWidth()) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            if (photo != null) QuietButton("شيل الصورة", Modifier.fillMaxWidth()) { photo = null }
        }
    }
    if (photoFailed) Note("الصورة دي مش بتفتح. جرّب صورة تانية.", color = Red)
    Field(name, { name = it.take(60) }, "الاسم", keyboard = KeyboardOptions(imeAction = ImeAction.Next))
    CardGroup.entries.forEach { group ->
        Subhead(group.title, Modifier.padding(top = 8.dp))
        CardField.entries.filter { it.group == group }.forEach { field ->
            val on = field.name !in hidden
            val toggle = @Composable {
                Toggle("${field.label} يظهر على الكارت", on) { hidden = HashSet(if (it) hidden - field.name else hidden + field.name) }
            }
            if (field == CardField.PHONE) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(field.label, fontWeight = FontWeight.SemiBold)
                        PhoneText(Phones.pretty(me.phone, model.country), color = Muted)
                    }
                    toggle()
                }
                HorizontalDivider(color = Line)
            } else {
                Column {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Field(
                            typed[field.name].orEmpty(),
                            { text -> typed = HashMap(typed + (field.name to text.take(field.maxLength))); wrong = HashSet(wrong - field.name) },
                            field.label, Modifier.weight(1f), placeholder = field.hint, digits = field.latin, hintDigits = field.group == CardGroup.CONTACT,
                            keyboard = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None, autoCorrectEnabled = !field.latin, imeAction = ImeAction.Next,
                                keyboardType = when {
                                    field == CardField.WHATSAPP -> KeyboardType.Phone
                                    field == CardField.EMAIL -> KeyboardType.Email
                                    field.latin -> KeyboardType.Uri
                                    else -> KeyboardType.Text
                                },
                            ),
                        )
                        toggle()
                    }
                    if (field.name in wrong) Note(
                        when {
                            field == CardField.WHATSAPP -> "الرقم مش صحيح."
                            field == CardField.EMAIL -> "الإيميل مش مظبوط."
                            field == CardField.WEBSITE -> "العنوان مش مظبوط. اكتبه زي example.com"
                            else -> "اكتب اسم الحساب بالإنجليزي، أو انسخ لينك من ${field.label}."
                        },
                        color = Red,
                    )
                }
            }
        }
    }
    if (wrong.isNotEmpty()) Note("فيه بيانات محتاجة تتصلح فوق.", color = Red)
    ErrorLine(model)
    PrimaryButton(if (model.busy) "ثانية واحدة" else "احفظ الكارت", enabled = !model.busy && name.isNotBlank()) {
        val cleaned = CardField.entries.associateWith { Card.clean(it, typed[it.name].orEmpty(), model.country) }
        wrong = HashSet(cleaned.filterValues { it == null }.keys.map { it.name })
        if (wrong.isEmpty()) {
            val values = cleaned.mapNotNull { (field, value) -> if (value.isNullOrEmpty()) null else field to value }.toMap()
            model.saveCard(name, Card(values, CardField.entries.filter { it.name in hidden }.toSet()), photo, onDone)
        }
    }
    QuietButton("سيبه زي ما كان", Modifier.fillMaxWidth(), onClick = onDone)
}

@Composable
private fun Photo(jpeg: ByteArray, modifier: Modifier) {
    val picture = remember(jpeg) { decodePhoto(jpeg)?.asImageBitmap() } ?: return
    Image(picture, "صورتك", modifier.clip(CircleShape), contentScale = ContentScale.Crop)
}

/** Above this many squares a side, some cameras need a moment. */
private const val CROWDED = 111

@Composable
private fun Qr(code: BitMatrix, modifier: Modifier) =
    Canvas(modifier.aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(Color.White).semantics { contentDescription = "كود QR فيه بياناتك" }) {
        // Whole pixels, so no hairlines show between the squares.
        val cell = kotlin.math.floor(size.width / code.width)
        val edge = kotlin.math.floor((size.width - cell * code.width) / 2)
        for (y in 0 until code.height) for (x in 0 until code.width) {
            if (code[x, y]) drawRect(Ink, Offset(edge + x * cell, edge + y * cell), Size(cell, cell))
        }
    }

private fun Context.open(link: String?) {
    try {
        startActivity(Intent(if (link?.startsWith("tel:") == true) Intent.ACTION_DIAL else Intent.ACTION_VIEW, Uri.parse(link ?: return)))
    } catch (_: ActivityNotFoundException) {
        // No app for this kind of link.
    }
}

private fun Context.shareContact(contact: String) {
    val file = File(cacheDir, "card").apply { mkdirs() }.resolve("contact.vcf").apply { writeText(contact) }
    val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("text/x-vcard").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri) // The share sheet itself needs to read the file as well.
    startActivity(Intent.createChooser(send, null))
}
