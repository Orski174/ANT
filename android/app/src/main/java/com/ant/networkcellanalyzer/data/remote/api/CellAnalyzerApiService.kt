package com.ant.networkcellanalyzer.data.remote.api

import com.ant.networkcellanalyzer.data.remote.dto.CellDataRequest
import com.ant.networkcellanalyzer.data.remote.dto.CellDataResponse
import com.ant.networkcellanalyzer.data.remote.dto.RegisterRequest
import com.ant.networkcellanalyzer.data.remote.dto.StatsResponse
import com.ant.networkcellanalyzer.data.remote.dto.TokenResponse
import com.ant.networkcellanalyzer.data.remote.dto.MeasurementListResponseDto
import com.ant.networkcellanalyzer.data.remote.dto.TimeseriesResponseDto
import retrofit2.http.Body
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

interface CellAnalyzerApiService {

    @FormUrlEncoded
    @POST("auth/token")
    suspend fun login(
        @Field("username") username: String,
        @Field("password") password: String,
    ): TokenResponse

    @POST("auth/register")
    suspend fun register(@Body request: RegisterRequest): retrofit2.Response<Unit>

    @POST("cell-data/")
    suspend fun postCellData(@Body request: CellDataRequest): CellDataResponse

    @GET("stats/")
    suspend fun getStats(
        @Query("from_date") fromDate: String? = null,
        @Query("to_date") toDate: String? = null,
    ): StatsResponse

    @GET("cell-data/")
    suspend fun getMeasurements(
        @Query("limit") limit: Int = 200,
    ): MeasurementListResponseDto

    @GET("cell-data/timeseries")
    suspend fun getTimeseries(
        @Query("device_id") deviceId: String,
        @Query("hours") hours: Int = 24,
    ): TimeseriesResponseDto
}
