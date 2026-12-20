package io.github.seijikohara.femto.data.infopanel

import io.github.seijikohara.femto.testfixtures.FakeInfoClocks
import io.github.seijikohara.femto.testfixtures.infoPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InfoPanelSnapshotTest {
    private val time = FakeInfoClocks()
    private val approvals = mutableMapOf<String, SourceApproval>()
    private val approvalOf = { pkg: String -> approvals[pkg] ?: SourceApproval.APPROVED }
    private val store = InfoPanelStore(time.clocks, approvalOf)

    private fun snapshots() =
        infoPanelSnapshots(
            sources = store.sources,
            decisions = MutableStateFlow(InfoSourceDecisions()),
            approvalOf = approvalOf,
            labelOf = { "label:$it" },
            elapsedRealtimeMs = { time.elapsedMs },
        )

    @Test
    fun validity_moves_fresh_stale_expired() {
        val validity = Validity(sampledAtMs = 0, ttlMs = 1_000)
        assertEquals(Freshness.FRESH, validity.freshness(1_000))
        assertEquals(Freshness.STALE, validity.freshness(1_001))
        assertEquals(Freshness.EXPIRED, validity.freshness(1_000L * EXPIRY_TTL_MULTIPLE + 1))
    }

    @Test
    fun next_change_is_ttl_then_expiry_then_none() {
        val validity = Validity(sampledAtMs = 0, ttlMs = 1_000)
        assertEquals(1_000L, validity.nextChangeAtMs(500))
        assertEquals(1_000L * EXPIRY_TTL_MULTIPLE, validity.nextChangeAtMs(1_500))
        assertEquals(null, validity.nextChangeAtMs(1_000L * EXPIRY_TTL_MULTIPLE + 1))
    }

    @Test
    fun hides_pending_sources() =
        runTest {
            approvals["pending.app"] = SourceApproval.PENDING
            store.publish("pending.app", infoPayload("a" to "1"))
            store.publish("shown.app", infoPayload("a" to "1"))
            assertEquals(listOf("shown.app"), snapshots().first().sources.map { it.id.packageName })
        }

    @Test
    fun counts_apps_waiting_for_approval_once_per_app() =
        runTest {
            approvals["pending.app"] = SourceApproval.PENDING
            store.publish("pending.app", infoPayload("a" to "1"))
            store.publish("pending.app", infoPayload("b" to "2", channel = "second"))
            store.publish("shown.app", infoPayload("a" to "1"))
            assertEquals(1, snapshots().first().pendingApps)
        }

    @Test
    fun falls_back_to_app_label_without_title() =
        runTest {
            store.publish("shown.app", infoPayload("a" to "1"))
            assertEquals(
                "label:shown.app",
                snapshots()
                    .first()
                    .sources
                    .single()
                    .title,
            )
        }

    @Test
    fun orders_urgent_source_first() =
        runTest {
            store.publish("a.calm", infoPayload("a" to "1"))
            store.publish(
                "b.alarm",
                """{"v":1,"entries":[{"key":"k","label":"K","value":"1","severity":"critical"}]}""",
            )
            assertEquals(listOf("b.alarm", "a.calm"), snapshots().first().sources.map { it.id.packageName })
        }

    @Test
    fun stale_value_does_not_raise_severity() {
        store.publish(
            "b.alarm",
            """{"v":1,"ttl_ms":1000,"entries":[{"key":"k","label":"K","value":"1","severity":"critical"}]}""",
        )
        time.advance(1_001)
        val source = store.sources.value.values
            .single()
        val shown = ShownSource(source.id, "t", source.entries, source.lines, source.openings)
        assertEquals(InfoSeverity.INFO, shown.topSeverity(time.elapsedMs))
    }

    @Test
    fun drops_expired_values() =
        runTest {
            store.publish("shown.app", infoPayload("a" to "1", ttlMs = 1_000))
            time.advance(1_000L * EXPIRY_TTL_MULTIPLE + 1)
            assertTrue(snapshots().first().isEmpty)
        }
}
