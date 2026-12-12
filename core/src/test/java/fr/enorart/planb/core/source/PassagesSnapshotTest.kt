package fr.enorart.planb.core.source

import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class PassagesSnapshotTest {

    private val t0 = Instant.parse("2026-11-09T08:00:00Z")
    private val maxAge = Duration.ofSeconds(60)

    private fun ride(from: String, to: String) = Segment.Ride("L", "L", from, to, from, to, Duration.ofMinutes(5))
    private val aller = Journey("aller", "Aller", listOf(RouteOption("a", "a", listOf(ride("A", "B")))))
    private val retour = Journey("retour", "Retour", listOf(RouteOption("r", "r", listOf(ride("B", "A")))))
    /** Retour par une autre gare (Z), non interrogée. */
    private val retourParZ = Journey("retour", "Retour", listOf(RouteOption("z", "z", listOf(ride("Z", "A")))))

    private val snapshot = PassagesSnapshot(
        visitsByStop = mapOf("A" to emptyList()),
        errors = mapOf("B" to "HTTP 500"),
        fetchedAt = t0,
    )

    @Test
    fun `meme gares dans l'autre sens et instantane recent - reutilisable`() {
        assertTrue(snapshot.canServe(aller, t0.plusSeconds(30), maxAge))
        assertTrue(snapshot.canServe(retour, t0.plusSeconds(60), maxAge))
    }

    @Test
    fun `instantane trop ancien - non`() {
        assertFalse(snapshot.canServe(retour, t0.plusSeconds(61), maxAge))
    }

    @Test
    fun `arret non interroge - non`() {
        assertFalse(snapshot.canServe(retourParZ, t0.plusSeconds(10), maxAge))
    }
}
