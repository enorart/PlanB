package com.example.planb.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class FormatTest {

    private fun paris(text: String) = LocalDateTime.parse(text).atZone(PARIS).toInstant()

    @Test
    fun `heure affichee - les secondes sont tronquees, jamais arrondies`() {
        for (s in listOf("00", "02", "26", "30", "59")) {
            assertEquals("08:05", paris("2026-11-09T08:05:$s").hhmm())
        }
        assertEquals("08:06", paris("2026-11-09T08:06:00").hhmm())
    }
}
