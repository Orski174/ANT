package com.ant.networkcellanalyzer.data.remote.api

import com.ant.networkcellanalyzer.data.remote.dto.CellDataRequest
import com.ant.networkcellanalyzer.data.remote.dto.CellDataResponse
import com.ant.networkcellanalyzer.data.remote.dto.StatsResponse
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * Retrofit service interface for the Network Cell Analyzer REST API.
 */
interface CellAnalyzerApiService {

    /**
     * Submit a single cell measurement to the server.
     * Corresponds to POST /cell-data/
     */
    @POST("cell-data/")
    suspend fun postCellData(@Body request: CellDataRequest): CellDataResponse

    /**
     * Fetch aggregated statistics, optionally filtered by date range.
     * Corresponds to GET /stats/
     */
    @GET("stats/")
    suspend fun getStats(
        @Query("from_date") fromDate: String? = null,
        @Query("to_date") toDate: String? = null,
    ): StatsResponse
}
