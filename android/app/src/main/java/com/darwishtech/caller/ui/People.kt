package com.darwishtech.caller.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darwishtech.caller.AppModel
import com.darwishtech.caller.Phones
import com.darwishtech.caller.callTime

/** People who asked me to say who I am, and those I said yes to. Shows nothing when there are none. */
@Composable
fun Requests(model: AppModel) {
    val (accepted, waiting) = model.requests.partition { it.accepted }
    if (waiting.isNotEmpty()) Panel {
        Subhead("عايزين يعرفوا إنت مين")
        Note("لو وافقت، اسمك يظهر له حتى لو مخفي. لو رفضت، مش هنقوله ومش هيقدر يطلب تاني.")
        waiting.forEach { request ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(request.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                PhoneText(Phones.pretty(request.phone, model.country), size = 15, color = Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuietButton("وافق", enabled = !model.busy) { model.answerRequest(request, true) }
                    QuietButton("ارفض", enabled = !model.busy, color = Red) { model.answerRequest(request, false) }
                }
                HorizontalDivider(Modifier.padding(top = 4.dp), color = Line)
            }
        }
    }
    if (accepted.isNotEmpty()) Panel {
        Subhead("وافقت يشوفوا اسمك")
        accepted.forEach { request ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(request.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    PhoneText(Phones.pretty(request.phone, model.country), size = 15, color = Muted)
                }
                QuietButton("ارجع في كلامك", enabled = !model.busy, color = Red) { model.answerRequest(request, false) }
            }
        }
    }
}

/** What people agree to. Update VIEWS_CONSENT_VERSION with it. */
private const val VIEWS_CONSENT = "لو فتحتها، اللي تفتح صفحة رقمه في التطبيق يشوف اسمك ووقتها، وإنت تشوف اللي فتحوا صفحتك. ده بين اللي مفعّلينها بس، وبيتمسح بعد 30 يوم. لو قفلتها، بتبقى خفي واللي اتسجل بيتمسح."

@Composable
fun Views(model: AppModel) = Panel {
    val on = model.me?.showViews == true
    SettingRow("مين شاف بروفايلي", VIEWS_CONSENT, on, enabled = !model.busy && model.me != null) { model.setShowViews(it) }
    if (!on) Note("إنت دلوقتي خفي: محدش بيعرف إنك فتحت صفحته.")
    else if (model.views.isEmpty()) Note("لسه محدش من اللي مفعّلينها فتح صفحتك.")
    else model.views.forEach { view ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(view.name, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(callTime(view.time), color = Muted, fontSize = 13.sp)
        }
    }
}

/** For a number nobody knows. Says the same thing whatever happens on the other side. */
@Composable
fun AskWho(model: AppModel, phone: String) = Panel {
    var asked by rememberSaveable(phone) { mutableStateOf(false) }
    Subhead(if (asked) "طلبك اتبعت" else "عايز تعرف ده مين؟")
    Note(
        if (asked) "لو صاحب الرقم على التطبيق ووافق، اسمه هيظهر لك لما تفتح الصفحة دي تاني. ومش بنقول لو رفض أو مش على التطبيق."
        else "اطلب منه يعرّفك بنفسه. هيشوف اسمك ورقمك، وهو اللي يوافق أو يرفض.",
    )
    if (!asked) QuietButton("ابعت طلب تعارف", Modifier.fillMaxWidth(), enabled = !model.busy) { model.requestName(phone) { asked = true } }
}
