package com.ant.networkcellanalyzer.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OkHttp interceptor that rewrites the scheme, host, and port of every
 * outgoing request to match the URL stored in [ServerConfigManager].
 *
 * This allows the server base URL to be changed at runtime without
 * rebuilding Retrofit. Retrofit is initialised with a placeholder URL;
 * this interceptor overrides it on every request.
 */
@Singleton
class DynamicBaseUrlInterceptor @Inject constructor(
    private val serverConfig: ServerConfigManager,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val configuredBase = serverConfig.baseUrl.toHttpUrlOrNull()
            ?: return chain.proceed(original)

        val newUrl = original.url.newBuilder()
            .scheme(configuredBase.scheme)
            .host(configuredBase.host)
            .port(configuredBase.port)
            .build()

        return chain.proceed(original.newBuilder().url(newUrl).build())
    }
}
