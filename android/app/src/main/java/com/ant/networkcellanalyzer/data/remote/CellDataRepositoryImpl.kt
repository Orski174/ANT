package com.ant.networkcellanalyzer.data.remote

import com.ant.networkcellanalyzer.data.remote.api.CellAnalyzerApiService
import com.ant.networkcellanalyzer.data.remote.dto.*
import com.ant.networkcellanalyzer.domain.model.*
import com.ant.networkcellanalyzer.domain.repository.CellDataRepository
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CellDataRepositoryImpl @Inject constructor(
    private val api: CellAnalyzerApiService,
    private val deviceInfo: DeviceIdentity,
) : CellDataRepository {

    override suspend fun submitMeasurement(measurement: CellMeasurement): Result<Unit> =
        runCatching {
            api.postCellData(
                CellDataRequest(
                    device = DeviceInfoDto(
                        deviceId = deviceInfo.deviceId,
                        model = deviceInfo.model,
                    ),
                    operatorName = measurement.operatorName,
                    mccMnc = measurement.mccMnc,
                    networkType = measurement.networkType,
                    signalPowerDbm = measurement.signalPowerDbm,
                    snrDb = measurement.snrDb,
                    frequencyBand = measurement.frequencyBand,
                    cellId = measurement.cellId,
                    measuredAt = measurement.measuredAt.toString(),
                )
            )
        }.map { }

    override suspend fun fetchStats(fromIso: String?, toIso: String?): Result<Stats> =
        runCatching {
            api.getStats(fromDate = fromIso, toDate = toIso).toDomain()
        }

    override suspend fun fetchMeasurements(limit: Int): Result<List<MeasurementRecord>> =
        runCatching {
            api.getMeasurements(limit = limit).items.map { it.toDomain() }
        }

    override suspend fun fetchTimeseries(deviceId: String, hours: Int): Result<DeviceTimeseries> =
        runCatching {
            api.getTimeseries(deviceId = deviceId, hours = hours).toDomain()
        }

    // ── DTO → Domain mappers ──────────────────────────────────────────────────

    private fun StatsResponse.toDomain() = Stats(
        fromDate = fromDate?.toInstant(),
        toDate = toDate?.toInstant(),
        totalMeasurements = totalMeasurements,
        connectedDevices = connectedDevices,
        perOperator = perOperator.map { it.toDomain() },
        perNetworkType = perNetworkType.map { it.toDomain() },
        perDevice = perDevice.map { it.toDomain() },
    )

    private fun OperatorStatsDto.toDomain() = OperatorStats(
        operatorName = operatorName,
        avgConnectivitySeconds = avgConnectivitySeconds,
        measurementCount = measurementCount,
    )

    private fun NetworkTypeStatsDto.toDomain() = NetworkTypeStats(
        networkType = networkType,
        avgConnectivitySeconds = avgConnectivitySeconds,
        avgSignalPowerDbm = avgSignalPowerDbm,
        avgSnrDb = avgSnrDb,
        measurementCount = measurementCount,
    )

    private fun DeviceStatsDto.toDomain() = DeviceStats(
        deviceId = deviceId,
        model = model,
        avgSignalPowerDbm = avgSignalPowerDbm,
        measurementCount = measurementCount,
        lastSeen = lastSeen?.toInstant(),
    )

    private fun MeasurementItemDto.toDomain() = MeasurementRecord(
        id = id,
        deviceId = deviceId,
        deviceModel = deviceModel,
        operatorName = operatorName,
        networkType = networkType,
        signalPowerDbm = signalPowerDbm,
        snrDb = snrDb,
        frequencyBand = frequencyBand,
        cellId = cellId,
        measuredAt = measuredAt.toInstant(),
        receivedAt = receivedAt.toInstant(),
    )

    private fun TimeseriesResponseDto.toDomain() = DeviceTimeseries(
        deviceId = deviceId,
        hours = hours,
        points = points.map { it.toDomain() },
    )

    private fun TimeseriesPointDto.toDomain() = TimeseriesPoint(
        timestamp = timestamp.toInstant(),
        signalPowerDbm = signalPowerDbm,
        snrDb = snrDb,
        networkType = networkType,
    )
}

data class DeviceIdentity(val deviceId: String, val model: String?)

/**
 * Parses an ISO-8601 datetime string into an [Instant].
 * Handles strings with or without a timezone suffix (e.g. "Z" or "+00:00").
 * Strings without timezone info are treated as UTC.
 */
private fun String.toInstant(): Instant {
    return try {
        Instant.parse(this)
    } catch (_: DateTimeParseException) {
        LocalDateTime.parse(this, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            .toInstant(ZoneOffset.UTC)
    }
}
