@file:OptIn(ExperimentalCoroutinesApi::class) // runCurrent below.

package io.github.seijikohara.femto.data.common

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The receiver contract every broadcast-backed flow relies on: the first
 * reading comes from the registration's sticky result, later broadcasts are
 * read as they arrive, null readings are dropped, the receiver is registered
 * not exported, and it is gone once the collector stops.
 */
@RunWith(RobolectricTestRunner::class)
class BroadcastsTest {
    private val application: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `the first reading is the read of the sticky intent the registration returns`() =
        runTest {
            val context = StickyContext(application, sticky = ping(value = 1))

            context.broadcastFlow(IntentFilter(ACTION), ::valueOrNull).test {
                assertEquals(1, awaitItem())
                assertEquals(ContextCompat.RECEIVER_NOT_EXPORTED, context.flags and ContextCompat.RECEIVER_NOT_EXPORTED)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a later broadcast is read when it arrives and a null reading is dropped`() =
        runTest {
            application.broadcastFlow(IntentFilter(ACTION), ::valueOrNull).test {
                // Nothing is sticky, so the first read is null and nothing is emitted.
                runCurrent()
                expectNoEvents()

                application.sendBroadcast(ping(value = 2))
                // Delivery is posted to the paused main looper; idle() runs it.
                shadowOf(Looper.getMainLooper()).idle()

                assertEquals(2, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the receiver is unregistered once the collector stops`() =
        runTest {
            application.broadcastFlow(IntentFilter(ACTION), ::valueOrNull).test {
                runCurrent()
                assertTrue(receiverRegistered())
                cancelAndIgnoreRemainingEvents()
            }
            runCurrent()

            assertFalse(receiverRegistered())
        }

    private fun receiverRegistered(): Boolean =
        shadowOf(application).registeredReceivers.any { it.intentFilter.matchAction(ACTION) }

    private fun valueOrNull(intent: Intent?): Int? = intent?.getIntExtra(EXTRA_VALUE, -1)

    private fun ping(value: Int): Intent = Intent(ACTION).putExtra(EXTRA_VALUE, value)

    // Returns [sticky] from a registration that finds no sticky broadcast, the way
    // the platform returns the last sticky one (Robolectric's only way to seed a
    // sticky broadcast is the deprecated Context.sendStickyBroadcast), and records
    // the flags the receiver was registered with.
    private class StickyContext(
        base: Context,
        private val sticky: Intent,
    ) : ContextWrapper(base) {
        var flags = 0
            private set

        override fun registerReceiver(
            receiver: BroadcastReceiver?,
            filter: IntentFilter,
            broadcastPermission: String?,
            scheduler: Handler?,
            flags: Int,
        ): Intent? {
            this.flags = flags
            return super.registerReceiver(receiver, filter, broadcastPermission, scheduler, flags) ?: sticky
        }
    }

    private companion object {
        const val ACTION = "io.github.seijikohara.femto.test.PING"
        const val EXTRA_VALUE = "value"
    }
}
