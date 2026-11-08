package com.example.planb.settings

import kotlin.coroutines.cancellation.CancellationException

/**
 * Exécute un appel réseau des écrans de configuration et renvoie le message d'erreur à afficher (null si tout va
 * bien). L'annulation de la coroutine (écran quitté) est propagée.
 */
internal suspend fun apiErrorOf(block: suspend () -> Unit): String? = try {
    block()
    null
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    e.message ?: "Erreur inconnue"
}
