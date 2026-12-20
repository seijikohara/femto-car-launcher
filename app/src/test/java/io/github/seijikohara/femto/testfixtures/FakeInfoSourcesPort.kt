package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.infopanel.KnownInfoSource
import io.github.seijikohara.femto.data.infopanel.SourceApproval
import io.github.seijikohara.femto.ui.settings.InfoSourcesPort
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** An in-memory [InfoSourcesPort]: [setApproval] moves the source's approval in [sources], as the real graph does. */
internal class FakeInfoSourcesPort(
    initial: List<KnownInfoSource> = emptyList(),
) : InfoSourcesPort {
    override val sources = MutableStateFlow(initial)

    override fun setApproval(
        packageName: String,
        approval: SourceApproval,
    ) = sources.update { list -> list.map { if (it.packageName == packageName) it.copy(approval = approval) else it } }
}

/** A source as Settings lists it, waiting for the driver by default. */
internal fun fakeKnownInfoSource(
    packageName: String = "com.example.vehicle",
    label: String = "Vehicle bridge",
    approval: SourceApproval = SourceApproval.PENDING,
): KnownInfoSource = KnownInfoSource(packageName = packageName, label = label, approval = approval)
