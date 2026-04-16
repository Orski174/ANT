package com.ant.networkcellanalyzer.domain.repository

import com.ant.networkcellanalyzer.domain.model.CellMeasurement
import com.ant.networkcellanalyzer.domain.model.DeviceTimeseries
import com.ant.networkcellanalyzer.domain.model.MeasurementRecord
import com.ant.networkcellanalyzer.domain.model.Stats

interface CellDataRepository {

    suspend fun submitMeasurement(measurement: CellMeasurement): Result<Unit>

    suspend fun fetchStats(fromIso: String? = null, toIso: String? = null): Result<Stats>

    suspend fun fetchMeasurements(limit: Int = 200): Result<List<MeasurementRecord>>

    suspend fun fetchTimeseries(deviceId: String, hours: Int = 24): Result<DeviceTimeseries>
}
