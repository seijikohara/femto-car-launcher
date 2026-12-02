package io.github.seijikohara.femto.data.common

import android.app.Application
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The app's HTTP clients: the derived ones share the plain client's connection pool and dispatcher, and each keeps
 * the cache and redirect policy its callers rely on. The object lives as long as the JVM, so the cached client may
 * have been built with an earlier test's context; only what holds whatever context built it is checked.
 */
@RunWith(RobolectricTestRunner::class)
class HttpClientsTest {
    private val application: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `every derived client shares the plain client's connection pool and dispatcher`() {
        listOf(HttpClients.download, HttpClients.cached(application)).forEach { client ->
            assertSame(HttpClients.plain.connectionPool, client.connectionPool)
            assertSame(HttpClients.plain.dispatcher, client.dispatcher)
        }
    }

    @Test
    fun `the download client follows no redirect and has no cache`() {
        assertFalse(HttpClients.download.followRedirects)
        assertFalse(HttpClients.download.followSslRedirects)
        assertNull(HttpClients.download.cache)
    }

    @Test
    fun `the plain client follows redirects and has no cache`() {
        assertTrue(HttpClients.plain.followRedirects)
        assertTrue(HttpClients.plain.followSslRedirects)
        assertNull(HttpClients.plain.cache)
    }

    @Test
    fun `the cached client keeps 5 MiB in the http_cache directory and is built once`() {
        val cached = HttpClients.cached(application)

        assertEquals(5L * 1024 * 1024, cached.cache?.maxSize())
        assertEquals("http_cache", cached.cache?.directory?.name)
        assertSame(cached, HttpClients.cached(application))
    }

    @Test
    fun `another context of the same application gets the same client and cache`() {
        val cached = HttpClients.cached(application)
        val other = HttpClients.cached(ContextWrapper(application))

        assertSame(cached, other)
        assertSame(cached.cache, other.cache)
    }
}
