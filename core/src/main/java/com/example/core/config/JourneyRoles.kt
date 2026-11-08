package com.example.core.config

import com.example.core.model.Journey

/**
 * Les deux seuls déplacements de l'application : l'Aller et le Retour.
 * Le rôle est porté par l'identifiant du trajet (format JSON inchangé) : créer un trajet d'un rôle déjà présent
 * le remplace, il ne peut donc jamais y en avoir plus de deux.
 */
enum class JourneyRole(val id: String, val label: String) {
    OUTBOUND("aller", "Aller"),
    RETURN("retour", "Retour");

    val opposite: JourneyRole get() = if (this == OUTBOUND) RETURN else OUTBOUND

    companion object {
        fun of(journey: Journey): JourneyRole? = entries.firstOrNull { it.id == journey.id }
    }
}

fun List<Journey>.byRole(role: JourneyRole): Journey? = firstOrNull { it.id == role.id }

/** Remplace le trajet de même identifiant, sinon l'ajoute ; ordre Aller puis Retour. */
fun List<Journey>.withJourney(journey: Journey): List<Journey> {
    val updated = filter { it.id != journey.id } + journey
    return updated.sortedBy { j -> JourneyRole.of(j)?.ordinal ?: Int.MAX_VALUE }
}
