package fr.enorart.planb.prim

import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Cause d'un échec d'appel PRIM (stop-monitoring ou Navitia), avec le message affiché à l'utilisateur.
 * Seul endroit où ces messages sont écrits : les clients et les écrans n'en composent pas d'autres.
 */
enum class PrimError(val message: String) {
    /** Aucune clé enregistrée : la requête n'a pas été envoyée. */
    MISSING_KEY("Clé API PRIM manquante : ajoute-la dans Paramètres."),
    KEY_REFUSED("Clé API refusée par PRIM : vérifie-la ou remplace-la dans Paramètres."),
    QUOTA_REACHED("Quota PRIM du jour atteint : réessaie demain."),
    SERVER("Le serveur PRIM rencontre un problème. Réessaie dans quelques minutes."),
    BAD_RESPONSE("Réponse PRIM illisible. Réessaie dans quelques minutes."),
    TIMEOUT("Le réseau ne répond pas. Vérifie ta connexion internet et réessaie."),
    OFFLINE("Pas de connexion internet. Vérifie le Wi-Fi ou les données mobiles et réessaie."),
    NETWORK("Connexion au serveur PRIM impossible. Vérifie ta connexion internet et réessaie."),

    /** Navitia ne relie pas le départ ou l'arrivée au réseau (ex. une adresse près de l'A86). */
    WALK_ONLY(
        "Aucun itinéraire en transport : le calculateur ne parvient pas à relier le départ ou l'arrivée au réseau " +
            "à pied. Choisis plutôt l'arrêt le plus proche ou une adresse voisine.",
    ),
    ;

    companion object {
        /** Statut HTTP d'une réponse PRIM → erreur, ou null si c'est un succès. */
        fun ofStatus(code: Int): PrimError? = when (code) {
            in 200..299 -> null
            401, 403 -> KEY_REFUSED
            429 -> QUOTA_REACHED
            else -> SERVER
        }

        /** Requête qui n'a pas abouti (OkHttp, Ktor, java.net) → erreur réseau. La cause peut être enveloppée. */
        fun ofNetworkFailure(e: Throwable): PrimError {
            val chain = generateSequence(e) { it.cause }.take(10).toList()
            return when {
                chain.any { it.isTimeout() } -> TIMEOUT
                chain.any { it is UnknownHostException || it is ConnectException || it is NoRouteToHostException } -> OFFLINE
                else -> NETWORK
            }
        }

        // OkHttp signale un délai dépassé par InterruptedIOException("timeout") ; Ktor par ses propres
        // *TimeoutException (HttpRequestTimeoutException, ConnectTimeoutException, SocketTimeoutException).
        private fun Throwable.isTimeout(): Boolean =
            this is SocketTimeoutException || this is InterruptedIOException || javaClass.simpleName.contains("Timeout")
    }
}

/**
 * Échec d'un appel PRIM. Le message est celui de [error] : affichable tel quel, sans la clé ni nom technique.
 * Le détail technique éventuel est dans [cause].
 */
class PrimException(val error: PrimError, cause: Throwable? = null) : Exception(error.message, cause)
