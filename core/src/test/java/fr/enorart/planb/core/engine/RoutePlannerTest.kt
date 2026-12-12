package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.ArrivalSource
import fr.enorart.planb.core.model.Leg
import fr.enorart.planb.core.model.NextDeparture
import fr.enorart.planb.core.model.PlanProblem
import fr.enorart.planb.core.model.PlanStatus
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.Visit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class RoutePlannerTest {

    private val planner = RoutePlanner()

    private val A = "A"; private val B = "B"; private val C = "C"
    private val L1 = "L1"; private val L2 = "L2"

    private fun t(hhmm: String): Instant = Instant.parse("2026-11-09T${hhmm}:00Z")

    private val ride1 = Segment.Ride(L1, "L1", A, B, "A", "B", typicalRide = Duration.ofMinutes(30))
    private val ride2 = Segment.Ride(
        L2, "L2", B, C, "B", "C",
        typicalRide = Duration.ofMinutes(5),
        transferMargin = Duration.ofMinutes(5),
    )
    private val option = RouteOption("o", "L1 + L2", listOf(ride1, ride2))

    private fun dep(stop: String, line: String, ref: String, time: String, dest: String? = null, cancelled: Boolean = false) =
        Visit(stop, line, ref, dest, t(time), t(time), null, null, cancelled)

    private fun arr(stop: String, line: String, ref: String, time: String, cancelled: Boolean = false) =
        Visit(stop, line, ref, null, null, null, t(time), t(time), cancelled)

    private fun pass(stop: String, line: String, ref: String, time: String) =
        Visit(stop, line, ref, null, t(time), t(time), t(time), t(time), false)

    /** Jeu de données nominal : L1 à 08:00 / 08:30, L2 toutes les 10 min. */
    private fun nominal(): MutableMap<String, MutableList<Visit>> = mutableMapOf(
        A to mutableListOf(dep(A, L1, "t1", "08:00"), dep(A, L1, "t2", "08:30")),
        B to mutableListOf(
            arr(B, L1, "t1", "08:30"), arr(B, L1, "t2", "09:00"),
            dep(B, L2, "d1", "08:33"), dep(B, L2, "d2", "08:36"), dep(B, L2, "d3", "08:46"),
            dep(B, L2, "d4", "09:06"),
        ),
        C to mutableListOf(arr(C, L2, "d1", "08:38"), arr(C, L2, "d2", "08:41"), arr(C, L2, "d3", "08:51"), arr(C, L2, "d4", "09:11")),
    )

    @Test
    fun `cas nominal - enchaine les deux trains avec la marge de correspondance`() {
        val plan = planner.plan(option, nominal(), now = t("07:50"))

        assertEquals(PlanStatus.OK, plan.status)
        assertEquals(2, plan.itineraries.size)
        val first = plan.itineraries[0]
        assertEquals(t("08:00"), first.leaveAt)
        // Arrivée B 08:30 + 5 min de marge = 08:35 → d1 (08:33) raté, d2 (08:36) pris.
        val second = first.legs[1] as Leg.RideLeg
        assertEquals("d2", second.journeyRef)
        assertEquals(t("08:41"), first.arrival)
        assertEquals(Duration.ofMinutes(41), first.duration)
        assertEquals(t("09:11"), plan.itineraries[1].arrival)
    }

    @Test
    fun `correspondance au cas limite - train partant exactement a arrivee + marge est pris`() {
        val data = nominal()
        // L1 arrive en B à 08:30, marge 5 min → prêt à 08:35. Un L2 part à 08:35 pile.
        data[B]!!.add(dep(B, L2, "pile", "08:35"))
        data[C]!!.add(arr(C, L2, "pile", "08:40"))
        val leg = planner.plan(option, data, now = t("07:50")).itineraries.first().rideLegs[1]
        assertEquals("pile", leg.journeyRef)
        assertEquals(Duration.ZERO, leg.wait)
    }

    @Test
    fun `correspondance au cas limite - train partant une seconde trop tot est rate`() {
        val data = nominal()
        data[B]!!.add(Visit(B, L2, "juste", null, t("08:35").minusSeconds(1), t("08:35").minusSeconds(1), null, null, false))
        data[C]!!.add(arr(C, L2, "juste", "08:40"))
        val leg = planner.plan(option, data, now = t("07:50")).itineraries.first().rideLegs[1]
        assertEquals("d2", leg.journeyRef) // 08:36
    }

    @Test
    fun `correspondance - l'arrivee est arrondie a la minute avant d'ajouter la marge`() {
        val data = nominal()
        // L1 arrive en B à 08:30:40 → arrondi 08:30 + 5 min = prêt à 08:35:00.
        data[B]!!.replaceAll { if (it.journeyRef == "t1") it.copy(expectedArrival = t("08:30").plusSeconds(40)) else it }
        data[B]!!.add(dep(B, L2, "pile", "08:35"))
        data[C]!!.add(arr(C, L2, "pile", "08:40"))
        val it = planner.plan(option, data, now = t("07:50")).itineraries.first()
        val leg = it.rideLegs[1]
        assertEquals("pile", leg.journeyRef)
        assertEquals(Duration.ofSeconds(4 * 60 + 20), leg.transfer) // temps effectif
        assertEquals(it.duration, it.walkTime + it.transferTime + it.waitTime + it.rideTime)
    }

    @Test
    fun `correspondance - sans arrondi, les secondes comptent`() {
        val data = nominal()
        data[B]!!.replaceAll { if (it.journeyRef == "t1") it.copy(expectedArrival = t("08:30").plusSeconds(40)) else it }
        data[B]!!.add(dep(B, L2, "pile", "08:35"))
        data[C]!!.add(arr(C, L2, "pile", "08:40"))
        val leg = RoutePlanner(roundArrivalToMinute = false).plan(option, data, now = t("07:50")).itineraries.first().rideLegs[1]
        assertEquals("d2", leg.journeyRef) // 08:35 < 08:35:40 → raté, on prend 08:36
    }

    @Test
    fun `correspondance sans marge - jamais pret avant d'etre arrive`() {
        val data = nominal()
        data[B]!!.replaceAll { if (it.journeyRef == "t1") it.copy(expectedArrival = t("08:30").plusSeconds(40)) else it }
        data[B]!!.add(dep(B, L2, "avant", "08:30")) // part avant l'arrivée réelle de L1
        data[C]!!.add(arr(C, L2, "avant", "08:35"))
        val noMargin = option.copy(segments = listOf(ride1, ride2.copy(transferMargin = Duration.ZERO)))
        val leg = planner.plan(noMargin, data, now = t("07:50")).itineraries.first().rideLegs[1]
        assertEquals("d1", leg.journeyRef) // 08:33
    }

    @Test
    fun `repli par frequence - temps reel epuise a la montee, depart estime`() {
        val data = nominal()
        // L2 : temps réel ne couvrant que jusqu'à 08:33 (comme le métro, ~10 min).
        data[B]!!.removeAll { it.lineRef == L2 && it.journeyRef != "d1" }
        val withHeadway = option.copy(segments = listOf(ride1, ride2.copy(fallbackHeadway = Duration.ofMinutes(4))))
        val plan = planner.plan(withHeadway, data, now = t("07:50"), maxItineraries = 1)

        assertEquals(PlanStatus.DEGRADED, plan.status)
        val leg = plan.itineraries.single().rideLegs[1]
        assertTrue(leg.departureEstimated)
        assertEquals(t("08:39"), leg.departure) // prêt 08:35 + 4 min
        assertEquals(t("08:44"), leg.arrival)   // + typicalRide 5 min
    }

    @Test
    fun `repli par frequence - frequence mesuree = plus grand ecart entre les departs connus`() {
        val data = nominal()
        data[B]!!.removeAll { it.lineRef == L2 }
        // Départs connus : 08:20, 08:23, 08:29, 08:31 → écarts 3, 6, 2 min → pire = 6 min.
        listOf("08:20", "08:23", "08:29", "08:31").forEachIndexed { i, h ->
            data[B]!!.add(dep(B, L2, "m$i", h, dest = "C"))
        }
        // Un passage dans l'autre sens, à ignorer pour la mesure.
        data[B]!!.add(dep(B, L2, "inverse", "08:45", dest = "A"))
        val withHeadway = option.copy(
            segments = listOf(ride1, ride2.copy(directionFilter = "C", fallbackHeadway = Duration.ofMinutes(2))),
        )
        val leg = planner.plan(withHeadway, data, now = t("07:50"), maxItineraries = 1).itineraries.single().rideLegs[1]

        assertTrue(leg.departureEstimated)
        assertEquals(Duration.ofMinutes(6), leg.estimatedHeadway)
        assertEquals(t("08:41"), leg.departure) // prêt 08:35 + 6 min (le dernier connu, 08:31, est avant)
    }

    @Test
    fun `repli par frequence - moins de 2 departs connus, valeur par defaut`() {
        val data = nominal()
        data[B]!!.removeAll { it.lineRef == L2 }
        val withHeadway = option.copy(segments = listOf(ride1, ride2.copy(fallbackHeadway = Duration.ofMinutes(4))))
        val leg = planner.plan(withHeadway, data, now = t("07:50"), maxItineraries = 1).itineraries.single().rideLegs[1]
        assertEquals(Duration.ofMinutes(4), leg.estimatedHeadway)
        assertEquals(t("08:39"), leg.departure)
    }

    @Test
    fun `repli par frequence - le temps reel reste prioritaire`() {
        val withHeadway = option.copy(segments = listOf(ride1, ride2.copy(fallbackHeadway = Duration.ofMinutes(4))))
        val leg = planner.plan(withHeadway, nominal(), now = t("07:50")).itineraries.first().rideLegs[1]
        assertEquals("d2", leg.journeyRef)
        assertEquals(false, leg.departureEstimated)
    }

    @Test
    fun `sans repli par frequence - temps reel epuise, impossible`() {
        val data = nominal()
        data[B]!!.removeAll { it.lineRef == L2 && it.journeyRef != "d1" }
        val plan = planner.plan(option, data, now = t("07:50"), maxItineraries = 1)
        assertEquals(PlanStatus.IMPOSSIBLE, plan.status)
    }

    @Test
    fun `terminus - des departs seuls a la descente ne servent pas d'horizon`() {
        // En C, seuls des départs de L2 sont listés (terminus, comme M14 à Pleyel) : on ne peut pas
        // en déduire qu'un train absent ne dessert pas C. Avec un filtre de direction, arrivée estimée.
        val data = nominal()
        data[C] = mutableListOf(dep(C, L2, "z1", "09:30"), dep(C, L2, "z2", "09:40"))
        data[B]!!.replaceAll { if (it.lineRef == L2) it.copy(destinationName = "C") else it }
        val withFilter = option.copy(segments = listOf(ride1, ride2.copy(directionFilter = "C")))
        val it = planner.plan(withFilter, data, now = t("07:50")).itineraries.first()
        assertEquals(ArrivalSource.ESTIMATED, it.rideLegs[1].arrivalSource)
        assertEquals(t("08:41"), it.arrival) // d2 08:36 + 5 min
    }

    /** Deux trajets successifs sur la même ligne L1 : A → B puis B → C (changement possible en B). */
    private val sameLine = RouteOption(
        "s", "L1 + L1",
        listOf(
            ride1,
            Segment.Ride(L1, "L1", B, C, "B", "C", typicalRide = Duration.ofMinutes(5), transferMargin = Duration.ofMinutes(3)),
        ),
    )

    private fun sameLineData(directTrainServesC: Boolean) = mutableMapOf(
        A to mutableListOf(dep(A, L1, "t1", "08:00")),
        B to mutableListOf(
            Visit(B, L1, "t1", null, t("08:31"), t("08:31"), t("08:30"), t("08:30"), false), // t1 continue
            dep(B, L1, "u1", "08:34"), dep(B, L1, "u2", "08:40"),
        ),
        C to (if (directTrainServesC) mutableListOf(arr(C, L1, "t1", "08:35")) else mutableListOf()).apply {
            add(arr(C, L1, "u1", "08:39")); add(arr(C, L1, "u2", "08:45"))
        },
    )

    @Test
    fun `rester a bord - le train actuel dessert aussi l'arret suivant`() {
        val it = planner.plan(sameLine, sameLineData(directTrainServesC = true), now = t("07:50")).itineraries.first()
        val second = it.rideLegs[1]
        assertTrue(second.staysOnBoard)
        assertEquals("t1", second.journeyRef)
        assertEquals(Duration.ZERO, second.transfer)
        assertEquals(Duration.ofMinutes(1), second.wait) // arrêt en gare 08:30 → 08:31
        assertEquals(t("08:35"), it.arrival)
        assertEquals(0, it.changeCount)
        assertNull(second.next)   // on reste dans le train : rien à rater
    }

    @Test
    fun `rester a bord impossible - le train ne dessert pas l'arret suivant, on change`() {
        val it = planner.plan(sameLine, sameLineData(directTrainServesC = false), now = t("07:50")).itineraries.first()
        val second = it.rideLegs[1]
        assertEquals(false, second.staysOnBoard)
        // Arrivée 08:30 + 3 min → prêt 08:33 → u1 08:34.
        assertEquals("u1", second.journeyRef)
        assertEquals(t("08:39"), it.arrival)
        assertEquals(1, it.changeCount)
    }

    @Test
    fun `rester a bord - jamais sur une simple estimation`() {
        // t1 absent de C mais au-delà de l'horizon de C : son arrêt en C n'est pas confirmé.
        val data = sameLineData(directTrainServesC = false)
        data[C]!!.removeAll { it.journeyRef == "u2" } // horizon de C : 08:39
        val it = planner.plan(sameLine, data, now = t("07:50")).itineraries.first()
        assertEquals(false, it.rideLegs[1].staysOnBoard)
        assertEquals("u1", it.rideLegs[1].journeyRef)
    }

    @Test
    fun `dominance - partir plus tard pour la meme arrivee`() {
        // L1 fréquent (08:00, 08:10, 08:20) mais une seule correspondance L2 utile (08:56).
        val data = mutableMapOf(
            A to mutableListOf(dep(A, L1, "t1", "08:00"), dep(A, L1, "t2", "08:10"), dep(A, L1, "t3", "08:20")),
            B to mutableListOf(
                arr(B, L1, "t1", "08:30"), arr(B, L1, "t2", "08:40"), arr(B, L1, "t3", "08:50"),
                dep(B, L2, "d1", "08:56"), dep(B, L2, "d2", "09:30"),
            ),
            C to mutableListOf(arr(C, L2, "d1", "09:01"), arr(C, L2, "d2", "09:35")),
        )
        val plan = planner.plan(option, data, now = t("07:50"), maxItineraries = 1)
        val it = plan.itineraries.single()
        // t1, t2 et t3 mènent tous au d1 de 08:56 : on part avec t3 (08:20), 20 min plus tard.
        assertEquals(t("08:20"), it.leaveAt)
        assertEquals(t("09:01"), it.arrival)
        assertTrue(plan.problems.isEmpty())
    }

    @Test
    fun `dominance - un depart plus tardif qui arrive plus tard ne remplace pas`() {
        val plan = planner.plan(option, nominal(), now = t("07:50"), maxItineraries = 2)
        // 08:00 → 08:41 et 08:30 → 09:11 : aucun ne domine l'autre, les deux sont gardés dans l'ordre.
        assertEquals(listOf(t("08:00"), t("08:30")), plan.itineraries.map { it.leaveAt })
    }

    @Test
    fun `premier trajet en metro estime - on part le plus tard possible pour la correspondance`() {
        // Métro A → B sans aucun temps réel (fréquence 4 min), puis un seul train B → C à 08:40.
        val metro = Segment.Ride(L2, "M", A, B, "A", "B", typicalRide = Duration.ofMinutes(5), fallbackHeadway = Duration.ofMinutes(4))
        val train = Segment.Ride(L1, "T", B, C, "B", "C", typicalRide = Duration.ofMinutes(20), transferMargin = Duration.ofMinutes(2))
        val metroFirst = RouteOption("m", "M + T", listOf(metro, train))
        val data = mapOf(B to listOf(dep(B, L1, "x", "08:40")), C to listOf(arr(C, L1, "x", "09:00")))

        val it = planner.plan(metroFirst, data, now = t("08:00"), maxItineraries = 1).itineraries.single()
        val m = it.rideLegs[0]
        // Sur le quai à 08:28 → métro au plus tard 08:32 → B 08:37 → +2 = prêt 08:39 → train 08:40.
        // (Sur le quai à 08:32 → B 08:41 : trop tard.)
        assertTrue(m.departureEstimated)
        assertEquals(t("08:28"), it.leaveAt)
        assertEquals(Duration.ofMinutes(4), m.wait) // attente « au plus » une fréquence
        assertEquals(t("09:00"), it.arrival)
    }

    @Test
    fun `pas de problemes affiches quand un itineraire existe`() {
        val data = nominal()
        // Le premier départ ne trouve pas de correspondance (L2 annulés jusqu'à 08:46), le second oui.
        data[B]!!.replaceAll { if (it.lineRef == L2 && it.journeyRef != "d4") it.copy(cancelled = true) else it }
        val plan = planner.plan(option, data, now = t("07:50"), maxItineraries = 1)
        assertEquals(1, plan.itineraries.size)
        assertTrue(plan.problems.isEmpty())
    }

    @Test
    fun `ignore les departs deja passes`() {
        val plan = planner.plan(option, nominal(), now = t("08:10"))
        assertEquals(t("08:30"), plan.itineraries.first().leaveAt)
    }

    @Test
    fun `train annule au depart - on prend le suivant`() {
        val data = nominal()
        data[A] = mutableListOf(dep(A, L1, "t1", "08:00", cancelled = true), dep(A, L1, "t2", "08:30"))
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals(t("08:30"), plan.itineraries.first().leaveAt)
    }

    @Test
    fun `correspondance annulee - on prend la suivante`() {
        val data = nominal()
        data[B]!!.replaceAll { if (it.journeyRef == "d2") it.copy(cancelled = true) else it }
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals("d3", (plan.itineraries.first().legs[1] as Leg.RideLeg).journeyRef)
    }

    @Test
    fun `train en sens inverse - ignore car il part de la descente avant la montee`() {
        val data = nominal()
        // "r1" passe en A à 07:55 mais était en B à 07:25 : sens inverse.
        data[A]!!.add(pass(A, L1, "r1", "07:55"))
        data[B]!!.add(pass(B, L1, "r1", "07:25"))
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals(t("08:00"), plan.itineraries.first().leaveAt)
    }

    @Test
    fun `train ne desservant pas la descente alors que l'horizon le couvre - ignore`() {
        val data = nominal()
        data[A]!!.add(dep(A, L1, "x1", "07:52")) // absent de B, alors que B a des données jusqu'à 09:06
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals(t("08:00"), plan.itineraries.first().leaveAt)
    }

    @Test
    fun `train au-dela de l'horizon de la descente - arrivee estimee`() {
        val data = nominal()
        data[A]!!.add(dep(A, L1, "t3", "09:00")) // B n'a des données L1 que jusqu'à 09:00
        data[B]!!.add(dep(B, L2, "d5", "09:40"))
        data[C]!!.add(arr(C, L2, "d5", "09:45"))
        val plan = planner.plan(option, data, now = t("08:40"))
        val leg = plan.itineraries.first().legs.first() as Leg.RideLeg
        assertEquals(ArrivalSource.ESTIMATED, leg.arrivalSource)
        assertEquals(t("09:30"), leg.arrival) // 09:00 + typicalRide 30 min
        assertEquals(t("09:45"), plan.itineraries.first().arrival)
        assertEquals(PlanStatus.DEGRADED, plan.status)
    }

    @Test
    fun `au-dela de l'horizon - train en sens inverse ecarte grace a sa destination`() {
        // Le soir : à A, t2 (vers Paris) est confirmé à B ; t3, au-delà de l'horizon de B, va vers « Persan ».
        val data = nominal()
        data[A] = mutableListOf(
            dep(A, L1, "t2", "08:30", dest = "Paris"),
            dep(A, L1, "t3", "09:00", dest = "Persan"),
        )
        data[B]!!.add(dep(B, L2, "d5", "09:40"))
        data[C]!!.add(arr(C, L2, "d5", "09:45"))
        val plan = planner.plan(option, data, now = t("08:40"))
        assertEquals(PlanStatus.IMPOSSIBLE, plan.status)

        // Même cas avec la destination confirmée : accepté en arrivée estimée.
        data[A] = mutableListOf(dep(A, L1, "t2", "08:30", dest = "Paris"), dep(A, L1, "t3", "09:00", dest = "Paris"))
        val ok = planner.plan(option, data, now = t("08:40"))
        assertEquals(ArrivalSource.ESTIMATED, (ok.itineraries.first().legs.first() as Leg.RideLeg).arrivalSource)
    }

    @Test
    fun `au-dela de l'horizon - destination a deux itineraires, rien n'est suppose`() {
        // t2 vers « Persan » passe par B (confirmé) ; x1 vers « Persan », couvert par l'horizon de B, n'y passe pas
        // (autre branche) : la destination ne prouve plus rien. t3 vers « Persan », au-delà de l'horizon, est écarté.
        val data = nominal()
        data[A] = mutableListOf(
            dep(A, L1, "t2", "08:30", dest = "Persan"),
            dep(A, L1, "x1", "08:10", dest = "Persan"),   // 08:10 + 30 + 15 = 08:55 <= horizon 09:00
            dep(A, L1, "t3", "09:00", dest = "Persan"),
        )
        data[B]!!.add(dep(B, L2, "d5", "09:40"))
        data[C]!!.add(arr(C, L2, "d5", "09:45"))
        val plan = planner.plan(option, data, now = t("08:40"))
        assertEquals(PlanStatus.IMPOSSIBLE, plan.status)
    }

    @Test
    fun `au-dela de l'horizon - aucun train confirme, rien n'est suppose`() {
        // Plus aucun train vers B dans les données : les trains listés en A ne peuvent pas être vérifiés.
        val data = nominal()
        data[A] = mutableListOf(dep(A, L1, "x1", "09:10", dest = "Persan"), dep(A, L1, "x2", "09:40", dest = "Persan"))
        val plan = planner.plan(option, data, now = t("09:00"))
        assertEquals(PlanStatus.IMPOSSIBLE, plan.status)
    }

    @Test
    fun `correspondance introuvable - impossible avec message`() {
        val data = nominal()
        data[B]!!.removeAll { it.lineRef == L2 }
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals(PlanStatus.IMPOSSIBLE, plan.status)
        // Deux départs L1 (08:00 et 08:30) échouent tous les deux : un seul problème, celui du premier.
        assertEquals(listOf(PlanProblem.NoConnection(t("08:00"), ride2, t("08:35"))), plan.problems)
    }

    @Test
    fun `repli typicalRide - statut degrade`() {
        val data = nominal()
        data[B]!!.removeAll { it.lineRef == L1 } // plus aucune donnée L1 à la descente
        val withFilter = option.copy(segments = listOf(ride1.copy(directionFilter = "Paris"), ride2))
        data[A] = mutableListOf(dep(A, L1, "t1", "08:00", dest = "Paris Gare du Nord"))
        val plan = planner.plan(withFilter, data, now = t("07:50"))
        assertEquals(PlanStatus.DEGRADED, plan.status)
        assertEquals(t("08:41"), plan.itineraries.first().arrival) // 08:00 + 30 = 08:30, +5 → d2
    }

    @Test
    fun `sans donnees a la descente ni filtre de direction - impossible, donnees indisponibles`() {
        val data = nominal()
        data.remove(B)
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals(PlanStatus.IMPOSSIBLE, plan.status)
        assertEquals(listOf(PlanProblem.DataUnavailable(listOf("B"))), plan.problems)
    }

    @Test
    fun `gares interrogees sans aucun passage - aucun depart trouve`() {
        val empty = mapOf(A to emptyList<Visit>(), B to emptyList(), C to emptyList())
        val plan = planner.plan(option, empty, now = t("07:50"))
        assertEquals(PlanStatus.IMPOSSIBLE, plan.status)
        assertEquals(listOf(PlanProblem.NoDeparture(ride1, t("07:50"))), plan.problems)
    }

    @Test
    fun `reseau coupe - donnees indisponibles au lieu de aucun depart`() {
        // Aucune gare n'a répondu (appels en échec : absentes de l'instantané).
        val plan = planner.plan(option, emptyMap(), now = t("07:50"))
        assertEquals(PlanStatus.IMPOSSIBLE, plan.status)
        assertEquals(listOf(PlanProblem.DataUnavailable(listOf("A", "B", "C"))), plan.problems)
    }


    @Test
    fun `doublons de l'API - un seul itineraire par train`() {
        val data = nominal()
        data[A]!!.add(dep(A, L1, "t1", "08:00"))
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals(listOf(t("08:00"), t("08:30")), plan.itineraries.map { it.leaveAt })
    }

    @Test
    fun `marche avant le premier train - heure de depart avancee`() {
        val walk = Segment.Walk(Duration.ofMinutes(10), "Domicile → A")
        val withWalk = option.copy(segments = listOf(walk) + option.segments)
        // now 07:55 + 10 min de marche = 08:05 : le train de 08:00 n'est plus attrapable.
        val plan = planner.plan(withWalk, nominal(), now = t("07:55"))
        assertEquals(t("08:20"), plan.itineraries.first().leaveAt)
    }

    @Test
    fun `decomposition - marche, correspondance, attente et trajet somment la duree totale`() {
        val withWalks = option.copy(
            segments = listOf(Segment.Walk(Duration.ofMinutes(10), "avant")) + option.segments +
                Segment.Walk(Duration.ofMinutes(15), "après"),
        )
        val it = planner.plan(withWalks, nominal(), now = t("07:30"), maxItineraries = 1).itineraries.single()

        // 07:50 marche → 08:00 L1 → 08:30, marge 5 → 08:35, attente 1 → 08:36 L2 → 08:41, marche → 08:56
        assertEquals(t("07:50"), it.leaveAt)
        assertEquals(t("08:56"), it.arrival)
        assertEquals(Duration.ofMinutes(25), it.walkTime)
        assertEquals(Duration.ofMinutes(5), it.transferTime)
        assertEquals(Duration.ofMinutes(1), it.waitTime)
        assertEquals(Duration.ofMinutes(35), it.rideTime)
        assertEquals(it.duration, it.walkTime + it.transferTime + it.waitTime + it.rideTime)
        // Pas d'attente ni de correspondance avant le premier train.
        assertEquals(Duration.ZERO, it.rideLegs.first().wait)
        assertEquals(Duration.ZERO, it.rideLegs.first().transfer)
    }

    // --- Correspondance ratée : départ suivant ---

    @Test
    fun `correspondance - depart suivant si on rate celui-ci`() {
        val it = planner.plan(option, nominal(), now = t("07:50")).itineraries.first()
        assertEquals(NextDeparture(t("08:30"), estimated = false), it.rideLegs[0].next)  // premier train : t2
        assertEquals("d2", it.rideLegs[1].journeyRef)                            // 08:36
        assertEquals(NextDeparture(t("08:46"), estimated = false), it.rideLegs[1].next)   // d3
    }

    @Test
    fun `depart suivant - memes regles que le depart choisi (annule, ne dessert pas la descente)`() {
        val data = nominal()
        data[B]!!.add(dep(B, L2, "annule", "08:38", cancelled = true))
        data[B]!!.add(dep(B, L2, "ailleurs", "08:40"))   // absent de C alors que les données de C le couvrent
        data[C]!!.add(arr(C, L2, "annule", "08:43"))
        val it = planner.plan(option, data, now = t("07:50")).itineraries.first()
        assertEquals(t("08:46"), it.rideLegs[1].next!!.departure)
    }

    @Test
    fun `depart suivant - aucun connu`() {
        val data = nominal()
        data[B]!!.removeAll { it.journeyRef in setOf("d3", "d4") }
        val it = planner.plan(option, data, now = t("07:50")).itineraries.first()
        assertEquals("d2", it.rideLegs[1].journeyRef)
        assertNull(it.rideLegs[1].next)
    }

    @Test
    fun `depart suivant - estime par frequence au-dela du temps reel`() {
        val data = nominal()
        data[B]!!.removeAll { it.journeyRef in setOf("d3", "d4") }   // derniers départs connus : 08:33, 08:36
        val withHeadway = option.copy(segments = listOf(ride1, ride2.copy(fallbackHeadway = Duration.ofMinutes(4))))
        val it = planner.plan(withHeadway, data, now = t("07:50")).itineraries.first()
        assertEquals("d2", it.rideLegs[1].journeyRef)
        // Fréquence mesurée 3 min (08:33 → 08:36) : suivant au plus tard à 08:39.
        assertEquals(NextDeparture(t("08:39"), estimated = true), it.rideLegs[1].next)
    }
}
