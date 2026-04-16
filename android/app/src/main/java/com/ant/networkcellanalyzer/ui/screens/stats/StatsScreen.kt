package com.ant.networkcellanalyzer.ui.screens.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ant.networkcellanalyzer.domain.model.DeviceStats
import com.ant.networkcellanalyzer.domain.model.NetworkTypeStats
import com.ant.networkcellanalyzer.domain.model.OperatorStats
import com.ant.networkcellanalyzer.domain.model.Stats
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Statistics screen with date-range selection and aggregated charts/tables.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    viewModel: StatsViewModel = hiltViewModel(),
    onDeviceClick: (String) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Statistics") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .padding(horizontal = 16.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
        ) {
            item {
                DateRangeSelector(
                    from = uiState.fromDate,
                    to = uiState.toDate,
                    onApply = { from, to -> viewModel.loadStats(from, to) },
                )
            }

            when {
                uiState.isLoading -> item {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                uiState.error != null -> item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Text(
                            text = uiState.error!!,
                            modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
                uiState.stats != null -> {
                    val stats = uiState.stats!!

                    item { SummaryCard(stats) }

                    item {
                        SectionHeader("By Operator")
                    }
                    items(stats.perOperator) { OperatorStatRow(it) }

                    item { SectionHeader("By Network Type") }
                    items(stats.perNetworkType) { NetworkTypeStatRow(it) }

                    item { SectionHeader("By Device") }
                    items(stats.perDevice) { DeviceStatRow(it, onClick = { onDeviceClick(it.deviceId) }) }
                }
            }
        }
    }
}

// ── Date Range Selector ───────────────────────────────────────────────────────

@Composable
private fun DateRangeSelector(
    from: LocalDate?,
    to: LocalDate?,
    onApply: (LocalDate?, LocalDate?) -> Unit,
) {
    val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    var fromText by remember(from) { mutableStateOf(from?.format(fmt) ?: "") }
    var toText by remember(to) { mutableStateOf(to?.format(fmt) ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Default.DateRange, contentDescription = null)
                Text("Date Range Filter", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = fromText,
                    onValueChange = { fromText = it; error = null },
                    label = { Text("From (yyyy-MM-dd)") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = toText,
                    onValueChange = { toText = it; error = null },
                    label = { Text("To (yyyy-MM-dd)") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val parsedFrom = fromText.parseLocalDateOrNull()
                    val parsedTo = toText.parseLocalDateOrNull()
                    if (fromText.isNotBlank() && parsedFrom == null) { error = "Invalid 'from' date"; return@Button }
                    if (toText.isNotBlank() && parsedTo == null) { error = "Invalid 'to' date"; return@Button }
                    onApply(parsedFrom, parsedTo)
                }) { Text("Apply") }
                OutlinedButton(onClick = { fromText = ""; toText = ""; onApply(null, null) }) {
                    Text("Clear")
                }
            }
        }
    }
}

private fun String.parseLocalDateOrNull(): LocalDate? = runCatching {
    LocalDate.parse(this, DateTimeFormatter.ofPattern("yyyy-MM-dd"))
}.getOrNull()

// ── Summary Card ─────────────────────────────────────────────────────────────

@Composable
private fun SummaryCard(stats: Stats) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Overview", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            HorizontalDivider()
            StatLine("Total measurements", stats.totalMeasurements.toString())
            StatLine("Connected devices", stats.connectedDevices.toString())
        }
    }
}

// ── Stat Rows ─────────────────────────────────────────────────────────────────

@Composable
private fun OperatorStatRow(stat: OperatorStats) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stat.operatorName, fontWeight = FontWeight.SemiBold)
            StatLine("Avg connectivity", "${stat.avgConnectivitySeconds} s")
            StatLine("Measurements", stat.measurementCount.toString())
        }
    }
}

@Composable
private fun NetworkTypeStatRow(stat: NetworkTypeStats) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stat.networkType, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            StatLine("Avg connectivity", "${stat.avgConnectivitySeconds} s")
            StatLine("Avg signal power", stat.avgSignalPowerDbm?.let { "$it dBm" } ?: "–")
            StatLine("Avg SNR/SINR", stat.avgSnrDb?.let { "$it dB" } ?: "–")
            StatLine("Measurements", stat.measurementCount.toString())
        }
    }
}

@Composable
private fun DeviceStatRow(stat: DeviceStats, onClick: () -> Unit = {}) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stat.model ?: stat.deviceId, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            if (stat.model != null) Text(stat.deviceId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            StatLine("Avg signal power", stat.avgSignalPowerDbm?.let { "$it dBm" } ?: "–")
            StatLine("Measurements", stat.measurementCount.toString())
            stat.lastSeen?.let { StatLine("Last seen", it.toString()) }
        }
    }
}

// ── Helpers ───────────────────────────────────────────────────────────────────

@Composable
private fun SectionHeader(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}
