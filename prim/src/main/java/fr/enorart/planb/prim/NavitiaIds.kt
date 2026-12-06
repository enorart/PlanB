package fr.enorart.planb.prim

import java.time.format.DateTimeFormatter

/**
 * Correspondance des identifiants Navitia et PRIM (stop-monitoring), vérifiée sur de vraies réponses (CLAUDE.md §7).
 * Seul endroit où ces formats sont écrits.
 */
internal object NavitiaIds {
    private const val PRIM_LINE = "STIF:Line::"
    private const val NAVITIA_LINE = "line:IDFM:"

    /** Format des dates Navitia, en heure locale : "20261109T080540". */
    val DATETIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    /** "line:IDFM:C01728" → "STIF:Line::C01728:" (null si le format est inconnu). */
    fun primLineRef(navitiaLineId: String): String? =
        navitiaLineId.removePrefix(NAVITIA_LINE).takeIf { it != navitiaLineId && it.isNotBlank() }?.let { "$PRIM_LINE$it:" }

    /** "STIF:Line::C01728:" → "line:IDFM:C01728" (null si le format est inconnu). */
    fun navitiaLine(primLineRef: String): String? =
        primLineRef.removePrefix(PRIM_LINE).removeSuffix(":")
            .takeIf { it != primLineRef && it.isNotBlank() }?.let { "$NAVITIA_LINE$it" }

    /** Code `netex_monomodal_stopplace` "monomodalStopPlace:43206" → zone d'arrêt "STIF:StopArea:SP:43206:". */
    fun stopAreaRef(codes: List<CodeDto>): String? =
        codes.firstOrNull { it.type == "netex_monomodal_stopplace" }?.value
            ?.removePrefix("monomodalStopPlace:")?.takeIf { it.isNotBlank() }
            ?.let { "STIF:StopArea:SP:$it:" }
}
