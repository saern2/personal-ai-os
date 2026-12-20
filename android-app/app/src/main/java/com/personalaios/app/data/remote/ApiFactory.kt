package com.personalaios.app.data.remote

import com.personalaios.app.data.prefs.SecureSettings
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

class NotConfiguredException : IllegalStateException("n8n webhook URL is not set. Add it in Brain & Settings.")

/** Adds `Authorization: Bearer <token>`. The token is never logged. */
class AuthInterceptor(private val settings: SecureSettings) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = settings.token
        val request = chain.request().newBuilder()
            .header("Accept", "application/json")
            .apply { if (token.isNotBlank()) header("Authorization", "Bearer $token") }
            .build()
        return chain.proceed(request)
    }
}

/** Builds (and rebuilds when the base URL changes) the Retrofit client. No HTTP body logging by design. */
class ApiFactory(private val settings: SecureSettings) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(AuthInterceptor(settings))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    @Volatile private var cachedUrl: String? = null
    @Volatile private var cachedApi: OsApi? = null

    @Synchronized
    fun api(): OsApi {
        val url = normalize(settings.baseUrl) ?: throw NotConfiguredException()
        cachedApi?.let { if (cachedUrl == url) return it }
        val api = Retrofit.Builder()
            .baseUrl(url)
            .client(client)
            .addConverterFactory(OsJson.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(OsApi::class.java)
        cachedUrl = url
        cachedApi = api
        return api
    }

    companion object {
        /**
         * Accepts "https://n8n.example.com", ".../", or ".../webhook" and returns a Retrofit base URL
         * ending in "/". Only HTTPS is accepted. Returns null when unusable.
         */
        fun normalize(raw: String): String? {
            var u = raw.trim()
            if (u.isEmpty() || !u.startsWith("https://", ignoreCase = true)) return null
            u = u.trimEnd('/')
            for (suffix in listOf("/webhook/os", "/webhook")) {
                if (u.endsWith(suffix, ignoreCase = true)) u = u.dropLast(suffix.length)
            }
            u = u.trimEnd('/')
            if (u.length <= "https://".length) return null
            return "$u/"
        }
    }
}
