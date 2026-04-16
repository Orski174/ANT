package com.ant.networkcellanalyzer.ui.screens.monitor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NetworkCell
import androidx.compose.material.icons.filled.SignalCellular4Bar
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ant.networkcellanalyzer.domain.model.CellMeasurement
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState

/**
 * Real-time cellular monitoring screen.
 *
 * Shows live cell data updated every 3 seconds.
 * Requests location + phone-state permissions before reading cell info.
 */
@OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MonitorScreen() {
    val permissionsState = rememberMultiplePermissionsState(
        permissions = listOf(
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.READ_PHONE_STATE,
        )
    )

    LaunchedEffect(Unit) {
        if (!permissionsState.allPermissionsGranted) {
            permissionsState.launchMultiplePermissionRequest()
        }
    }

    if (!permissionsState.allPermissionsGranted) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Live Monitor") },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .padding(padding)
                    .padding(16.dp)
                    .fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PermissionRationale(onRequest = { permissionsState.launchMultiplePermissionRequest() })
            }
        }
        return
    }

    MonitorContent()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MonitorContent(viewModel: MonitorViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsState()
    val pullToRefreshState = rememberPullToRefreshState()

    if (pullToRefreshState.isRefreshing) {
        LaunchedEffect(true) {
            viewModel.refresh()
            pullToRefreshState.endRefresh()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Live Monitor") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .nestedScroll(pullToRefreshState.nestedScrollConnection)
                .padding(padding),
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Upload status indicator
                uiState.lastSubmitSuccess?.let { success ->
                    val color = if (success) MaterialTheme.colorScheme.tertiary
                                else MaterialTheme.colorScheme.error
                    val label = if (success) "✓ Data sent to server" else "✗ Failed to send data"
                    Surface(color = color.copy(alpha = 0.15f), shape = MaterialTheme.shapes.small) {
                        Text(
                            text = label,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = color,
                        )
                    }
                }

                when {
                    uiState.isLoading && uiState.measurement == null ->
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    uiState.error != null ->
                        ErrorCard(message = uiState.error!!)
                    uiState.measurement != null ->
                        MeasurementCard(measurement = uiState.measurement!!)
                }

                if (uiState.isLoading && uiState.measurement != null) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            PullToRefreshContainer(
                state = pullToRefreshState,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}

@Composable
private fun MeasurementCard(measurement: CellMeasurement) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Cell Information", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            HorizontalDivider()
            InfoRow(icon = Icons.Default.NetworkCell,  label = "Operator",      value = measurement.operatorName ?: "–")
            InfoRow(icon = Icons.Default.Wifi,          label = "Network Type",  value = measurement.networkType ?: "–")
            InfoRow(icon = Icons.Default.SignalCellular4Bar, label = "Signal Power", value = measurement.signalPowerDbm?.let { "$it dBm" } ?: "–")
            InfoRow(icon = Icons.Default.Wifi,          label = "SNR/SINR",      value = measurement.snrDb?.let { "$it dB" } ?: "–")
            InfoRow(icon = Icons.Default.NetworkCell,  label = "Frequency Band",value = measurement.frequencyBand ?: "–")
            InfoRow(icon = Icons.Default.NetworkCell,  label = "Cell ID",       value = measurement.cellId ?: "–")
            InfoRow(icon = Icons.Default.NetworkCell,  label = "MCC/MNC",       value = measurement.mccMnc ?: "–")
            HorizontalDivider()
            Text(
                text = "Measured: ${measurement.measuredAt}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InfoRow(icon: ImageVector, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Text(text = "$label:", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(120.dp))
        Text(text = value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ErrorCard(message: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Text(
            text = message,
            modifier = Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@Composable
private fun PermissionRationale(onRequest: () -> Unit) {
    Card {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Permissions Required", style = MaterialTheme.typography.titleMedium)
            Text("Location and Phone State permissions are needed to read cell network data.")
            Button(onClick = onRequest) { Text("Grant Permissions") }
        }
    }
}
