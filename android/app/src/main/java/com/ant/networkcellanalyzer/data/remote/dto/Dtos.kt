package com.ant.networkcellanalyzer.data.remote.dto

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** DTO sent to POST /cell-data */
@JsonClass(generateAdapter = true)
data class CellDataRequest(
    @Json(name = "device") val device: DeviceInfoDto,
    @Json(name = "operator_name") val operatorName: String?,
    @Json(name = "mcc_mnc") val mccMnc: String?,
    @Json(name = "network_type") val networkType: String?,
    @Json(name = "signal_power_dbm") val signalPowerDbm: Double?,
    @Json(name = "snr_db") val snrDb: Double?,
    @Json(name = "frequency_band") val frequencyBand: String?,
    @Json(name = "cell_id") val cellId: String?,
    @Json(name = "measured_at") val measuredAt: String,   // ISO-8601
)

@JsonClass(generateAdapter = true)
data class DeviceInfoDto(
    @Json(name = "device_id") val deviceId: String,
    @Json(name = "model") val model: String?,
)

/** DTO received from POST /cell-data */
@JsonClass(generateAdapter = true)
data class CellDataResponse(
    @Json(name = "id") val id: Long,
    @Json(name = "device_id") val deviceId: String,
    @Json(name = "network_type") val networkType: String?,
    @Json(name = "operator_name") val operatorName: String?,
    @Json(name = "signal_power_dbm") val signalPowerDbm: Double?,
    @Json(name = "snr_db") val snrDb: Double?,
    @Json(name = "measured_at") val measuredAt: String,
    @Json(name = "received_at") val receivedAt: String,
)

/** DTO received from GET /stats */
@JsonClass(generateAdapter = true)
data class StatsResponse(
    @Json(name = "from_date") val fromDate: String?,
    @Json(name = "to_date") val toDate: String?,
    @Json(name = "total_measurements") val totalMeasurements: Int,
    @Json(name = "connected_devices") val connectedDevices: Int,
    @Json(name = "per_operator") val perOperator: List<OperatorStatsDto>,
    @Json(name = "per_network_type") val perNetworkType: List<NetworkTypeStatsDto>,
    @Json(name = "per_device") val perDevice: List<DeviceStatsDto>,
)

@JsonClass(generateAdapter = true)
data class OperatorStatsDto(
    @Json(name = "operator_name") val operatorName: String,
    @Json(name = "avg_connectivity_seconds") val avgConnectivitySeconds: Double,
    @Json(name = "measurement_count") val measurementCount: Int,
)

@JsonClass(generateAdapter = true)
data class NetworkTypeStatsDto(
    @Json(name = "network_type") val networkType: String,
    @Json(name = "avg_connectivity_seconds") val avgConnectivitySeconds: Double,
    @Json(name = "avg_signal_power_dbm") val avgSignalPowerDbm: Double?,
    @Json(name = "avg_snr_db") val avgSnrDb: Double?,
    @Json(name = "measurement_count") val measurementCount: Int,
)

@JsonClass(generateAdapter = true)
data class DeviceStatsDto(
    @Json(name = "device_id") val deviceId: String,
    @Json(name = "model") val model: String?,
    @Json(name = "avg_signal_power_dbm") val avgSignalPowerDbm: Double?,
    @Json(name = "measurement_count") val measurementCount: Int,
    @Json(name = "last_seen") val lastSeen: String?,
)

@JsonClass(generateAdapter = true)
data class TokenResponse(
    @Json(name = "access_token") val accessToken: String,
    @Json(name = "token_type") val tokenType: String,
)

@JsonClass(generateAdapter = true)
data class RegisterRequest(
    @Json(name = "username") val username: String,
    @Json(name = "email") val email: String,
    @Json(name = "password") val password: String,
)

// ── Measurement list ──────────────────────────────────────────────────────────

@JsonClass(generateAdapter = true)
data class MeasurementListResponseDto(
    @Json(name = "total_items") val totalItems: Int,
    @Json(name = "items") val items: List<MeasurementItemDto>,
)

@JsonClass(generateAdapter = true)
data class MeasurementItemDto(
    @Json(name = "id") val id: Long,
    @Json(name = "device_id") val deviceId: String,
    @Json(name = "device_model") val deviceModel: String?,
    @Json(name = "operator_name") val operatorName: String?,
    @Json(name = "network_type") val networkType: String?,
    @Json(name = "signal_power_dbm") val signalPowerDbm: Double?,
    @Json(name = "snr_db") val snrDb: Double?,
    @Json(name = "frequency_band") val frequencyBand: String?,
    @Json(name = "cell_id") val cellId: String?,
    @Json(name = "measured_at") val measuredAt: String,
    @Json(name = "received_at") val receivedAt: String,
)

// ── Timeseries ────────────────────────────────────────────────────────────────

@JsonClass(generateAdapter = true)
data class TimeseriesResponseDto(
    @Json(name = "device_id") val deviceId: String,
    @Json(name = "hours") val hours: Int,
    @Json(name = "points") val points: List<TimeseriesPointDto>,
)

@JsonClass(generateAdapter = true)
data class TimeseriesPointDto(
    @Json(name = "timestamp") val timestamp: String,
    @Json(name = "signal_power_dbm") val signalPowerDbm: Double?,
    @Json(name = "snr_db") val snrDb: Double?,
    @Json(name = "network_type") val networkType: String?,
)
