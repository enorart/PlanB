package fr.enorart.planb.prim

import fr.enorart.planb.core.engine.RoutePlanner
import fr.enorart.planb.core.model.ArrivalSource
import fr.enorart.planb.core.model.PlanStatus
import fr.enorart.planb.core.model.Place
import fr.enorart.planb.core.model.PlaceLine
import fr.enorart.planb.core.model.TransitMode
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.TripProposal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Conversion des vraies réponses Navitia (enregistrées le 07/11/2026, itinéraires du lundi 09/11 à 8 h,
 * de la gare de Taverny vers les environs de Stade de France, sans bus).
 */
class NavitiaJourneyMapperTest {

    private val paris = ZoneId.of("Europe/Paris")
    private fun min(m: Long) = Duration.ofMinutes(m)

    private fun proposals(fixture: String): List<TripProposal> = NavitiaJourneyMapper.toProposals(
        NavitiaJourneyMapper.parseJourneys(Fixtures.read("navitia/$fixture")), "Domicile", "Travail", paris,
    )

    private val direct = proposals("journeys_taverny_stade-de-france.json")
    private val withoutRerDB = proposals("journeys_taverny_stade-de-france_sans-rer-d-b.json")

    private fun TripProposal.rides() = option.segments.filterIsInstance<Segment.Ride>()

    @Test
    fun `H + RER D - memes identifiants que la configuration verifiee`() {
        // 5 itinéraires Navitia : 2 fois H + RER D, 3 fois avec un « M4 » absurde (durée négative) → écartés.
        val option = direct.single().option
        assertEquals("H + RER D", option.name)
        val (walkIn, h, d, walkOut) = option.segments
        assertEquals(Segment.Walk(min(2), "Domicile → Taverny"), walkIn)   // 65 s arrondies à la minute supérieure

        h as Segment.Ride
        assertEquals(listOf(Lines.H, Stops.TAVERNY, Stops.GARE_DU_NORD), listOf(h.lineRef, h.boardStopRef, h.alightStopRef))
        assertEquals(listOf("H", "Taverny", "Gare du Nord"), listOf(h.lineLabel, h.boardLabel, h.alightLabel))
        assertEquals(Duration.ofSeconds(1820), h.typicalRide)
        assertEquals(Duration.ZERO, h.transferMargin)
        assertNull(h.directionFilter)   // train : sens déduit du rapprochement des circulations
        assertNull(h.fallbackHeadway)

        d as Segment.Ride
        assertEquals(listOf(Lines.RER_D, Stops.GARE_DU_NORD, Stops.STADE_DE_FRANCE), listOf(d.lineRef, d.boardStopRef, d.alightStopRef))
        assertEquals("RER D", d.lineLabel)
        // Même gare, Navitia n'indique qu'une attente : marge minimale.
        assertEquals(NavitiaJourneyMapper.MIN_TRANSFER_MARGIN, d.transferMargin)

        assertEquals(Segment.Walk(min(11), "Stade de France Saint-Denis → Travail"), walkOut)   // 630 s
    }

    @Test
    fun `H + RER C + M14 - zones d'arret du metro et direction compatibles SIRI`() {
        val proposal = withoutRerDB.first()
        assertEquals("H + RER C + M14", proposal.option.name)
        val (h, c, m14) = proposal.rides()
        assertEquals(listOf(Stops.TAVERNY, Stops.ERMONT_EAUBONNE), listOf(h.boardStopRef, h.alightStopRef))
        assertEquals(listOf(Lines.RER_C, Stops.ERMONT_EAUBONNE, Stops.SAINT_OUEN_RER), listOf(c.lineRef, c.boardStopRef, c.alightStopRef))
        assertEquals(min(2), c.transferMargin)

        // Le quai M14 de Navitia (stop_point:IDFM:480341) est rattaché à la zone d'arrêt 480289,
        // celle que stop-monitoring connaît.
        assertEquals(listOf(Lines.M14, Stops.SAINT_OUEN_M14, Stops.SAINT_DENIS_PLEYEL_M14), listOf(m14.lineRef, m14.boardStopRef, m14.alightStopRef))
        assertEquals("M14", m14.lineLabel)
        assertEquals(min(4), m14.transferMargin)   // correspondance à pied de 240 s
        assertEquals("Saint-Denis - Pleyel", m14.directionFilter)
        assertEquals(min(5), m14.fallbackHeadway)

        assertEquals(Instant.parse("2026-11-09T07:04:35Z"), proposal.departure)   // 08:04:35 heure de Paris
        assertEquals(Instant.parse("2026-11-09T08:05:35Z"), proposal.arrival)
        assertEquals(2, proposal.transfers)
    }

    @Test
    fun `doublons fusionnes - un seul exemplaire par enchainement`() {
        assertEquals(
            listOf("H + RER C + M14", "H + H + T8", "H + M4 + M14", "H + M2 + M13"),
            withoutRerDB.map { it.option.name },
        )
        val ids = withoutRerDB.map { it.option.id }
        assertEquals(ids.size, ids.toSet().size)
        // Identifiant stable : la même réponse donne les mêmes identifiants.
        assertEquals(ids, proposals("journeys_taverny_stade-de-france_sans-rer-d-b.json").map { it.option.id })
        assertNotEquals(direct.single().option.id, withoutRerDB.first().option.id)
    }

    @Test
    fun `bout en bout - l'option generee est calculable avec les vrais passages`() {
        // Instantané stop-monitoring réel du samedi 07/11 à 16:42 UTC : les identifiants issus de Navitia
        // doivent retrouver les trains, sans aucune correspondance manuelle.
        val now = Instant.parse("2026-11-07T16:42:00Z")
        val planner = RoutePlanner()
        val snapshot = Fixtures.snapshot1642()

        val hd = planner.plan(direct.single().option, snapshot, now, maxItineraries = 1)
        assertEquals(PlanStatus.OK, hd.status)
        hd.itineraries.single().rideLegs.forEach { assertEquals(ArrivalSource.REAL_TIME, it.arrivalSource) }

        val m14 = planner.plan(withoutRerDB.first().option, snapshot, now, maxItineraries = 1)
        assertTrue(m14.status != PlanStatus.IMPOSSIBLE)
        val (h, c, _) = m14.itineraries.single().rideLegs
        assertEquals(ArrivalSource.REAL_TIME, h.arrivalSource)
        assertEquals(ArrivalSource.REAL_TIME, c.arrivalSource)
    }

    @Test
    fun `marche seule et rester dans le train`() {
        val body = """
            {"journeys": [
              {"nb_transfers": 0, "departure_date_time": "20261109T080000", "arrival_date_time": "20261109T110000",
               "sections": [{"type": "street_network", "mode": "walking", "duration": 10800}]},
              {"nb_transfers": 0, "departure_date_time": "20261109T080000", "arrival_date_time": "20261109T090000",
               "sections": [
                 ${ride("C01737", "43206", "43078", 900)},
                 {"type": "transfer", "transfer_type": "stay_in", "duration": 0},
                 ${ride("C01737", "43078", "412743", 300)},
                 {"type": "street_network", "duration": 61}
               ]}
            ]}
        """.trimIndent()
        val result = NavitiaJourneyMapper.toProposals(NavitiaJourneyMapper.parseJourneys(body), "A", "B", paris)
        val option = result.single().option   // l'itinéraire 100 % à pied est écarté
        assertEquals("H + H", option.name)
        val (first, second) = option.segments.filterIsInstance<Segment.Ride>()
        assertEquals(Duration.ZERO, first.transferMargin)
        assertEquals(Duration.ZERO, second.transferMargin)   // même train : aucune marge
        assertTrue(option.segments.first() is Segment.Ride)   // départ directement en gare : pas de marche
        assertEquals(Segment.Walk(min(2), "S412743 → B"), option.segments.last())
    }

    @Test
    fun `arret sans zone d'arret - itineraire ecarte`() {
        val body = """
            {"journeys": [{"departure_date_time": "20261109T080000", "arrival_date_time": "20261109T090000",
              "sections": [${ride("C01737", "43206", "", 900)}]}]}
        """.trimIndent()
        assertEquals(emptyList<TripProposal>(), NavitiaJourneyMapper.toProposals(NavitiaJourneyMapper.parseJourneys(body), "A", "B", paris))
    }

    @Test
    fun `itineraire avec un bus - ecarte (bus non pris en charge pour l'instant)`() {
        val bus = ride("C00487", "13258", "47898", 600).replace("physical_mode:LocalTrain", "physical_mode:Bus")
        val body = """
            {"journeys": [
              {"departure_date_time": "20261109T080000", "arrival_date_time": "20261109T090000",
               "sections": [$bus, ${ride("C01737", "47898", "462394", 900)}]},
              {"departure_date_time": "20261109T080000", "arrival_date_time": "20261109T090000",
               "sections": [${ride("C01737", "43206", "462394", 1800)}]}
            ]}
        """.trimIndent()
        val result = NavitiaJourneyMapper.toProposals(NavitiaJourneyMapper.parseJourneys(body), "A", "B", paris)
        assertEquals(listOf(Stops.TAVERNY), result.map { it.rides().single().boardStopRef })
    }

    @Test
    fun `lieux - Taverny trouve avec ses coordonnees`() {
        val places = NavitiaJourneyMapper.toPlaces(NavitiaJourneyMapper.parsePlaces(Fixtures.read("navitia/places_taverny.json")))
        val taverny = places.first()
        val essentials = taverny.copy(shortName = null, district = null, city = null, postalCode = null, lines = emptyList())
        assertEquals(Place("stop_area:IDFM:66557", "Taverny (Taverny)", Place.Kind.STOP_AREA, 2.221793, 49.025446), essentials)
        // Code postal lu au niveau de la commune ; 6 lignes dans la réponse, dont 5 bus : seule la H reste.
        assertEquals("95150", taverny.postalCode)
        assertEquals(null, taverny.district)
        assertEquals(listOf(PlaceLine("H", TransitMode.TRAIN, "84653D")), taverny.lines)
    }

    @Test
    fun `lieux - arrets desservis seulement par des bus ecartes`() {
        // 10 arrêts dans la réponse : 2 ont aussi un train (gardés, dans l'ordre de Navitia), 8 n'ont que des bus.
        val places = NavitiaJourneyMapper.toPlaces(NavitiaJourneyMapper.parsePlaces(Fixtures.read("navitia/places_taverny.json")))
        assertEquals(2, places.size)
        assertTrue(places.all { place -> place.lines.isNotEmpty() })
        // Les adresses et points d'intérêt n'ont pas de lignes : jamais écartés.
        val rivoli = NavitiaJourneyMapper.toPlaces(NavitiaJourneyMapper.parsePlaces(Fixtures.read("navitia/places_rivoli.json")))
        assertEquals(6, rivoli.size)
    }

    @Test
    fun `lieux - arret parisien avec ses lignes hors bus, arrondissement et code postal`() {
        val places = NavitiaJourneyMapper.toPlaces(NavitiaJourneyMapper.parsePlaces(Fixtures.read("navitia/places_louvre.json")))
        val stop = places.first { it.kind == Place.Kind.STOP_AREA }
        assertEquals("Palais Royal - Musée du Louvre", stop.shortName)
        assertEquals("Paris 1er Arrondissement", stop.district)
        assertEquals("Paris", stop.city)
        assertEquals("75001", stop.postalCode)   // pas la plage « 75000-75116 » de la commune
        // 12 lignes dans la réponse, dont 10 bus : seuls les métros restent, triés.
        assertEquals(listOf("M1", "M7"), stop.lines.map { it.label })
        assertEquals(listOf(TransitMode.METRO, TransitMode.METRO), stop.lines.map { it.mode })
        assertEquals("FFBE00", stop.lines.first().color)
        assertEquals(null, stop.category)
    }

    @Test
    fun `lieux - adresses de communes differentes et points d'interet avec leur categorie`() {
        val places = NavitiaJourneyMapper.toPlaces(NavitiaJourneyMapper.parsePlaces(Fixtures.read("navitia/places_rivoli.json")))
        val addresses = places.filter { it.kind == Place.Kind.ADDRESS }
        assertEquals(3, addresses.size)
        assertEquals("10 Rue de Rivoli", addresses.first().shortName)
        assertEquals("75004", addresses.first().postalCode)
        assertEquals(3, addresses.map { it.city }.distinct().size)   // homonymes distingués par la commune
        val poi = places.first { it.kind == Place.Kind.POI }
        assertEquals("Musée", poi.category)
        assertEquals("75001", poi.postalCode)
        assertEquals(emptyList<PlaceLine>(), poi.lines)
    }

    private fun ride(line: String, from: String, to: String, duration: Long) = """
        {"type": "public_transport", "duration": $duration,
         "display_informations": {"commercial_mode": "Train Transilien", "code": "H", "direction": "Gare du Nord (Paris)"},
         "links": [{"type": "line", "id": "line:IDFM:$line"}, {"type": "physical_mode", "id": "physical_mode:LocalTrain"}],
         "from": {"embedded_type": "stop_point", "stop_point": {"id": "sp:$from", "name": "S$from",
                  "codes": [{"type": "netex_monomodal_stopplace", "value": "monomodalStopPlace:$from"}]}},
         "to": {"embedded_type": "stop_point", "stop_point": {"id": "sp:$to", "name": "S$to",
                "codes": [{"type": "netex_monomodal_stopplace", "value": "monomodalStopPlace:$to"}]}}}
    """.trimIndent()
}
