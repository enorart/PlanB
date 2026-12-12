package fr.enorart.planb.prim

/**
 * Identifiants PRIM utilisés par les tests sur données réelles (fixtures enregistrées).
 * Réservé aux tests : l'application ne contient aucun trajet en dur, ils viennent du stockage local.
 */
object Lines {
    const val H = "STIF:Line::C01737:"       // branche de Taverny
    const val RER_C = "STIF:Line::C01727:"
    const val RER_D = "STIF:Line::C01728:"
    const val M14 = "STIF:Line::C01384:"
}

object Stops {
    const val TAVERNY = "STIF:StopArea:SP:43206:"
    const val ERMONT_EAUBONNE = "STIF:StopArea:SP:47898:"
    const val GARE_DU_NORD = "STIF:StopArea:SP:462394:"
    const val STADE_DE_FRANCE = "STIF:StopArea:SP:43204:"
    const val SAINT_OUEN_RER = "STIF:StopArea:SP:43203:"
    const val SAINT_OUEN_M14 = "STIF:StopArea:SP:480289:"
    const val SAINT_DENIS_PLEYEL_M14 = "STIF:StopArea:SP:490775:"
    const val EPINAY_VILLETANEUSE = "STIF:StopArea:SP:43078:"
    const val SAINT_DENIS = "STIF:StopArea:SP:412743:"
}
