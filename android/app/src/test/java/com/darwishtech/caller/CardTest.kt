package com.darwishtech.caller

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CardTest {
    private fun clean(field: CardField, text: String) = Card.clean(field, text, "EG")

    @Test fun `accepts an account however it is given`() {
        listOf("darwish.tech", "@darwish.tech", "facebook.com/darwish.tech", "https://www.facebook.com/darwish.tech/?ref=share", "http://m.facebook.com/darwish.tech")
            .forEach { assertEquals(it, "darwish.tech", clean(CardField.FACEBOOK, it)) }
        assertEquals("darwish", clean(CardField.TIKTOK, "https://www.tiktok.com/@darwish?lang=ar"))
        assertEquals("darwish", clean(CardField.TELEGRAM, "t.me/darwish"))
        assertEquals("https://facebook.com/profile.php?id=1000123", clean(CardField.FACEBOOK, "https://www.facebook.com/profile.php?id=1000123&mibextid=x"))
        assertEquals("https://www.facebook.com/share/1AbC", clean(CardField.FACEBOOK, "https://www.facebook.com/share/1AbC/?mibextid=x"))
        assertEquals("https://vm.tiktok.com/ZMabc", clean(CardField.TIKTOK, "https://vm.tiktok.com/ZMabc/"))
    }

    @Test fun `turns wrong details away`() {
        assertNull(clean(CardField.FACEBOOK, "https://instagram.com/darwish"))
        assertNull(clean(CardField.FACEBOOK, "https://facebook.com.evil.example/darwish"))
        assertNull(clean(CardField.INSTAGRAM, "instagram.com"))
        assertNull(clean(CardField.INSTAGRAM, "اسم بالعربي"))
        assertNull(clean(CardField.EMAIL, "darwish@"))
        assertNull(clean(CardField.WEBSITE, "javascript://alert"))
        assertNull(clean(CardField.WHATSAPP, "123"))
        assertEquals("", clean(CardField.EMAIL, "  "))
    }

    @Test fun `tidies numbers and sites`() {
        assertEquals("+201001234567", clean(CardField.WHATSAPP, "٠١٠٠١٢٣٤٥٦٧"))
        assertEquals("https://darwish-tech.com", clean(CardField.WEBSITE, "darwish-tech.com"))
        assertEquals("https://wa.me/201001234567", CardField.WHATSAPP.linkFor("+201001234567"))
        assertEquals("https://tiktok.com/@darwish", CardField.TIKTOK.linkFor("darwish"))
    }

    @Test fun `writes a contact`() = assertEquals(
        "BEGIN:VCARD\r\nVERSION:3.0\r\nN:;أحمد علي;;;\r\nFN:أحمد علي\r\nTITLE:مهندس\\, مدير\r\nTEL;TYPE=CELL:+201001234567\r\n" +
            "item1.URL:https://instagram.com/ahmed\r\nitem1.X-ABLabel:Instagram\r\nADR;TYPE=WORK:;;5 ش النصر\\, القاهرة;;;;\r\nEND:VCARD\r\n",
        vCard("أحمد علي", linkedMapOf(CardField.JOB to "مهندس, مدير", CardField.PHONE to "+201001234567", CardField.INSTAGRAM to "ahmed", CardField.WORK_ADDRESS to "5 ش النصر, القاهرة")),
    )

    @Test fun `hidden details never leave the card`() {
        val card = Card(mapOf(CardField.HOME_ADDRESS to "بيتي", CardField.EMAIL to "a@b.com"))
        assertFalse("home is hidden until chosen", vCard("أحمد", card.visible("+201001234567")).contains("بيتي"))
        val shown = card.copy(hidden = setOf(CardField.PHONE, CardField.EMAIL)).visible("+201001234567")
        assertEquals(mapOf(CardField.HOME_ADDRESS to "بيتي"), shown)
        assertFalse(cardText("أحمد", shown, "EG").contains("a@b.com"))
    }

    @Test fun `a name cannot add fields of its own`() = assertFalse(vCard("أحمد\r\nTEL:123", emptyMap()).lines().any { it.startsWith("TEL") })

    @Test fun `is kept as it was`() {
        val card = Card(mapOf(CardField.COMPANY to "درويش \"تك\"", CardField.TIKTOK to "x_1"), setOf(CardField.PHONE))
        assertEquals(card, Card.fromJson(card.toJson()))
        assertTrue(Card.fromJson(Card().toJson()).hidden.contains(CardField.HOME_ADDRESS))
    }
}
