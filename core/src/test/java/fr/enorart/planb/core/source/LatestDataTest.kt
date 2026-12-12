package fr.enorart.planb.core.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class LatestDataTest {

    @Test
    fun `anti-rebond manuel - 10 s, donnees reutilisees jusqu'a 10 s incluses`() {
        val fetchedAt = Instant.parse("2026-12-12T07:00:00Z")
        assertEquals(Duration.ofSeconds(10), LatestData.MANUAL_REFRESH_MIN_INTERVAL)
        assertTrue(LatestData.isTooRecentToRefresh(fetchedAt, fetchedAt.plusSeconds(10)))
        assertFalse(LatestData.isTooRecentToRefresh(fetchedAt, fetchedAt.plusSeconds(11)))
    }
}
