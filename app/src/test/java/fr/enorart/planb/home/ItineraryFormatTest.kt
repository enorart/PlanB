package fr.enorart.planb.home

import fr.enorart.planb.core.model.ArrivalSource
import fr.enorart.planb.core.model.Itinerary
import fr.enorart.planb.core.model.Leg
import fr.enorart.planb.core.model.NextDeparture
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.ui.PARIS
import fr.enorart.planb.ui.clockDuration
import fr.enorart.planb.ui.hhmm
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.LocalTime

class ItineraryFormatTest {

    private fun at(time: String) = LocalTime.parse(time).atDate(java.time.LocalDate.of(2026, 11, 9)).atZone(PARIS).toInstant()
    private fun min(m: Long) = Duration.ofMinutes(m)
    private fun ride(line: String, from: String, to: String) =
        Segment.Ride("L:$line", line, "S:$from", "S:$to", from, to, min(20), transferMargin = min(5))

    /**
     * Marche 10 min, H 08:05:59 → 08:27:40, correspondance 5 min (prêt à 08:32:00), attente, RER D 08:33:30 → 08:38:10,
     * marche 15 min. Toutes les heures ont des secondes : c'est le cas où l'arrondi des durées divergeait des heures.
     */
    private val itinerary = run {
        val h = ride("H", "Taverny", "Gare du Nord")
        val d = ride("RER D", "Gare du Nord", "Stade de France")
        Itinerary(
            leaveAt = at("07:55:59"),
            arrival = at("08:53:10"),
            legs = listOf(
                Leg.WalkLeg(Segment.Walk(min(10), "Domicile → Taverny"), at("07:55:59"), at("08:05:59")),
                Leg.RideLeg(h, "h1", null, at("08:05:59"), at("08:05:59"), at("08:27:40"), ArrivalSource.REAL_TIME),
                Leg.RideLeg(
                    d, "d1", null, readyAt = at("08:32:00"), departure = at("08:33:30"), arrival = at("08:38:10"),
                    arrivalSource = ArrivalSource.REAL_TIME, transfer = Duration.between(at("08:27:40"), at("08:32:00")),
                ),
                Leg.WalkLeg(Segment.Walk(min(15), "Stade de France → Travail"), at("08:38:10"), at("08:53:10")),
            ),
        )
    }

    @Test
    fun `duree entre deux heures - minutes d'horloge, comme les heures affichees`() {
        // 08:05:59 → 08:33:01 : affiché « 08:05 → 08:33 », donc 28 min (27 min 02 s arrondies donnaient 27).
        assertEquals(min(28), clockDuration(at("08:05:59"), at("08:33:01")))
        assertEquals(min(27), clockDuration(at("08:05:00"), at("08:32:59")))
        assertEquals(Duration.ZERO, clockDuration(at("08:07:00"), at("08:07:30")))
    }

    @Test
    fun `duree totale egale a l'ecart entre partir a et arrivee`() {
        assertEquals("07:55", itinerary.leaveAt.hhmm())
        assertEquals("08:53", itinerary.arrival.hhmm())
        assertEquals(min(58), itinerary.shownDuration)   // 57 min 11 s réelles
    }

    @Test
    fun `recapitulatif - la somme des parties est la duree affichee`() {
        val b = itinerary.shownBreakdown()
        assertEquals(min(25), b.walk)                  // 07:55 → 08:05, 08:38 → 08:53
        assertEquals(min(22 + 5), b.ride)              // 08:05 → 08:27, 08:33 → 08:38
        assertEquals(min(5), b.transfer)               // 08:27 → 08:32
        assertEquals(min(1), b.wait)                   // 08:32 → 08:33
        assertEquals(itinerary.shownDuration, b.total)
    }

    @Test
    fun `chronologie - chaque duree est l'ecart entre l'heure de l'etape et celle de la suivante`() {
        val steps = itinerary.timeline()
        assertEquals(
            listOf("07:55", "08:05", "08:27", "08:33", "08:38", "08:53"),   // correspondance 08:27 → 08:33, attente comprise
            steps.map { it.time.hhmm() },
        )
        steps.zipWithNext().forEach { (step, next) ->
            assertEquals(step.title, clockDuration(step.time, next.time), step.duration)
        }
    }

    @Test
    fun `depart suivant si on le rate, premier train compris`() {
        val rerD = itinerary.rideLegs[1]   // départ 08:33:30
        assertEquals("Aucun autre départ connu", rerD.missedText())
        assertEquals(
            "Plan B : Suivant à 08:45 (+12 min)",
            rerD.copy(next = NextDeparture(at("08:45:10"), estimated = false)).missedText(),
        )
        assertEquals(
            "Plan B : Suivant au plus tard à 08:37 (+4 min)",
            rerD.copy(next = NextDeparture(at("08:37:30"), estimated = true)).missedText(),
        )
        val rides = itinerary.timeline().filter { it.kind == StepKind.RIDE }
        assertEquals(itinerary.rideLegs[0].planBText(), rides[0].planB)   // premier train aussi
        assertEquals("Aucun autre départ connu", rides[1].planB)
        assertEquals("Suivant à 08:45 (+12 min)", rerD.copy(next = NextDeparture(at("08:45:10"), estimated = false)).planBText())
        assertEquals(false, rides[1].detail!!.contains("Aucun autre"))   // plus dans le détail : badge « Plan B » à part
    }

    @Test
    fun `correspondance sur une seule ligne - marge et attente, voie, attente precisee`() {
        val transfer = itinerary.timeline().single { it.kind == StepKind.TRANSFER }
        assertEquals("Correspondance", transfer.title)
        assertEquals(min(6), transfer.duration)   // 5 min de marge + 1 min d'attente
        assertEquals("Gare du Nord · dont 1 min d'attente", transfer.detail)

        val legs = itinerary.legs.toMutableList()
        legs[2] = (legs[2] as Leg.RideLeg).copy(platform = "44", departure = at("08:32:40"), arrival = at("08:37:20"))
        val noWait = itinerary.copy(legs = legs).timeline().single { it.kind == StepKind.TRANSFER }
        assertEquals("Gare du Nord → voie 44", noWait.detail)   // moins d'une minute d'horloge : rien à préciser
    }

    @Test
    fun `attente de moins d'une minute d'horloge - pas d'etape attente`() {
        val legs = itinerary.legs.toMutableList()
        val d = legs[2] as Leg.RideLeg
        legs[2] = d.copy(departure = at("08:32:40"), arrival = at("08:37:20"))   // prêt 08:32:00, départ 08:32:40
        val steps = itinerary.copy(legs = legs).timeline()
        assertEquals(0, steps.count { it.kind == StepKind.WAIT })
    }
}
