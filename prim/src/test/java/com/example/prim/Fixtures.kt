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

    /** Instantané cohérent des 7 arrêts de l'Aller, pris le 07/11/2026 à 16:42 UTC (samedi). */
    fun snapshot1642(): Map<String, List<Visit>> = listOf(
        Stops.TAVERNY to "taverny",
        Stops.GARE_DU_NORD to "gare-du-nord",
        Stops.STADE_DE_FRANCE to "stade-de-france",
        Stops.ERMONT_EAUBONNE to "ermont-eaubonne",
        Stops.SAINT_OUEN_RER to "saint-ouen-rer",
        Stops.SAINT_OUEN_M14 to "saint-ouen-m14",
        Stops.SAINT_DENIS_PLEYEL_M14 to "saint-denis-pleyel",
    ).associate { (ref, name) ->
        ref to StopMonitoringParser.parse(read("stop-monitoring_${name}_2026-11-07T1642Z.json"), ref)
    }

    /** Instantané cohérent des 9 gares (Aller et Retour), pris le 07/11/2026 à 17:47 UTC (samedi). */
    fun snapshot1747(): Map<String, List<Visit>> = listOf(
        Stops.TAVERNY to "taverny",
        Stops.GARE_DU_NORD to "gare-du-nord",
        Stops.STADE_DE_FRANCE to "stade-de-france",
        Stops.ERMONT_EAUBONNE to "ermont-eaubonne",
        Stops.SAINT_OUEN_RER to "saint-ouen-rer",
        Stops.SAINT_OUEN_M14 to "saint-ouen-m14",
        Stops.SAINT_DENIS_PLEYEL_M14 to "saint-denis-pleyel",
        Stops.EPINAY_VILLETANEUSE to "epinay",
        Stops.SAINT_DENIS to "saint-denis",
    ).associate { (ref, name) ->
        ref to StopMonitoringParser.parse(read("stop-monitoring_${name}_2026-11-07T1747Z.json"), ref)
    }

    fun allerSnapshot(): Map<String, List<Visit>> = mapOf(
        Stops.TAVERNY to StopMonitoringParser.parse(read(TAVERNY), Stops.TAVERNY),
        Stops.GARE_DU_NORD to StopMonitoringParser.parse(read(GARE_DU_NORD), Stops.GARE_DU_NORD),
        Stops.STADE_DE_FRANCE to StopMonitoringParser.parse(read(STADE_DE_FRANCE), Stops.STADE_DE_FRANCE),
    )
}
