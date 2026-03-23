package com.ant.networkcellanalyzer.data.remote

import com.ant.networkcellanalyzer.data.remote.api.CellAnalyzerApiService
import com.ant.networkcellanalyzer.data.remote.dto.*
import com.ant.networkcellanalyzer.domain.model.*
import com.ant.networkcellanalyzer.domain.repository.CellDataRepository
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Production implementation of [CellDataRepository].
 * Delegates to [CellAnalyzerApiService] over Retrofit and maps DTOs to domain models.
 */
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
        }.map { /* discard response body */ }

    override suspend fun fetchStats(fromIso: String?, toIso: String?): Result<Stats> =
        runCatching {
            api.getStats(fromDate = fromIso, toDate = toIso).toDomain()
        }

    // ── DTO → Domain mappers ──────────────────────────────────────────────────

    private fun StatsResponse.toDomain() = Stats(
        fromDate = fromDate?.let { Instant.parse(it) },
        toDate = toDate?.let { Instant.parse(it) },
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
        lastSeen = lastSeen?.let { Instant.parse(it) },
    )
}

/**
 * Holds immutable device identity metadata injected at startup.
 */
data class DeviceIdentity(val deviceId: String, val model: String?)
