package fr.enorart.planb.settings

import fr.enorart.planb.core.model.Place

/**
 * Sous-titre d'un lieu trouvé par la recherche : catégorie d'un point d'intérêt, arrondissement, commune et code
 * postal. « Musée · 1er arrondissement · Paris 75001 », « Saint-Denis 93200 ». Null s'il n'y a rien à dire.
 */
internal fun Place.subtitle(): String? {
    val parts = listOfNotNull(
        category?.takeIf { kind == Place.Kind.POI },
        district?.let(::shortDistrict),
        listOfNotNull(city, postalCode).joinToString(" ").ifBlank { null },
    )
    return parts.joinToString(" · ").ifBlank { null }
}

/** « Paris 1er Arrondissement » → « 1er arrondissement » ; tout autre nom est gardé tel quel. */
internal fun shortDistrict(name: String): String =
    DISTRICT.matchEntire(name.trim())?.let { "${it.groupValues[1]} arrondissement" } ?: name

private val DISTRICT = Regex("""(?:Paris|Lyon|Marseille)\s+(\d+(?:er|e|ème))\s+Arrondissement""", RegexOption.IGNORE_CASE)
