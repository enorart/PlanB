package com.example.planb

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.planb.ui.theme.PlanBTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

// Écran de vérification temporaire (v0) : clé chargée + appel stop-monitoring brut.
// Sera remplacé par l'écran de debug v1 (PrimClient Ktor dans :prim).

private const val TEST_MONITORING_REF = "STIF:StopArea:SP:71517:"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PlanBTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    SmokeTestScreen(Modifier.padding(innerPadding).padding(16.dp))
                }
            }
        }
    }
}

@Composable
fun SmokeTestScreen(modifier: Modifier = Modifier) {
    val apiKey = BuildConfig.PRIM_API_KEY
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Hello Plan B !", style = MaterialTheme.typography.headlineMedium)
        Text(
            if (apiKey.isNotBlank()) "✅ Clé PRIM chargée (${apiKey.length} caractères)"
            else "❌ Clé PRIM absente : ajouter prim.apiKey=... dans local.properties"
        )
        Button(
            enabled = apiKey.isNotBlank() && !loading,
            onClick = {
                loading = true
                result = "Appel en cours…"
                scope.launch {
                    result = withContext(Dispatchers.IO) { callStopMonitoring(apiKey, TEST_MONITORING_REF) }
                    loading = false
                }
            },
        ) { Text("Tester l'API PRIM") }
        Text("Arrêt testé : $TEST_MONITORING_REF", style = MaterialTheme.typography.bodySmall)
        if (result.isNotEmpty()) {
            Text(result, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun callStopMonitoring(apiKey: String, monitoringRef: String): String = try {
    val url = URL(
        "https://prim.iledefrance-mobilites.fr/marketplace/stop-monitoring?MonitoringRef=" +
            URLEncoder.encode(monitoringRef, "UTF-8")
    )
    val conn = (url.openConnection() as HttpURLConnection).apply {
        setRequestProperty("apikey", apiKey)
        setRequestProperty("Accept", "application/json")
        setRequestProperty("Accept-Encoding", "gzip")
        connectTimeout = 10_000
        readTimeout = 10_000
    }
    try {
        val code = conn.responseCode
        val raw = if (code in 200..299) conn.inputStream else conn.errorStream
        val stream = if (conn.contentEncoding == "gzip") GZIPInputStream(raw) else raw
        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        val visits = Regex("\"MonitoredVehicleJourney\"").findAll(body).count()
        "HTTP $code — $visits passage(s)\n\n${body.take(1500)}"
    } finally {
        conn.disconnect()
    }
} catch (e: Exception) {
    "Erreur : ${e.javaClass.simpleName} — ${e.message}"
}
