package com.ant.networkcellanalyzer.domain.model

import java.time.Instant

data class MeasurementRecord(
    val id: Long,
    val deviceId: String,
    val deviceModel: String?,
    val operatorName: String?,
    val networkType: String?,
    val signalPowerDbm: Double?,
    val snrDb: Double?,
    val frequencyBand: String?,
    val cellId: String?,
    val measuredAt: Instant,
    val receivedAt: Instant,
)

data class TimeseriesPoint(
    val timestamp: Instant,
    val signalPowerDbm: Double?,
    val snrDb: Double?,
    val networkType: String?,
)

data class DeviceTimeseries(
    val deviceId: String,
    val hours: Int,
    val points: List<TimeseriesPoint>,
)
