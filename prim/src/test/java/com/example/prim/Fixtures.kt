package com.example.prim

import com.example.core.config.HardcodedJourneys.Stops
import com.example.core.model.Visit

/** Vraies réponses PRIM enregistrées le 07/11/2026 vers 15:06 UTC (samedi), clé retirée. */
object Fixtures {
    const val TAVERNY = "stop-monitoring_taverny_2026-11-07T1506Z.json"
    const val GARE_DU_NORD = "stop-monitoring_gare-du-nord_2026-11-07T1506Z.json"
    const val STADE_DE_FRANCE = "stop-monitoring_stade-de-france_2026-11-07T1506Z.json"

    fun read(name: String): String =
        Fixtures::class.java.getResource("/fixtures/$name")!!.readText(Charsets.UTF_8)

    fun allerSnapshot(): Map<String, List<Visit>> = mapOf(
        Stops.TAVERNY to StopMonitoringParser.parse(read(TAVERNY), Stops.TAVERNY),
        Stops.GARE_DU_NORD to StopMonitoringParser.parse(read(GARE_DU_NORD), Stops.GARE_DU_NORD),
        Stops.STADE_DE_FRANCE to StopMonitoringParser.parse(read(STADE_DE_FRANCE), Stops.STADE_DE_FRANCE),
    )
}
