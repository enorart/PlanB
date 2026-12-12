package fr.enorart.planb.core.source

import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.Visit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException

/** Passages de tous les arrêts d'un déplacement à un instant donné. */
data class PassagesSnapshot(
    val visitsByStop: Map<String, List<Visit>>,
    /** Arrêts dont la récupération a échoué → message d'erreur. */
    val errors: Map<String, String>,
    val fetchedAt: Instant,
) {
    /**
     * L'instantané peut-il servir au calcul de [journey] sans nouvel appel API ?
     * Oui si tous ses arrêts ont été interrogés **avec succès** et qu'il a moins de [maxAge].
     * Ex. : Aller et Retour utilisent les mêmes gares → basculer de l'un à l'autre ne rappelle pas l'API.
     * Une gare en échec (pas de connexion, PRIM en panne…) n'est jamais réutilisée : « Rafraîchir » réessaie aussitôt.
     */
    fun canServe(journey: Journey, now: Instant, maxAge: Duration): Boolean =
        Duration.between(fetchedAt, now) <= maxAge && journey.stopRefs.all { it in visitsByStop }

    /**
     * Tous les arrêts de [journey] ont été interrogés (succès ou erreur) : fin d'un rafraîchissement, même en échec
     * (sinon l'accueil relancerait l'appel sans fin). Pour réutiliser les données, voir [canServe].
     */
    fun covers(journey: Journey): Boolean = journey.stopRefs.all { it in visitsByStop || it in errors }
}

/**
 * Interroge chaque arrêt du déplacement une seule fois (dédoublonné, en parallèle).
 * Un arrêt en échec n'empêche pas les autres : son erreur est reportée dans [PassagesSnapshot.errors].
 */
suspend fun PassagesSource.fetchSnapshot(journey: Journey, clock: Clock): PassagesSnapshot =
    fetchSnapshot(journey.stopRefs, clock)

/** Interroge chacun des arrêts [stopRefs] (ex. les gares restantes d'un trajet suivi), comme ci-dessus. */
suspend fun PassagesSource.fetchSnapshot(stopRefs: Set<String>, clock: Clock): PassagesSnapshot = coroutineScope {
    val results = stopRefs.map { ref ->
        async {
            ref to try {
                Result.success(nextVisits(ref))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure<List<Visit>>(e)
            }
        }
    }.awaitAll()
    PassagesSnapshot(
        visitsByStop = results.mapNotNull { (ref, r) -> r.getOrNull()?.let { ref to it } }.toMap(),
        errors = results.mapNotNull { (ref, r) -> r.exceptionOrNull()?.let { ref to (it.message ?: it.javaClass.simpleName) } }.toMap(),
        fetchedAt = clock.instant(),
    )
}
