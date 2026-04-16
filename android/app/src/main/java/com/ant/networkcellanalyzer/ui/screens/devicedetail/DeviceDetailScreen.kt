package com.ant.networkcellanalyzer.ui.screens.devicedetail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ant.networkcellanalyzer.domain.model.DeviceTimeseries
import com.ant.networkcellanalyzer.domain.model.TimeseriesPoint

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceDetailScreen(
    onBack: () -> Unit,
    viewModel: DeviceDetailViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(uiState.deviceId, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Time-window selector
            HoursSelector(
                selected = uiState.selectedHours,
                onSelect = { viewModel.load(it) },
            )

            when {
                uiState.isLoading -> Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                uiState.error != null -> Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Text(uiState.error!!, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                }
                uiState.timeseries != null -> {
                    SignalChartCard(uiState.timeseries!!)
                    TimeseriesStats(uiState.timeseries!!)
                }
            }
        }
    }
}

// ── Hours selector ────────────────────────────────────────────────────────────

@Composable
private fun HoursSelector(selected: Int, onSelect: (Int) -> Unit) {
    val options = listOf(1 to "1 h", 6 to "6 h", 24 to "24 h", 48 to "48 h", 168 to "1 wk")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (hours, label) ->
            FilterChip(
                selected = selected == hours,
                onClick = { onSelect(hours) },
                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
            )
        }
    }
}

// ── Signal chart card ─────────────────────────────────────────────────────────

@Composable
private fun SignalChartCard(ts: DeviceTimeseries) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Signal Power (dBm)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (ts.points.isEmpty()) {
                Text("No data in this window.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val lineColor = MaterialTheme.colorScheme.primary
                val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                val fillColor = lineColor.copy(alpha = 0.12f)

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                ) {
                    drawSignalChart(ts.points, lineColor, gridColor, fillColor)
                }

                // Min / max / avg legend
                val values = ts.points.mapNotNull { it.signalPowerDbm }
                if (values.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        LegendStat("Min", "${"%.1f".format(values.min())} dBm")
                        LegendStat("Avg", "${"%.1f".format(values.average())} dBm")
                        LegendStat("Max", "${"%.1f".format(values.max())} dBm")
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawSignalChart(
    points: List<TimeseriesPoint>,
    lineColor: Color,
    gridColor: Color,
    fillColor: Color,
) {
    val validPoints = points.filter { it.signalPowerDbm != null }
    if (validPoints.size < 2) return

    val values = validPoints.map { it.signalPowerDbm!! }
    val minVal = values.min()
    val maxVal = values.max()
    val range = (maxVal - minVal).coerceAtLeast(10.0)

    val w = size.width
    val h = size.height
    val padV = 12f

    fun xOf(i: Int) = i.toFloat() / (validPoints.size - 1) * w
    fun yOf(v: Double) = h - padV - ((v - minVal) / range * (h - 2 * padV)).toFloat()

    // Horizontal grid lines (3 lines)
    for (t in listOf(0f, 0.5f, 1f)) {
        val y = padV + t * (h - 2 * padV)
        drawLine(color = gridColor, start = Offset(0f, y), end = Offset(w, y), strokeWidth = 1f)
    }

    // Fill area under line
    val fillPath = Path().apply {
        moveTo(xOf(0), yOf(values[0]))
        validPoints.forEachIndexed { i, pt ->
            if (i > 0) lineTo(xOf(i), yOf(pt.signalPowerDbm!!))
        }
        lineTo(xOf(validPoints.size - 1), h)
        lineTo(xOf(0), h)
        close()
    }
    drawPath(fillPath, color = fillColor)

    // Line
    val linePath = Path().apply {
        moveTo(xOf(0), yOf(values[0]))
        validPoints.forEachIndexed { i, pt ->
            if (i > 0) lineTo(xOf(i), yOf(pt.signalPowerDbm!!))
        }
    }
    drawPath(linePath, color = lineColor, style = Stroke(width = 2.5f))
}

// ── Summary stats below chart ─────────────────────────────────────────────────

@Composable
private fun TimeseriesStats(ts: DeviceTimeseries) {
    val points = ts.points
    if (points.isEmpty()) return

    // Count by network type
    val byType = points.groupBy { it.networkType ?: "Unknown" }
        .mapValues { (_, pts) -> pts.size }
        .entries.sortedByDescending { it.value }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Network Type Distribution", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            byType.forEach { (type, count) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(type, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "$count readings (${"%.0f".format(count * 100f / points.size)}%)",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
