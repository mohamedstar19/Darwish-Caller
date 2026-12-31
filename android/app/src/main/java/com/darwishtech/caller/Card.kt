package com.darwishtech.caller

import android.util.Patterns
import java.net.URI
import java.net.URISyntaxException
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

enum class CardGroup(val title: String) { WORK("الشغل"), CONTACT("التواصل"), SOCIAL("السوشيال ميديا"), PLACE("العناوين") }

/** [hosts] and [link] are for social accounts: the sites a pasted link may be from, and how a user name becomes a link. */
enum class CardField(val label: String, val group: CardGroup, val hint: String = "", val hosts: List<String> = emptyList(), val link: String = "") {
    JOB("الوظيفة", CardGroup.WORK),
    COMPANY("الشركة أو النشاط", CardGroup.WORK),
    PHONE("رقم الموبايل", CardGroup.CONTACT),
    WHATSAPP("رقم الواتساب", CardGroup.CONTACT, "01001234567"),
    EMAIL("الإيميل", CardGroup.CONTACT, "name@example.com"),
    WEBSITE("الموقع", CardGroup.CONTACT, "example.com"),
    FACEBOOK("فيسبوك", CardGroup.SOCIAL, "اسم الحساب أو اللينك", listOf("facebook.com", "fb.com", "fb.me"), "https://facebook.com/"),
    INSTAGRAM("إنستجرام", CardGroup.SOCIAL, "اسم الحساب أو اللينك", listOf("instagram.com"), "https://instagram.com/"),
    TIKTOK("تيك توك", CardGroup.SOCIAL, "اسم الحساب أو اللينك", listOf("tiktok.com"), "https://tiktok.com/@"),
    TELEGRAM("تليجرام", CardGroup.SOCIAL, "اسم الحساب أو اللينك", listOf("t.me", "telegram.me"), "https://t.me/"),
    WORK_ADDRESS("عنوان الشغل", CardGroup.PLACE),
    HOME_ADDRESS("عنوان البيت", CardGroup.PLACE);

    /** Everything is typed with Latin letters or digits except names and addresses. */
    val latin get() = group == CardGroup.CONTACT || group == CardGroup.SOCIAL
    val maxLength get() = if (group == CardGroup.PLACE) 120 else if (group == CardGroup.WORK) 60 else 200
}

/**
 * The user's business card. It is kept on the phone, and only what is not in [hidden] is ever shown or shared.
 * PHONE is not in [values]: it is the verified number of the account.
 */
data class Card(val values: Map<CardField, String> = emptyMap(), val hidden: Set<CardField> = setOf(CardField.HOME_ADDRESS)) {
    fun visible(phone: String): Map<CardField, String> =
        CardField.entries.filter { it !in hidden }.mapNotNull { f -> (if (f == CardField.PHONE) phone else values[f])?.let { f to it } }.toMap()

    fun toJson() = JSONObject().put("values", JSONObject(values.mapKeys { it.key.name })).put("hidden", JSONArray(hidden.map { it.name })).toString()

    companion object {
        fun fromJson(text: String): Card {
            val json = JSONObject(text)
            val values = json.getJSONObject("values")
            val hidden = json.getJSONArray("hidden").let { list -> List(list.length()) { list.getString(it) } }
            return Card(CardField.entries.filter { values.has(it.name) }.associateWith { values.getString(it.name) }, CardField.entries.filter { it.name in hidden }.toSet())
        }

        /** The tidy form of what was typed, "" when nothing was, and null when it cannot be right. */
        fun clean(field: CardField, typed: String, country: String): String? {
            val text = typed.trim().replace(Regex("\\s+"), " ")
            if (text.isEmpty()) return ""
            return when (field) {
                CardField.WHATSAPP -> Phones.e164(text, country)
                CardField.EMAIL -> text.takeIf { Patterns.EMAIL_ADDRESS.matcher(it).matches() }
                CardField.WEBSITE -> secure(text)?.takeIf { Patterns.WEB_URL.matcher(it).matches() }
                else -> if (field.hosts.isEmpty()) text else account(field, text)
            }
        }

        private fun secure(text: String) = when {
            text.startsWith("https://", true) || text.startsWith("http://", true) -> text
            "://" in text || ' ' in text -> null
            else -> "https://$text"
        }

        private val userName = Regex("[A-Za-z0-9._-]{2,60}")

        /** A user name when there is one, otherwise a whole link such as facebook.com/share/... */
        private fun account(field: CardField, text: String): String? {
            text.removePrefix("@").takeIf { userName.matches(it) && field.hosts.none { host -> it.equals(host, true) } }?.let { return it }
            val uri = try { URI(secure(text) ?: return null) } catch (_: URISyntaxException) { return null }
            val host = uri.host?.lowercase() ?: return null
            if (field.hosts.none { host == it || host.endsWith(".$it") }) return null
            val path = uri.path.orEmpty().trim('/')
            if (path.isEmpty()) return null
            // Facebook gives people without a user name a numbered link. Other parameters only track who shared it.
            if (path == "profile.php") return Regex("(?:^|&)id=(\\d+)").find(uri.query.orEmpty())?.let { "https://facebook.com/profile.php?id=${it.groupValues[1]}" }
            // Short links, such as vm.tiktok.com/..., are not user names.
            val home = field.hosts.any { host == it || host == "www.$it" || host == "m.$it" } && host != "fb.me"
            return if (home && userName.matches(path.removePrefix("@"))) path.removePrefix("@") else "https://$host/$path"
        }
    }
}

/** Where a tap on this detail goes. Null for plain text. */
fun CardField.linkFor(value: String): String? = when {
    this == CardField.PHONE -> "tel:$value"
    this == CardField.WHATSAPP -> "https://wa.me/${value.filter(Char::isDigit)}"
    this == CardField.EMAIL -> "mailto:$value"
    this == CardField.WEBSITE || value.startsWith("https://") && hosts.isNotEmpty() -> value
    hosts.isNotEmpty() -> link + value
    else -> null
}

/** The card as a message. */
fun cardText(name: String, details: Map<CardField, String>, country: String) = buildList {
    add(name)
    listOfNotNull(details[CardField.JOB], details[CardField.COMPANY]).joinToString("، ").takeIf { it.isNotEmpty() }?.let(::add)
    details.filterKeys { it.group != CardGroup.WORK }.forEach { (field, value) ->
        val shown = when (field) {
            CardField.PHONE -> Phones.pretty(value, country)
            CardField.EMAIL -> value
            else -> field.linkFor(value) ?: value
        }
        add("${field.label}: $shown")
    }
}.joinToString("\n")

/** The text inside the card's QR code and contact file. Any phone's camera offers to save it as a contact. A QR code has no room for [photo]. */
fun vCard(name: String, details: Map<CardField, String>, photo: ByteArray? = null): String = buildString {
    fun line(text: String) = append(text).append("\r\n")
    var labelled = 0
    line("BEGIN:VCARD")
    line("VERSION:3.0")
    line("N:;${escape(name)};;;")
    line("FN:${escape(name)}")
    details.forEach { (field, value) ->
        val text = escape(value)
        when (field) {
            CardField.JOB -> line("TITLE:$text")
            CardField.COMPANY -> line("ORG:$text")
            CardField.PHONE -> line("TEL;TYPE=CELL:$text")
            CardField.EMAIL -> line("EMAIL:$text")
            CardField.WEBSITE -> line("URL:$text")
            CardField.WORK_ADDRESS -> line("ADR;TYPE=WORK:;;$text;;;;")
            CardField.HOME_ADDRESS -> line("ADR;TYPE=HOME:;;$text;;;;")
            else -> {
                // iPhones show the label next to the link. Other phones ignore it and keep the link.
                labelled++
                line("item$labelled.URL:${escape(field.linkFor(value)!!)}")
                line("item$labelled.X-ABLabel:${field.name.lowercase().replaceFirstChar(Char::uppercase)}")
            }
        }
    }
    // Long lines go on in the next one, after a space.
    if (photo != null) line("PHOTO;ENCODING=b;TYPE=JPEG:${Base64.getEncoder().encodeToString(photo)}".chunked(74).joinToString("\r\n "))
    line("END:VCARD")
}

private fun escape(text: String) = text.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace(Regex("\\s*[\\r\\n]+\\s*"), " ")
