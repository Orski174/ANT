package com.ant.networkcellanalyzer.domain.model

import java.time.Instant

/**
 * Domain model for aggregated statistics returned by the server.
 */
data class Stats(
    val fromDate: Instant?,
    val toDate: Instant?,
    val totalMeasurements: Int,
    val connectedDevices: Int,
    val perOperator: List<OperatorStats>,
    val perNetworkType: List<NetworkTypeStats>,
    val perDevice: List<DeviceStats>,
)

data class OperatorStats(
    val operatorName: String,
    val avgConnectivitySeconds: Double,
    val measurementCount: Int,
)

data class NetworkTypeStats(
    val networkType: String,
    val avgConnectivitySeconds: Double,
    val avgSignalPowerDbm: Double?,
    val avgSnrDb: Double?,
    val measurementCount: Int,
)

data class DeviceStats(
    val deviceId: String,
    val model: String?,
    val avgSignalPowerDbm: Double?,
    val measurementCount: Int,
    val lastSeen: Instant?,
)
