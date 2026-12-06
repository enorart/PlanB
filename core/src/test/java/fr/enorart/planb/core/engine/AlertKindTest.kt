package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.Disruption
import fr.enorart.planb.core.model.DisruptionEffect
import org.junit.Assert.assertEquals
import org.junit.Test

class AlertKindTest {

    private fun disruption(effect: DisruptionEffect, works: Boolean) =
        Disruption("1", "titre", null, effect, works, false, emptyList(), emptyList(), null)

    @Test
    fun `travaux d'abord, meme bloquants, puis interruption, puis perturbation`() {
        assertEquals(AlertKind.WORKS, disruption(DisruptionEffect.NO_SERVICE, works = true).kind)
        assertEquals(AlertKind.WORKS, disruption(DisruptionEffect.DELAYS, works = true).kind)
        assertEquals(AlertKind.INTERRUPTION, disruption(DisruptionEffect.NO_SERVICE, works = false).kind)
        assertEquals(AlertKind.DISRUPTION, disruption(DisruptionEffect.DELAYS, works = false).kind)
        assertEquals(AlertKind.DISRUPTION, disruption(DisruptionEffect.OTHER, works = false).kind)
    }
}
