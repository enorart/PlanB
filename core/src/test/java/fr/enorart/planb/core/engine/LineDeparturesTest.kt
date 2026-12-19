package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.ArrivalSource
import fr.enorart.planb.core.model.Leg
import fr.enorart.planb.core.model.NextDeparture
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.Visit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/** Règles partagées par le calcul ([RoutePlanner]) et le suivi ([TripTracker]). */
class LineDeparturesTest {

    private fun t(hhmm: String): Instant = Instant.parse("2026-11-09T$hhmm:00Z")

    private val ride = Segment.Ride("L1", "L1", "B", "C", "B", "C", typicalRide = Duration.ofMinutes(5))

    private fun visit(stop: String, ref: String, dep: String?, arr: String?) =
        Visit(stop, "L1", ref, null, dep?.let(::t), dep?.let(::t), arr?.let(::t), arr?.let(::t), false)

    /** t1 arrive à B à 08:30, en repart à 08:33 vers C (08:40) ; t2 part de B à 08:32 (C 08:38) ; t3 à 08:45 (C 08:50). */
    private val visits = mapOf(
        "B" to listOf(visit("B", "t1", "08:33", "08:30"), visit("B", "t2", "08:32", null), visit("B", "t3", "08:45", null)),
        "C" to listOf(visit("C", "t1", null, "08:40"), visit("C", "t2", null, "08:38"), visit("C", "t3", null, "08:50")),
    )

    private val departures = RoutePlanner().departures(ride, visits)

    /** Trajet précédent : à bord de t1, arrivé à B à 08:30. */
    private val previous = Leg.RideLeg(ride, "t1", null, t("08:00"), t("08:00"), t("08:30"),
        ArrivalSource.REAL_TIME)

    @Test
    fun `prochain trajet - changer si un autre train arrive plus tot, avec son plan B`() {
        val leg = departures.nextLeg(t("08:30"), Duration.ZERO, previous)!!
        assertEquals("t2", leg.journeyRef)                       // part en premier (08:32), arrive avant t1
        assertFalse(leg.staysOnBoard)
        assertEquals(NextDeparture(t("08:33"), estimated = false), leg.next)   // t1, si l'on rate t2
    }

    @Test
    fun `prochain trajet - rester a bord si le train continue et n'arrive pas plus tard`() {
        val leg = departures.nextLeg(t("08:34"), Duration.ZERO, previous)!!   // t2 déjà parti, t3 arrive après t1
        assertEquals("t1", leg.journeyRef)
        assertTrue(leg.staysOnBoard)
        assertNull(leg.next)                                     // rien à rater en restant dans le train
        // « J'ai raté ce train » : on ne reste pas à bord.
        assertEquals("t3", departures.nextLeg(t("08:34"), Duration.ZERO, previous, allowStay = false)!!.journeyRef)
    }

    @Test
    fun `prochain trajet - apres un train rate, jamais ce train ni un train parti avant`() {
        // t2 (08:32) raté : le suivant est t1 (départ de B 08:33), puis, t1 raté aussi, t3 (08:45) ; après t3, aucun.
        fun after(hhmm: String) = departures.nextLeg(t("08:30"), Duration.ZERO, previous, allowStay = false, after = t(hhmm))
        assertEquals("t1", after("08:32")!!.journeyRef)
        assertEquals("t3", after("08:33")!!.journeyRef)
        assertNull(after("08:45"))
    }

    private fun dest(stop: String, ref: String, dest: String, dep: String?, arr: String?) =
        Visit(stop, "L1", ref, dest, dep?.let(::t), dep?.let(::t), arr?.let(::t), arr?.let(::t), false)

    @Test
    fun `filtre de direction - casse, accents, espaces et tirets ignores`() {
        val filtered = ride.copy(directionFilter = "Saint-Denis - Université")
        val v = mapOf(
            "B" to listOf(dest("B", "t1", "Saint-Denis-Universite", "08:30", null), dest("B", "t2", "Asnières", "08:31", null)),
            "C" to listOf(dest("C", "t1", "Saint-Denis-Universite", null, "08:35"), dest("C", "t2", "Asnières", null, "08:36")),
        )
        val leg = RoutePlanner().departures(filtered, v).nextLeg(t("08:29"), Duration.ZERO, previous = null)!!
        assertEquals("t1", leg.journeyRef)
        assertFalse(leg.departureEstimated)
    }

    @Test
    fun `numeros differents d'une gare a l'autre - depart reel, arrivee lue par l'heure`() {
        // Même train « 70 » à B et « 77 » à C (cas réel du M13) : aucun numéro commun.
        val filtered = ride.copy(directionFilter = "Nord")
        val v = mapOf(
            "B" to listOf(dest("B", "70", "Nord", "08:30", null), dest("B", "72", "Nord", "08:36", null)),
            "C" to listOf(dest("C", "77", "Nord", null, "08:34"), dest("C", "79", "Nord", null, "08:41"), dest("C", "80", "Sud", null, "08:35")),
        )
        val legs = RoutePlanner().departures(filtered, v).realLegs(t("08:29"), Duration.ZERO).toList()
        assertEquals(listOf(t("08:30"), t("08:36")), legs.map { it.departure })
        // 08:30 + 5 min = 08:35 attendu → « Nord » arrivé à 08:34 (1 min d'écart ; « Sud » ignoré) ; 08:41 pour le suivant.
        assertEquals(listOf(t("08:34"), t("08:41")), legs.map { it.arrival })
        assertTrue(legs.all { it.arrivalSource == ArrivalSource.REAL_TIME })

        // Sans filtre de direction, le sens n'est pas vérifiable : rien (comme avant).
        assertTrue(RoutePlanner().departures(ride, v).realLegs(t("08:29"), Duration.ZERO).toList().isEmpty())
        // Aucune arrivée à moins de 2 min de l'heure prévue : arrivée estimée.
        val far = v + ("C" to listOf(dest("C", "77", "Nord", null, "08:50")))
        val leg = RoutePlanner().departures(filtered, far).realLegs(t("08:29"), Duration.ZERO).first()
        assertEquals(t("08:35"), leg.arrival)
        assertEquals(ArrivalSource.ESTIMATED, leg.arrivalSource)
    }

    @Test
    fun `numeros differents d'une gare a l'autre - un numero commun par hasard ne prouve rien`() {
        // Cas réel du M13 : les numéros de course changent d'une gare à l'autre et les plages se touchent. Le « 73 » de
        // B (08:36) n'est pas le « 73 » de C (arrivé à 08:31, avant même son départ) : c'est un autre train, dans le
        // même sens. Sans cette règle, le numéro commun faisait croire à des numéros comparables, et le train de 08:36
        // était rejeté (« ne dessert pas C ») : le suivi le notait supprimé.
        val filtered = ride.copy(directionFilter = "Nord")
        val v = mapOf(
            "B" to listOf(dest("B", "70", "Nord", "08:30", null), dest("B", "73", "Nord", "08:36", null)),
            "C" to listOf(dest("C", "73", "Nord", null, "08:31"), dest("C", "75", "Nord", null, "08:34"),
                dest("C", "77", "Nord", null, "08:41")),
        )
        val departures = RoutePlanner().departures(filtered, v)
        val legs = departures.realLegs(t("08:29"), Duration.ZERO).toList()
        assertEquals(listOf(t("08:30"), t("08:36")), legs.map { it.departure })
        assertEquals(listOf(t("08:34"), t("08:41")), legs.map { it.arrival })   // lues par l'heure
        // Le passage « 73 » de C n'est pas celui du train « 73 » de B.
        assertNull(departures.alightVisit("73"))
    }

    @Test
    fun `numeros communs - un train dans le bon sens arrive apres son depart, les numeros restent comparables`() {
        // Ligne aux numéros fiables (H, RER) : le train « t9 », vers Nord, ne passe pas à C malgré un horizon qui couvre
        // son arrivée : il ne dessert pas C, rejeté comme avant.
        val filtered = ride.copy(directionFilter = "Nord")
        val v = mapOf(
            "B" to listOf(dest("B", "t1", "Nord", "08:30", null), dest("B", "t9", "Nord", "08:31", null)),
            "C" to listOf(dest("C", "t1", "Nord", null, "08:35"), dest("C", "t2", "Nord", null, "09:30")),
        )
        val legs = RoutePlanner().departures(filtered, v).realLegs(t("08:29"), Duration.ZERO).toList()
        assertEquals(listOf("t1"), legs.map { it.journeyRef })
    }

    @Test
    fun `prochain trajet - aucun train`() {
        assertNull(departures.nextLeg(t("09:00"), Duration.ZERO, previous = null))
    }

    @Test
    fun `quai du premier train - au depart, ou des que pret si le depart est estime`() {
        val leg = previous.copy(readyAt = t("07:55"))
        assertEquals(t("08:00"), leg.onPlatform)
        assertEquals(t("07:55"), leg.copy(departureEstimated = true).onPlatform)
    }

    @Test
    fun `marches avant le premier train - enchainees depuis l'heure de depart`() {
        val walks = listOf(Segment.Walk(Duration.ofMinutes(5), "a"), Segment.Walk(Duration.ofMinutes(3), "b"))
        val option = RouteOption("o", "o", walks + ride + Segment.Walk(Duration.ofMinutes(9), "fin"))
        assertEquals(2, option.firstRideIndex)
        assertEquals(walks, option.walksBeforeFirstRide)
        assertEquals(Duration.ofMinutes(8), option.walkBeforeFirstRide)
        assertEquals(listOf(t("07:50") to t("07:55"), t("07:55") to t("07:58")),
            walksFrom(t("07:50"), option.walksBeforeFirstRide).map { it.start to it.end })
        assertEquals(-1, RouteOption("m", "m", walks).firstRideIndex)
    }
}
