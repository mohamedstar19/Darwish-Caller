package com.darwishtech.caller

import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class CallTimeTest {
    private val now = ZonedDateTime.parse("2026-01-02T15:05:00+02:00[Africa/Cairo]")
    private fun at(time: ZonedDateTime) = callTime(time.toInstant().toEpochMilli(), now)

    @Test fun `is short and clear`() {
        assertEquals("3:05 م", at(now))
        assertEquals("12:10 ص", at(now.withHour(0).withMinute(10)))
        assertEquals("امبارح", at(now.minusDays(1)))
        assertEquals("31/12/2025", at(now.minusDays(2)))
    }
}
