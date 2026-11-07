package com.example.planb

import android.app.Application
import com.example.core.engine.OptionSelector
import com.example.core.engine.RoutePlanner
import com.example.core.engine.SelectionCriterion
import com.example.core.source.PassagesSource
import com.example.prim.PrimClient
import java.time.Clock

/** Injection de dépendances manuelle. */
class AppContainer(apiKey: String) {
    val clock: Clock = Clock.systemUTC()
    val passagesSource: PassagesSource = PrimClient(apiKey)
    val planner = RoutePlanner()

    /**
     * Critère de choix : durée la plus courte (choix de l'utilisateur : mieux vaut attendre chez soi
     * qu'en correspondance). Alternative : SelectionCriterion.EARLIEST_ARRIVAL.
     */
    val selector = OptionSelector(SelectionCriterion.SHORTEST_DURATION)
}

class PlanBApplication : Application() {
    val container: AppContainer by lazy { AppContainer(BuildConfig.PRIM_API_KEY) }
}
