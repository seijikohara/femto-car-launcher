package io.github.seijikohara.femto.data.infopanel

import io.github.seijikohara.femto.testfixtures.FakeInfoClocks
import io.github.seijikohara.femto.testfixtures.infoPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InfoPanelStoreTest {
    private val time = FakeInfoClocks()
    private val approvals = mutableMapOf<String, SourceApproval>()
    private val store = InfoPanelStore(time.clocks) { approvals[it] ?: SourceApproval.APPROVED }

    private fun values(
        pkg: String = APP,
        channel: String = SourceId.DEFAULT_CHANNEL,
    ) = store.sources.value[SourceId(pkg, channel)]
        ?.entries
        ?.associate { it.key to it.value }

    @Test
    fun publish_replaces_state_by_default() {
        store.publish(APP, infoPayload("a" to "1", "b" to "2"))
        store.publish(APP, infoPayload("b" to "3"))
        assertEquals(mapOf("b" to "3"), values())
    }

    @Test
    fun publish_merges_by_key_without_replace() {
        store.publish(APP, infoPayload("a" to "1", "b" to "2"))
        store.publish(APP, infoPayload("b" to "3", replace = false))
        assertEquals(mapOf("a" to "1", "b" to "3"), values())
    }

    @Test
    fun channels_are_separate_sources() {
        store.publish(APP, infoPayload("a" to "1", channel = "engine"))
        store.publish(APP, infoPayload("b" to "2", channel = "body"))
        assertEquals(mapOf("a" to "1"), values(channel = "engine"))
        assertEquals(mapOf("b" to "2"), values(channel = "body"))
    }

    @Test
    fun pending_app_is_kept_but_reported_pending() {
        approvals[APP] = SourceApproval.PENDING
        assertEquals(PublishResult.PendingApproval, store.publish(APP, infoPayload("a" to "1")))
        assertEquals(mapOf("a" to "1"), values())
    }

    @Test
    fun denied_app_keeps_nothing() {
        approvals[APP] = SourceApproval.DENIED
        assertEquals(PublishResult.Denied, store.publish(APP, infoPayload("a" to "1")))
        assertNull(values())
    }

    @Test
    fun invalid_payload_reports_message_and_keeps_old_state() {
        store.publish(APP, infoPayload("a" to "1"))
        val result = store.publish(APP, "{")
        assertTrue(result is PublishResult.Invalid)
        assertEquals(mapOf("a" to "1"), values())
    }

    @Test
    fun burst_then_rate_limited() {
        repeat(
            InfoLimits.PUBLISH_BURST,
        ) { assertEquals(PublishResult.Ok, store.publish(APP, infoPayload("a" to "$it"))) }
        val limited = store.publish(APP, infoPayload("a" to "x"))
        assertTrue(limited is PublishResult.RateLimited)
        assertEquals(mapOf("a" to "${InfoLimits.PUBLISH_BURST - 1}"), values())
    }

    @Test
    fun rate_budget_refills_over_time() {
        repeat(InfoLimits.PUBLISH_BURST) { store.publish(APP, infoPayload("a" to "$it")) }
        time.advance(1_000L / InfoLimits.PUBLISH_RATE_PER_SECOND)
        assertEquals(PublishResult.Ok, store.publish(APP, infoPayload("a" to "x")))
    }

    @Test
    fun rate_budget_is_per_app() {
        repeat(InfoLimits.PUBLISH_BURST) { store.publish(APP, infoPayload("a" to "$it")) }
        assertEquals(PublishResult.Ok, store.publish(OTHER, infoPayload("a" to "1")))
    }

    @Test
    fun refuses_channel_over_per_app_limit() {
        repeat(InfoLimits.MAX_CHANNELS_PER_APP) { store.publish(APP, infoPayload("a" to "1", channel = "c$it")) }
        assertEquals(PublishResult.TooManySources, store.publish(APP, infoPayload("a" to "1", channel = "extra")))
    }

    @Test
    fun remove_drops_named_keys() {
        store.publish(APP, infoPayload("a" to "1", "b" to "2"))
        store.remove(APP, SourceId.DEFAULT_CHANNEL, setOf("a"))
        assertEquals(mapOf("b" to "2"), values())
    }

    @Test
    fun clear_without_channel_drops_every_channel() {
        store.publish(APP, infoPayload("a" to "1", channel = "x"))
        store.publish(APP, infoPayload("a" to "1", channel = "y"))
        store.publish(OTHER, infoPayload("a" to "1"))
        store.clear(APP, channel = null)
        assertEquals(setOf(SourceId(OTHER)), store.sources.value.keys)
    }

    @Test
    fun merge_drops_expired_values_of_the_base() {
        store.publish(APP, infoPayload("a" to "1", ttlMs = 1_000))
        time.advance(1_000L * EXPIRY_TTL_MULTIPLE + 1)
        store.publish(APP, infoPayload("b" to "2", replace = false))
        assertEquals(mapOf("b" to "2"), values())
    }

    private companion object {
        const val APP = "com.example.obd"
        const val OTHER = "com.example.charger"
    }
}
