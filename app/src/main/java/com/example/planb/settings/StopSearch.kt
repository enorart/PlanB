package com.example.planb.settings

import java.text.Normalizer

/**
 * Recherche souple dans une liste de noms (gares d'une ligne), comme dans une application de cartes :
 * - casse, accents, tirets et apostrophes ignorés : « epinay villetaneuse » trouve « Épinay - Villetaneuse » ;
 * - abréviations courantes : « st denis » trouve « Saint-Denis », « ste » = sainte, « bd », « av »… ;
 * - chaque mot tapé peut n'être que le début d'un mot du nom, dans n'importe quel ordre : « laz st » ;
 * - une petite faute de frappe est tolérée dans les mots de 4 lettres ou plus (2 au-delà de 8) : « villetaneus »,
 *   « eaubone » ;
 * - les noms collés ou coupés aussi : « saintdenis ».
 * Les meilleurs résultats d'abord (mots exacts, puis débuts de mots, puis fautes), l'ordre d'origine sinon.
 */
internal fun <T> searchByName(items: List<T>, query: String, name: (T) -> String): List<T> {
    val queryWords = searchWords(query)
    if (queryWords.isEmpty()) return items
    return items
        .mapIndexedNotNull { index, item -> matchCost(searchWords(name(item)), queryWords)?.let { Triple(item, it, index) } }
        .sortedWith(compareBy({ it.second }, { it.third }))
        .map { it.first }
}

/** Mots d'un texte pour la recherche : minuscules, sans accents ni ponctuation, abréviations développées. */
internal fun searchWords(text: String): List<String> =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "")
        .split(Regex("[^a-z0-9]+"))
        .filter { it.isNotEmpty() }
        .map { ABBREVIATIONS[it] ?: it }

/** Abréviations des noms de lieux (dans le texte tapé comme dans les noms). */
private val ABBREVIATIONS = mapOf(
    "st" to "saint", "ste" to "sainte", "sts" to "saints", "stes" to "saintes",
    "bd" to "boulevard", "bld" to "boulevard", "boul" to "boulevard",
    "av" to "avenue", "ave" to "avenue", "pl" to "place", "pte" to "porte",
    "fbg" to "faubourg", "rte" to "route", "chu" to "hopital",
)

/**
 * Coût de correspondance (plus petit = meilleur), ou null si [nameWords] ne correspond pas. Chaque mot tapé doit
 * correspondre à un mot du nom ; à défaut, le texte collé est cherché dans le nom collé (« saintdenis »).
 */
private fun matchCost(nameWords: List<String>, queryWords: List<String>): Int? {
    var total = 0
    for (q in queryWords) {
        val best = nameWords.mapNotNull { wordCost(it, q) }.minOrNull()
        if (best == null) {
            val glued = queryWords.joinToString("")
            return if (nameWords.joinToString("").contains(glued)) GLUED * queryWords.size else null
        }
        total += best
    }
    // Le nom commence par le premier mot tapé : en tête (« saint » → « Saint-Denis » avant « Gros Noyer Saint-Prix »).
    if (wordCost(nameWords.first(), queryWords.first()).let { it != null && it <= PREFIX }) total -= 1
    return total
}

private const val EXACT = 0
private const val PREFIX = 2
private const val GLUED = 3
private const val TYPO = 4

/** Un mot du nom [word] face à un mot tapé [typed] : exact, début de mot, ou faute de frappe tolérée. */
private fun wordCost(word: String, typed: String): Int? {
    if (word == typed) return EXACT
    if (word.startsWith(typed)) return PREFIX
    if (typed.length < 4) return null
    val allowed = if (typed.length >= 8) 2 else 1
    // Mot complet mal tapé (« eaubone ») ou début de mot mal tapé (« vilet » pour « villetaneuse »).
    val distance = minOf(levenshtein(word, typed), levenshtein(word.take(typed.length), typed))
    return if (distance <= allowed) TYPO + distance else null
}

/** Nombre minimal de lettres à ajouter, retirer ou remplacer pour passer de [a] à [b]. */
private fun levenshtein(a: String, b: String): Int {
    var previous = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val current = IntArray(b.length + 1)
        current[0] = i
        for (j in 1..b.length) {
            val substitution = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(previous[j] + 1, current[j - 1] + 1, substitution)
        }
        previous = current
    }
    return previous[b.length]
}
