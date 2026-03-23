package com.ant.networkcellanalyzer.domain.repository

import com.ant.networkcellanalyzer.domain.model.CellMeasurement
import com.ant.networkcellanalyzer.domain.model.Stats

/**
 * Repository contract for cell data operations.
 * Abstracts the data layer (remote API) from the domain/UI.
 */
interface CellDataRepository {

    /**
     * Send a single measurement to the backend server.
     * @return true on success, false on failure.
     */
    suspend fun submitMeasurement(measurement: CellMeasurement): Result<Unit>

    /**
     * Fetch aggregated statistics, optionally filtered by a date range.
     * @param fromIso ISO-8601 start datetime string, or null for no lower bound.
     * @param toIso   ISO-8601 end datetime string, or null for no upper bound.
     */
    suspend fun fetchStats(fromIso: String? = null, toIso: String? = null): Result<Stats>
}
