package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.ArrivalSource
import fr.enorart.planb.core.model.Leg
import fr.enorart.planb.core.model.NextDeparture
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.Visit
import java.time.Duration
import java.time.Instant

/**
 * Départs d'une ligne entre deux gares ([ride]), préparés une fois par calcul à partir des passages temps réel :
 * ce qui ne dépend pas de l'heure à laquelle on est prêt (index de la descente, sens prouvés, fréquence observée).
 * Les départs possibles à partir d'une heure donnée en sont déduits ([candidateLegs], [nextLeg]).
 *
 * Partagé par le calcul des itinéraires ([RoutePlanner]) et le suivi ([TripTracker]) : mêmes règles de validité d'un
 * train (non annulé, bon sens, dessert la descente). Créé par [RoutePlanner.departures], qui fixe les réglages.
 */
internal class LineDepartures(
    private val ride: Segment.Ride,
    visitsByStop: Map<String, List<Visit>>,
    /** Voir [RoutePlanner] : un train absent de la descente ne la dessert pas si les données vont au-delà de cette marge. */
    private val horizonSlack: Duration,
    /** Voir [RoutePlanner] : durée couverte par la série de départs estimés. */
    private val fallbackSpan: Duration,
) {
    /** Passages de la ligne à la montée, y compris annulés ou déjà partis (preuves de sens). */
    private val lineVisits = visitsByStop[ride.boardStopRef].orEmpty().filter { it.lineRef == ride.lineRef }

    /** Passages où l'on peut monter : non annulés, avec un départ, dans la direction du filtre éventuel. */
    private val boardable = lineVisits.filter { v ->
        !v.cancelled && v.departureTime != null &&
            (ride.directionFilter == null || v.destinationName.matches(ride.directionFilter))
    }

    private val alightVisits = visitsByStop[ride.alightStopRef].orEmpty().filter { it.lineRef == ride.lineRef }
    private val alightByJourney = alightVisits.filter { it.journeyRef != null }.associateBy { it.journeyRef }

    /**
     * Passage du train [journeyRef] à l'arrêt de descente (null s'il n'y est pas ou plus listé, ou si les numéros ne
     * sont pas comparables d'une gare à l'autre : le même numéro y désigne un autre train).
     */
    fun alightVisit(journeyRef: String): Visit? = if (refsComparable) alightByJourney[journeyRef] else null

    /** Passage du train [journeyRef] à l'arrêt de montée (null s'il n'y est pas ou plus listé). */
    fun boardVisit(journeyRef: String): Visit? = lineVisits.firstOrNull { it.journeyRef == journeyRef }

    /**
     * Les numéros de train (`DatedVehicleJourneyRef`) sont-ils les mêmes aux deux gares ? Vérifié pour H, RER C, RER D
     * et M14 ; FAUX pour le M13 le 05/12/2026 (le train parti de Saint-Lazare à 16:05 est « 170.A » là-bas,
     * « 177.A » à Porte de Saint-Ouen). Sans aucun numéro commun alors que les deux gares listent la ligne, le
     * rapprochement par numéro est impossible : un train absent de la descente ne prouve plus rien.
     *
     * Un numéro commun peut aussi n'être qu'une coïncidence : les numéros de course du M13 se suivent le long de la
     * ligne (169 à 172 à Saint-Lazare, 173 à 179 à Porte de Saint-Ouen le 05/12/2026), et les plages se touchent.
     * Avec un filtre de direction, un train dans le bon sens qui serait passé à la descente avant de partir de la
     * montée est impossible : un tel numéro commun prouve que les numéros désignent des trains différents (bug du
     * 14/12/2026 : le métro choisi, rejeté à cause de ce faux rapprochement, était noté « supprimé » dans le suivi).
     */
    private val refsComparable: Boolean = run {
        val boardRefs = lineVisits.mapNotNull { it.journeyRef }.toSet()
        if (boardRefs.isEmpty() || alightByJourney.isEmpty()) return@run true
        boardRefs.any { it in alightByJourney } && lineVisits.none { it.contradictsAlight() }
    }

    /** Train dans le bon sens (filtre de direction) dont le numéro est listé à la descente AVANT son départ d'ici. */
    private fun Visit.contradictsAlight(): Boolean {
        val filter = ride.directionFilter ?: return false
        val departure = departureTime ?: return false
        if (cancelled || !destinationName.matches(filter)) return false
        val alight = journeyRef?.let { alightByJourney[it] } ?: return false
        val passage = alight.arrivalTime ?: alight.departureTime ?: return false
        return !alight.cancelled && passage <= departure
    }

    // Horizon calculé sur les ARRIVÉES uniquement : à un terminus (ex. M14 à Pleyel), les départs
    // listés ne disent rien des trains qui arrivent.
    private val alightHorizon = alightVisits.mapNotNull { it.arrivalTime }.maxOrNull()

    /**
     * Destinations des trains CONFIRMÉS dans le bon sens (retrouvés à la descente, arrivée après le départ),
     * moins les destinations RÉFUTÉES (un train vers cette destination, couvert par l'horizon de la descente, n'y
     * passe pas : la destination a plusieurs itinéraires, ex. H Gare du Nord → Persan-Beaumont via Taverny OU via
     * Montsoult). Au-delà de l'horizon, seul un train de destination prouvée est accepté : sinon un train en sens
     * inverse (ex. le soir à Taverny, uniquement des H vers Persan-Beaumont) passerait pour un train « pas encore
     * visible » à la descente. Tous les passages listés servent de preuve, y compris ceux déjà partis.
     */
    private val provenDestinations: Set<String?> = run {
        val dated = lineVisits.filter { it.departureTime != null }
        val confirmed = dated.filter { board ->
            val arrival = board.journeyRef?.let { alightByJourney[it] }?.arrivalTime
            arrival != null && arrival > board.departureTime!!
        }.map { it.destinationName }.toSet()
        val refuted = dated.filter { board ->
            !board.cancelled && (board.journeyRef == null || board.journeyRef !in alightByJourney) &&
                alightHorizon != null && alightHorizon >= board.departureTime!! + ride.typicalRide + horizonSlack
        }.map { it.destinationName }.toSet()
        confirmed - refuted
    }

    /** Départs connus dans la bonne direction, triés (repli par fréquence). */
    private val knownDepartures = boardable.mapNotNull { it.departureTime }.distinct().sorted()

    /** Fréquence du repli : mesurée sur les départs connus, sinon celle de l'option ; null = pas de repli. */
    private val headway: Duration? = ride.fallbackHeadway?.let { observedWorstHeadway(knownDepartures) ?: it }

    /**
     * Départs possibles à partir de [readyAt], triés, ne gardant que les trains qui desservent l'arrêt de
     * descente dans le bon sens ; puis, si l'option l'autorise, la série de départs estimés par fréquence.
     */
    fun candidateLegs(readyAt: Instant, transfer: Duration = Duration.ZERO): Sequence<Leg.RideLeg> =
        realLegs(readyAt, transfer) + fallbackLegs(readyAt, transfer)

    /** Départs connus (temps réel) à partir de [readyAt]. */
    fun realLegs(readyAt: Instant, transfer: Duration): Sequence<Leg.RideLeg> = boardable.asSequence()
        .filter { it.departureTime!! >= readyAt }
        .distinctBy { it.journeyRef ?: it }
        .sortedBy { it.departureTime }
        .mapNotNull { board ->
            val departure = board.departureTime!!
            val match = board.journeyRef?.let { alightByJourney[it] }
            if (!refsComparable) {
                // Numéros différents d'une gare à l'autre : sens garanti seulement par le filtre de direction (déjà
                // appliqué à la montée) ; arrivée lue à la descente par l'heure, sinon estimée.
                if (ride.directionFilter == null) return@mapNotNull null
                val arrival = arrivalByTime(departure)
                Leg.RideLeg(
                    ride, board.journeyRef, board.destinationName, readyAt, departure,
                    arrival ?: (departure + ride.typicalRide),
                    if (arrival != null) ArrivalSource.REAL_TIME else ArrivalSource.ESTIMATED,
                    transfer, platform = board.platform,
                )
            } else if (match != null) {
                // Même train trouvé à l'arrêt de descente : il doit y ARRIVER, et après être parti d'ici
                // (sinon c'est le sens inverse, ou une gare d'origine).
                val arrival = match.arrivalTime
                if (match.cancelled || arrival == null || arrival <= departure) return@mapNotNull null
                Leg.RideLeg(ride, board.journeyRef, board.destinationName, readyAt, departure, arrival, ArrivalSource.REAL_TIME, transfer, platform = board.platform)
            } else {
                // Absent de l'arrêt de descente : soit au-delà de l'horizon des données, soit ne le dessert pas.
                val estimated = departure + ride.typicalRide
                val withinHorizon = alightHorizon != null && alightHorizon >= estimated + horizonSlack
                if (withinHorizon) return@mapNotNull null
                // Sans données à la descente ni filtre de direction, impossible de vérifier le sens.
                if (alightHorizon == null && ride.directionFilter == null) return@mapNotNull null
                // Sens non vérifiable : accepté seulement via le filtre de direction de l'option (déjà appliqué
                // à la montée) ou une destination confirmée dans le bon sens et jamais réfutée.
                if (ride.directionFilter == null && board.destinationName !in provenDestinations) return@mapNotNull null
                Leg.RideLeg(ride, board.journeyRef, board.destinationName, readyAt, departure, estimated, ArrivalSource.ESTIMATED, transfer, platform = board.platform)
            }
        }

    /**
     * Numéros non comparables : arrivée du train parti à [departure], lue à la descente par l'heure. Le passage dans le
     * bon sens dont l'arrivée est la plus proche de l'arrivée prévue (départ + durée habituelle), à
     * [TIME_MATCH_TOLERANCE] près ; null sinon (arrivée estimée).
     */
    private fun arrivalByTime(departure: Instant): Instant? {
        val expected = departure + ride.typicalRide
        return alightVisits.asSequence()
            .filter { !it.cancelled && (ride.directionFilter == null || it.destinationName.matches(ride.directionFilter)) }
            .mapNotNull { it.arrivalTime }
            .filter { it > departure }
            .minByOrNull { Duration.between(it, expected).abs() }
            ?.takeIf { Duration.between(it, expected).abs() <= TIME_MATCH_TOLERANCE }
    }

    /**
     * Repli par fréquence (métro, tram…) : quand les passages connus sont épuisés — typiquement parce que le
     * temps réel ne couvre que ~10 min — on suppose un départ au pire une fréquence après le dernier passage
     * connu (ou après readyAt). Série de départs estimés, un par fréquence : « sur le quai à X → parti au plus
     * tard à X + fréquence ». La série permet aussi de partir plus tard (voir la dominance dans plan()).
     * Bornée à fallbackSpan.
     */
    private fun fallbackLegs(readyAt: Instant, transfer: Duration): Sequence<Leg.RideLeg> {
        val headway = headway ?: return emptySequence()
        val start = maxOf(readyAt, knownDepartures.lastOrNull() ?: readyAt)
        return generateSequence(start) { it + headway }
            .takeWhile { it < start + fallbackSpan }
            .mapIndexed { k, onPlatform ->
                val departure = onPlatform + headway
                Leg.RideLeg(
                    segment = ride,
                    journeyRef = null,
                    destinationName = null,
                    // k = 0 : l'heure où l'on est réellement prêt ; ensuite, l'heure où il faut être sur le quai.
                    readyAt = if (k == 0) readyAt else onPlatform,
                    departure = departure,
                    arrival = departure + ride.typicalRide,
                    arrivalSource = ArrivalSource.ESTIMATED,
                    transfer = transfer,
                    departureEstimated = true,
                    estimatedHeadway = headway,
                )
            }
    }

    /**
     * Prochain trajet à partir de [readyAt] : rester à bord du train [previous] s'il dessert aussi la descente et n'y
     * arrive pas plus tard, sinon le premier départ valable ; avec son Plan B (départ suivant). Null : aucun train.
     * [allowStay] faux : on ne reste pas à bord (ex. « J'ai raté ce train »).
     */
    fun nextLeg(
        readyAt: Instant,
        transfer: Duration,
        previous: Leg.RideLeg?,
        allowStay: Boolean = true,
        /** Seulement les trains partant strictement après (« J'ai raté » : jamais le train raté lui-même). */
        after: Instant? = null,
    ): Leg.RideLeg? {
        val candidates = candidateLegs(readyAt, transfer).filter { after == null || it.departure > after }
        val stay = if (allowStay) previous?.let { stayOnBoard(it) } else null
        val leg = listOfNotNull(stay, candidates.firstOrNull()).minByOrNull { it.arrival } ?: return null
        return if (leg.staysOnBoard) leg else leg.withNextFrom(candidates)
    }

    /** [leg] avec son Plan B : le départ qui le suit parmi les départs possibles à partir de [readyAt]. */
    fun withNext(leg: Leg.RideLeg, readyAt: Instant, transfer: Duration): Leg.RideLeg =
        if (leg.staysOnBoard) leg else leg.withNextFrom(candidateLegs(readyAt, transfer))

    /**
     * Le train du trajet [previous] continue-t-il vers la descente de ce trajet ? Si oui, trajet « rester à bord » :
     * pas de marge de correspondance, l'attente est le temps d'arrêt en gare.
     * Ex. : le samedi, le H de Taverny s'arrête aussi à Saint-Denis → inutile de changer à Épinay.
     */
    fun stayOnBoard(previous: Leg.RideLeg): Leg.RideLeg? {
        val journeyRef = previous.journeyRef ?: return null
        // Uniquement si l'arrêt est CONFIRMÉ en temps réel : rester à bord d'un train qui, finalement,
        // ne s'arrête pas (ex. H de Taverny en semaine à Saint-Denis) ferait rater la destination.
        // Les départs estimés par fréquence n'ont pas de journeyRef : inutile de les générer.
        return realLegs(readyAt = previous.arrival, transfer = Duration.ZERO)
            .firstOrNull { it.journeyRef == journeyRef }
            ?.takeIf { it.arrivalSource == ArrivalSource.REAL_TIME }
            ?.copy(staysOnBoard = true)
    }
}

/** Ajoute le départ qui suit celui-ci parmi [candidates] (mêmes règles : bon sens, non annulé, dessert la descente). */
internal fun Leg.RideLeg.withNextFrom(candidates: Sequence<Leg.RideLeg>): Leg.RideLeg {
    val following = candidates.firstOrNull { it.departure > departure } ?: return this
    return copy(next = NextDeparture(following.departure, following.departureEstimated))
}

/**
 * Premier train : heure où il faut être sur le quai. Départ temps réel : pile au départ (pas d'attente). Départ estimé
 * par fréquence : à [Leg.RideLeg.readyAt], l'attente est « au plus » une fréquence.
 */
internal val Leg.RideLeg.onPlatform: Instant get() = if (departureEstimated) readyAt else departure

/**
 * Fréquence observée : le plus grand écart entre deux départs consécutifs connus (hypothèse prudente,
 * qui s'adapte à l'heure et aux perturbations). Null s'il y a moins de 2 départs pour la mesurer.
 */
private fun observedWorstHeadway(sortedDepartures: List<Instant>): Duration? =
    sortedDepartures.zipWithNext { a, b -> Duration.between(a, b) }.maxOrNull()

/**
 * La destination contient-elle le filtre de direction, sans tenir compte de la casse, des accents, des espaces ni de la
 * ponctuation ? Navitia écrit « Saint-Denis - Université », le temps réel « Saint-Denis-Université » (vérifié le
 * 05/12/2026 : avec une comparaison stricte, aucun M13 n'était retenu).
 */
private fun String?.matches(filter: String): Boolean = this != null && compact(this).contains(compact(filter))

private fun compact(text: String): String =
    java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).replace(NOT_ALPHANUMERIC, "")

private val NOT_ALPHANUMERIC = Regex("[^a-z0-9]")

/** Arrivée lue par l'heure (numéros non comparables) : écart maximal avec l'arrivée prévue. */
private val TIME_MATCH_TOLERANCE: Duration = Duration.ofMinutes(2)
