package com.darwishtech.caller

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class VCardTest {
    @Test fun `writes a contact`() = assertEquals(
        "BEGIN:VCARD\r\nVERSION:3.0\r\nN:;أحمد علي;;;\r\nFN:أحمد علي\r\nTEL;TYPE=CELL:+201001234567\r\nTITLE:مهندس\\, القاهرة\r\nEND:VCARD\r\n",
        vCard("أحمد علي", "+201001234567", "مهندس, القاهرة"),
    )

    @Test fun `leaves the number out when it is hidden`() = assertFalse(vCard("أحمد", null, "").contains("TEL"))

    @Test fun `a name cannot add fields of its own`() = assertFalse(vCard("أحمد\nTEL:123", null, null).lines().any { it.startsWith("TEL") })
}
