package com.darwishtech.caller

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NameMatchTest {
    private fun finds(name: String, vararg queries: String) = queries.forEach { assertTrue("$it should find $name", NameMatch.matches(name, it)) }
    private fun misses(name: String, vararg queries: String) = queries.forEach { assertFalse("$it should not find $name", NameMatch.matches(name, it)) }

    @Test fun `finds Arabic names typed in Latin letters`() {
        finds("محمد علي", "mohamed", "Muhammad", "Mohammed Ali", "mohamed aly")
        finds("أحمد الشغل", "ahmed", "Ahmad")
        finds("خالد", "khaled", "Khalid")
        finds("شيماء", "shaimaa", "Shimaa")
        finds("فاطمة", "fatma", "Fatima", "fatmah")
        finds("مصطفى", "mostafa", "Mustafa")
        finds("عمر", "omar")
        finds("يوسف", "youssef", "Yusuf")
        finds("كريم", "kareem", "karim")
    }

    @Test fun `finds Latin names typed in Arabic letters`() {
        finds("Mohamed Work", "محمد")
        finds("Khaled Plumber", "خالد")
        finds("Tharwat", "ثروت")
    }

    @Test fun `ignores the usual Arabic spelling differences`() {
        finds("أحمد", "احمد", "اَحمد")
        finds("فاطمة", "فاطمه")
        finds("مصطفى", "مصطفي")
    }

    @Test fun `finds part of a name while it is being typed`() = finds("محمد علي", "محم", "moh", "علي")

    @Test fun `does not match unrelated names`() {
        misses("محمد علي", "khaled", "سارة", "")
        misses("سارة", "mohamed", "   ")
        misses("خالد", "ahmed")
    }
}
