package com.ant.networkcellanalyzer.di

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.ant.networkcellanalyzer.BuildConfig
import com.ant.networkcellanalyzer.data.auth.AuthInterceptor
import com.ant.networkcellanalyzer.data.remote.CellDataRepositoryImpl
import com.ant.networkcellanalyzer.data.remote.DynamicBaseUrlInterceptor
import com.ant.networkcellanalyzer.data.remote.DeviceIdentity
import com.ant.networkcellanalyzer.data.remote.api.CellAnalyzerApiService
import com.ant.networkcellanalyzer.domain.repository.CellDataRepository
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideMoshi(): Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    @Provides
    @Singleton
    fun provideOkHttpClient(
        authInterceptor: AuthInterceptor,
        dynamicBaseUrlInterceptor: DynamicBaseUrlInterceptor,
    ): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG)
                HttpLoggingInterceptor.Level.BODY
            else
                HttpLoggingInterceptor.Level.NONE
        }
        return OkHttpClient.Builder()
            .addInterceptor(dynamicBaseUrlInterceptor) // rewrites base URL before auth header is added
            .addInterceptor(authInterceptor)
            .addInterceptor(logging)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient, moshi: Moshi): Retrofit =
        Retrofit.Builder()
            .baseUrl("http://localhost/") // placeholder — DynamicBaseUrlInterceptor rewrites per request
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()

    @Provides
    @Singleton
    fun provideApiService(retrofit: Retrofit): CellAnalyzerApiService =
        retrofit.create(CellAnalyzerApiService::class.java)

    @SuppressLint("HardwareIds")
    @Provides
    @Singleton
    fun provideDeviceIdentity(@ApplicationContext context: Context): DeviceIdentity =
        DeviceIdentity(
            deviceId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown",
            model = "${Build.MANUFACTURER} ${Build.MODEL}",
        )

    @Provides
    @Singleton
    fun provideCellDataRepository(impl: CellDataRepositoryImpl): CellDataRepository = impl
}
