package io.github.seijikohara.femto.data.common

import android.content.Context
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File

private const val HTTP_CACHE_DIR = "http_cache"

// A forecast response is ~50 KB and Nominatim answers are tiny, so 5 MiB holds days of both with headroom.
private const val HTTP_CACHE_BYTES = 5L * 1024 * 1024

/**
 * The app's HTTP clients: one base client with OkHttp's defaults, and the variants derived from it with
 * `newBuilder()`, so every feature shares one connection pool and one dispatcher instead of building its own. Each
 * client is built on its first use, never when this object loads: the first caller pays what it paid for its own
 * client before.
 */
internal object HttpClients {
    private val base: OkHttpClient by lazy { OkHttpClient() }

    // Written once under this object's monitor; volatile so a read outside the lock sees a fully built client.
    @Volatile
    private var cachedClient: OkHttpClient? = null

    /** OkHttp's defaults: no cache, and redirects are followed. */
    val plain: OkHttpClient get() = base

    /** For large files on one pinned host: no cache, no redirects. */
    val download: OkHttpClient by lazy {
        base
            .newBuilder()
            .cache(null)
            // A redirect could lead off the one host every request is pinned to; it is a failure instead.
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /**
     * The client with the 5 MiB disk cache in the app's `http_cache` directory. The cache is created once per process,
     * whatever [context] is passed: OkHttp treats two caches on one directory as an error.
     */
    fun cached(context: Context): OkHttpClient =
        cachedClient ?: synchronized(this) {
            cachedClient ?: base
                .newBuilder()
                .cache(Cache(File(context.applicationContext.cacheDir, HTTP_CACHE_DIR), HTTP_CACHE_BYTES))
                .build()
                .also { cachedClient = it }
        }
}
