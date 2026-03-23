package com.ant.networkcellanalyzer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ant.networkcellanalyzer.ui.navigation.AppNavHost
import com.ant.networkcellanalyzer.ui.theme.NetworkCellAnalyzerTheme
import com.ant.networkcellanalyzer.worker.CellDataWorker
import dagger.hilt.android.AndroidEntryPoint

/**
 * Main activity – hosts the Compose navigation graph and
 * schedules the periodic cell-data collection worker.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Schedule periodic background data collection (every 10 s)
        CellDataWorker.schedule(applicationContext)

        setContent {
            NetworkCellAnalyzerTheme {
                AppNavHost()
            }
        }
    }
}
