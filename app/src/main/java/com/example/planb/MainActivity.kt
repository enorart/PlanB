package com.example.planb

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.planb.debug.DebugScreen
import com.example.planb.debug.DebugViewModel
import com.example.planb.ui.theme.PlanBTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PlanBApplication).container
        setContent {
            PlanBTheme {
                val vm: DebugViewModel = viewModel(factory = viewModelFactory {
                    initializer { DebugViewModel(container) }
                })
                val state by vm.state.collectAsState()
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    DebugScreen(
                        state,
                        onRefresh = vm::refresh,
                        onSelectJourney = vm::selectJourney,
                        modifier = Modifier.padding(innerPadding),
                    )
                }
            }
        }
    }
}
