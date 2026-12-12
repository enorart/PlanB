package fr.enorart.planb.prim

/** Résultat du test d'une clé PRIM ([PrimClient.checkKey]). */
sealed interface KeyCheck {
    /** Clé acceptée par PRIM. [quotaReached] : clé reconnue, mais quota du jour déjà atteint (HTTP 429). */
    data class Valid(val quotaReached: Boolean) : KeyCheck

    /** Clé refusée (HTTP 401 / 403) : mal copiée, ou supprimée sur le site PRIM. */
    data object Rejected : KeyCheck

    /** Test impossible (pas de réseau, serveur en erreur) : la clé n'est ni bonne ni mauvaise. */
    data class Unreachable(val message: String) : KeyCheck
}
