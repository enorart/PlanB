package com.example.planb

import android.app.Application
import com.example.core.engine.RoutePlanner
import com.example.core.source.PassagesSource
import com.example.prim.PrimClient
import java.time.Clock

/** Injection de dépendances manuelle. */
class AppContainer(apiKey: String) {
    val clock: Clock = Clock.systemUTC()
    val passagesSource: PassagesSource = PrimClient(apiKey)
    val planner = RoutePlanner()
}

class PlanBApplication : Application() {
    val container: AppContainer by lazy { AppContainer(BuildConfig.PRIM_API_KEY) }
}
