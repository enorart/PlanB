package com.example.planb.preferences

import kotlinx.coroutines.flow.StateFlow

/**
 * Clé API PRIM de l'utilisateur, gardée uniquement sur le téléphone.
 * [apiKey] vaut null tant qu'aucune clé n'est enregistrée : l'application affiche alors l'onboarding.
 */
interface ApiKeyStore {
    val apiKey: StateFlow<String?>
    suspend fun save(key: String)
    suspend fun clear()
}

/**
 * Clé telle qu'elle doit être enregistrée : le copier-coller ajoute souvent des espaces ou un retour à la ligne,
 * jamais présents dans un jeton PRIM. Null si rien n'a été saisi.
 */
fun normalizeApiKey(text: String): String? = text.filterNot { it.isWhitespace() }.ifEmpty { null }

/**
 * Forme d'un jeton PRIM (32 lettres et chiffres, mesuré le 22/11/2026), avec de la marge. Sinon, ce qui a été copié
 * n'est pas une clé (lien, phrase…) : message, et aucun appel.
 */
fun looksLikeApiKey(key: String): Boolean =
    key.length in 16..256 && key.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }

/** « …a1b2 » : de quoi reconnaître sa clé sans l'afficher. */
fun maskedApiKey(key: String): String = "…" + key.takeLast(4)
