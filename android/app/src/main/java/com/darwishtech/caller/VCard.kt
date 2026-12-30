package com.darwishtech.caller

/** The text inside the card's QR code. Any phone's camera offers to save it as a contact. */
fun vCard(name: String, phone: String?, job: String?): String = buildString {
    append("BEGIN:VCARD\r\nVERSION:3.0\r\n")
    append("N:;").append(escape(name)).append(";;;\r\n")
    append("FN:").append(escape(name)).append("\r\n")
    if (phone != null) append("TEL;TYPE=CELL:").append(phone).append("\r\n")
    if (!job.isNullOrBlank()) append("TITLE:").append(escape(job)).append("\r\n")
    append("END:VCARD\r\n")
}

private fun escape(text: String) = text.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace(Regex("\\s*\\n\\s*"), " ")
