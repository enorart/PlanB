package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

class JourneyEditingTest {

    private val journey = SampleJourneys.ALL.first()
    private val option = journey.options.single()   // marche, train, métro (correspondance), marche
    private fun min(m: Long) = Duration.ofMinutes(m)
    private val paris = ZoneId.of("Europe/Paris")

    @Test
    fun `cout - une requete par gare, quota divise`() {
        assertEquals(4, journey.refreshCost)   // S:A, S:B, S:B2, S:C
        assertEquals(0, SampleJourneys.ALL[1].refreshCost)   // aucune option
    }

    @Test
    fun `marche, marge et frequence modifiees sans toucher au reste`() {
        val edited = option.withWalk(0, min(12)).withTransferMargin(2, min(6)).withFallbackHeadway(2, min(7))
        assertEquals(min(12), (edited.segments[0] as Segment.Walk).duration)
        val metro = edited.segments[2] as Segment.Ride
        assertEquals(min(6), metro.transferMargin)
        assertEquals(min(7), metro.fallbackHeadway)
        assertEquals(option.segments[1], edited.segments[1])
        assertEquals(option.segments[3], edited.segments[3])
    }

    @Test
    fun `valeurs bornees - pas de duree negative, frequence au moins 1 min`() {
        assertEquals(Duration.ZERO, (option.withWalk(0, min(-3)).segments[0] as Segment.Walk).duration)
        assertEquals(min(1), (option.withFallbackHeadway(2, Duration.ZERO).segments[2] as Segment.Ride).fallbackHeadway)
    }

    @Test
    fun `identifiant stable - meme enchainement, meme id`() {
        val same = option.copy(id = "autre", name = "Autre").withWalk(0, min(20))
        assertEquals(option.stableId(), same.stableId())
        assertTrue(option.stableId() != option.withoutSegment(2).stableId())
    }

    @Test
    fun `option remplacee par id, sinon ajoutee, retrait par id`() {
        val renamed = option.copy(name = "Renommée")
        assertEquals(listOf(renamed), journey.withOption(renamed).options)
        val other = option.copy(id = "autre")
        assertEquals(listOf(option.id, "autre"), journey.withOption(other).options.map { it.id })
        assertEquals(emptyList<RouteOption>(), journey.withoutOption(option.id).options)
        assertEquals(journey, journey.withoutOption("inconnue"))
    }

    @Test
    fun `correspondance - seulement un trajet qui suit un trajet`() {
        assertFalse(option.isTransfer(1))
        assertTrue(option.isTransfer(2))
        assertFalse(option.isTransfer(3))
    }

    @Test
    fun `signature - lignes et arrets des trajets seulement`() {
        assertEquals("L:TRAIN|S:A|S:B>L:METRO|S:B2|S:C", option.signature)
        // Autre id, autre nom, autres marches et marges : même enchaînement.
        val same = option.copy(id = "autre", name = "Autre").withWalk(0, min(20)).withTransferMargin(2, min(9))
        assertEquals(option.signature, same.signature)
    }

    @Test
    fun `ajout d'options - doublons ignores, ajout a la fin`() {
        val same = option.copy(id = "copie", name = "Copie")
        val other = RouteOption("train", "Train", listOf(Segment.Ride("L:TRAIN", "T", "S:A", "S:D", "Gare A", "Gare D", min(30))))
        val updated = journey.withAddedOptions(listOf(same, other, other.copy(id = "train-2")))
        assertEquals(listOf(option.id, "train"), updated.options.map { it.id })
        assertEquals(journey.origin, updated.origin)
    }

    private fun h(from: String, to: String) = Segment.Ride("L:H", "H", "S:$from", "S:$to", from, to, min(10))

    @Test
    fun `retirer le T8 de H + H + T8 - il reste H + H, marches fusionnees et libelles a jour`() {
        val t8 = Segment.Ride("L:T8", "T8", "S:SDG", "S:PDP", "Saint-Denis - Gare", "Porte de Paris", min(6), transferMargin = min(4))
        val option = RouteOption(
            "x", "H + H + T8",
            listOf(Segment.Walk(min(8), "Domicile → Taverny"), h("Taverny", "Épinay"), h("Épinay", "Saint-Denis"), t8, Segment.Walk(min(3), "Porte de Paris → Travail")),
        )
        val edited = option.withoutSegment(3).withSegment(3, Segment.Walk(min(15), "")).normalized("Domicile", "Travail")
        assertEquals("H + H", edited.autoName())
        assertEquals(4, edited.segments.size)
        assertEquals(Segment.Walk(min(8), "Domicile → Taverny"), edited.segments.first())
        assertEquals(Segment.Walk(min(15), "Saint-Denis → Travail"), edited.segments.last())
    }

    @Test
    fun `option vide puis trajets ajoutes - marches au debut et a la fin`() {
        val empty = RouteOption("n", "", emptyList()).normalized()
        assertEquals(listOf(Segment.Walk(Duration.ZERO, ""), Segment.Walk(Duration.ZERO, "")), empty.segments)
        val built = empty.withRideAdded(h("Taverny", "Épinay")).withRideAdded(h("Épinay", "Saint-Denis")).normalized(null, "Travail")
        assertEquals(listOf("Walk", "Ride", "Ride", "Walk"), built.segments.map { it::class.simpleName })
        assertEquals("Départ → Taverny", (built.segments.first() as Segment.Walk).label)
        assertEquals("Saint-Denis → Travail", (built.segments.last() as Segment.Walk).label)
    }

    @Test
    fun `retirer le seul trajet entre deux marches - une seule marche, durees additionnees`() {
        val option = RouteOption("x", "H", listOf(Segment.Walk(min(5), "a"), h("A", "B"), Segment.Walk(min(7), "b")))
        val edited = option.withoutSegment(1).normalized()
        assertEquals(min(12), (edited.segments.first() as Segment.Walk).duration)
        assertEquals(2, edited.segments.size)   // marche fusionnée + marche finale vide
        assertEquals("Option", edited.autoName())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `segment du mauvais type - erreur`() {
        option.withWalk(1, min(3))
    }

    @Test
    fun `prochain jour de semaine a l'heure habituelle`() {
        val eight = LocalTime.of(8, 0)
        // Lundi 09/11 à 07:00 (Paris) → le jour même à 08:00.
        assertEquals(Instant.parse("2026-11-09T07:00:00Z"), nextWeekday(eight, Instant.parse("2026-11-09T06:00:00Z"), paris))
        // Lundi 09:00 → mardi 08:00.
        assertEquals(Instant.parse("2026-11-10T07:00:00Z"), nextWeekday(eight, Instant.parse("2026-11-09T08:00:00Z"), paris))
        // Vendredi soir et samedi → lundi.
        assertEquals(Instant.parse("2026-11-09T07:00:00Z"), nextWeekday(eight, Instant.parse("2026-11-06T20:00:00Z"), paris))
        assertEquals(Instant.parse("2026-11-09T07:00:00Z"), nextWeekday(eight, Instant.parse("2026-11-07T22:00:00Z"), paris))
    }
}
