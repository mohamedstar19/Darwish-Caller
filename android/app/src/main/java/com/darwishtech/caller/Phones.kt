package com.darwishtech.caller

import android.telephony.PhoneNumberUtils

data class Country(val code: String, val name: String, val dial: String)

object Phones {
    /** The same list the server accepts. */
    val countries = listOf(
        Country("EG", "مصر", "+20"), Country("SA", "السعودية", "+966"), Country("AE", "الإمارات", "+971"),
        Country("KW", "الكويت", "+965"), Country("QA", "قطر", "+974"), Country("BH", "البحرين", "+973"),
        Country("OM", "عمان", "+968"), Country("JO", "الأردن", "+962"), Country("LB", "لبنان", "+961"),
        Country("IQ", "العراق", "+964"), Country("PS", "فلسطين", "+970"), Country("SY", "سوريا", "+963"),
        Country("YE", "اليمن", "+967"), Country("LY", "ليبيا", "+218"), Country("TN", "تونس", "+216"),
        Country("DZ", "الجزائر", "+213"), Country("MA", "المغرب", "+212"), Country("SD", "السودان", "+249"),
        Country("MR", "موريتانيا", "+222"), Country("SO", "الصومال", "+252"), Country("DJ", "جيبوتي", "+253"),
        Country("KM", "جزر القمر", "+269"),
    )

    /** Null when the text is not a valid number. */
    fun e164(number: String, country: String): String? = PhoneNumberUtils.formatNumberToE164(latinDigits(number), country)

    /** Local spelling for a number at home, international for the rest. */
    fun pretty(number: String, country: String): String {
        val full = e164(number, country)
        val dial = countries.find { it.code == country }?.dial
        val local = if (full != null && dial != null && full.startsWith(dial)) {
            val rest = full.removePrefix(dial)
            // Most countries here write a leading zero at home. Lebanon only does for its seven-digit numbers.
            val withZero = "0$rest".takeUnless { country == "LB" && rest.length == 8 }
            listOfNotNull(withZero, rest).find { e164(it, country) == full }
        } else null
        return PhoneNumberUtils.formatNumber(local ?: full ?: number, country) ?: number
    }

    fun latinDigits(text: String) = text.map { c -> if (c.isDigit()) Character.digit(c, 10).digitToChar() else c }.joinToString("")
}
