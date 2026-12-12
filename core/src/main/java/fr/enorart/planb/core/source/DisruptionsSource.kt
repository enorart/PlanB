package fr.enorart.planb.core.source

import fr.enorart.planb.core.model.Disruption
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.Segment
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.Clock
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException

/** Fournit les perturbations publiées pour une ligne (implémentée par :prim, Navitia `line_reports`). */
interface DisruptionsSource {
    /** Perturbations de [lineRef] (format PRIM `STIF:Line::C01737:`), passées, actuelles et futures. */
    suspend fun lineReports(lineRef: String): List<Disruption>
}

/** Perturbations de toutes les lignes d'un déplacement à un instant donné. */
data class DisruptionsSnapshot(
    val byLine: Map<String, List<Disruption>>,
    /** Lignes dont la récupération a échoué → message d'erreur. */
    val errors: Map<String, String>,
    val fetchedAt: Instant,
) {
    /** Toutes les lignes de [journey] ont été interrogées (succès ou erreur). */
    fun covers(journey: Journey): Boolean = journey.lineRefs.all { it in byLine || it in errors }
}

/** Lignes empruntées par le déplacement, toutes options confondues (dédoublonnées). */
val Journey.lineRefs: Set<String>
    get() = options.flatMap { o -> o.segments.filterIsInstance<Segment.Ride>().map { it.lineRef } }.toSet()

/**
 * Interroge chaque ligne du déplacement une seule fois (en parallèle). Une ligne en échec n'empêche pas les autres :
 * son erreur est reportée dans [DisruptionsSnapshot.errors].
 */
suspend fun DisruptionsSource.fetchDisruptions(journey: Journey, clock: Clock): DisruptionsSnapshot =
    fetchDisruptions(journey.lineRefs, clock)

/** Info trafic des lignes [lineRefs] (ex. les lignes restantes d'un trajet suivi), comme ci-dessus. */
suspend fun DisruptionsSource.fetchDisruptions(lineRefs: Set<String>, clock: Clock): DisruptionsSnapshot = coroutineScope {
    val results = lineRefs.map { ref ->
        async {
            ref to try {
                Result.success(lineReports(ref))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure<List<Disruption>>(e)
            }
        }
    }.awaitAll()
    DisruptionsSnapshot(
        byLine = results.mapNotNull { (ref, r) -> r.getOrNull()?.let { ref to it } }.toMap(),
        errors = results.mapNotNull { (ref, r) -> r.exceptionOrNull()?.let { ref to (it.message ?: it.javaClass.simpleName) } }.toMap(),
        fetchedAt = clock.instant(),
    )
}
