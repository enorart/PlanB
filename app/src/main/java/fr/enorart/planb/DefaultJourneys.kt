package fr.enorart.planb

import android.content.Context
import fr.enorart.planb.core.config.JourneyConfigCodec
import fr.enorart.planb.core.model.Journey
import java.io.FileNotFoundException

/**
 * Trajets proposés au tout premier lancement (fichier absent du stockage local).
 *
 * Ils viennent de l'asset `default_journeys.json`, présent uniquement dans les versions de debug
 * (`app/src/debug/assets/`) : le développeur retrouve ses trajets de test. La version release n'a pas
 * cet asset et démarre vide (l'utilisateur crée ses trajets lui-même). Aucun trajet n'est écrit en dur.
 */
object DefaultJourneys {
    const val ASSET = "default_journeys.json"

    fun load(context: Context): List<Journey> = try {
        context.assets.open(ASSET).bufferedReader(Charsets.UTF_8).use { JourneyConfigCodec.decode(it.readText()) }
    } catch (e: FileNotFoundException) {
        emptyList()
    }
}
