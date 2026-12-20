package io.github.seijikohara.femto.data.infopanel

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.seijikohara.femto.data.common.catchIoAsDefaults
import io.github.seijikohara.femto.data.common.editOrLog
import io.github.seijikohara.femto.data.common.resetOnCorruption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The driver's decisions about which apps may fill the info panel, by package name. */
internal data class InfoSourceDecisions(
    val approved: Set<String> = emptySet(),
    val denied: Set<String> = emptySet(),
) {
    /**
     * A denial always wins. An app preinstalled on the device's system image is trusted without asking (it came with
     * the head unit, like its other system apps), but the driver can still deny it.
     */
    fun approvalOf(
        packageName: String,
        preinstalled: Boolean,
    ): SourceApproval =
        when {
            packageName in denied -> SourceApproval.DENIED
            packageName in approved || preinstalled -> SourceApproval.APPROVED
            else -> SourceApproval.PENDING
        }

    fun with(
        packageName: String,
        approval: SourceApproval,
    ): InfoSourceDecisions =
        InfoSourceDecisions(
            approved = if (approval == SourceApproval.APPROVED) approved + packageName else approved - packageName,
            denied = if (approval == SourceApproval.DENIED) denied + packageName else denied - packageName,
        )
}

internal interface InfoSourceApprovalStore {
    val decisions: Flow<InfoSourceDecisions>

    /** Records the driver's choice; [SourceApproval.PENDING] forgets it, so the app asks again on its next publish. */
    suspend fun set(
        packageName: String,
        approval: SourceApproval,
    )
}

private val Context.infoPanelDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "info_panel_sources",
    corruptionHandler = resetOnCorruption(TAG),
)

private const val TAG = "InfoSourceApprovals"
private val APPROVED = stringSetPreferencesKey("approved")
private val DENIED = stringSetPreferencesKey("denied")

internal class InfoSourceApprovals(
    context: Context,
) : InfoSourceApprovalStore {
    private val store = context.infoPanelDataStore

    override val decisions: Flow<InfoSourceDecisions> =
        store.data.catchIoAsDefaults(TAG).map { prefs ->
            InfoSourceDecisions(approved = prefs[APPROVED].orEmpty(), denied = prefs[DENIED].orEmpty())
        }

    override suspend fun set(
        packageName: String,
        approval: SourceApproval,
    ) = store.editOrLog(TAG) { prefs ->
        InfoSourceDecisions(prefs[APPROVED].orEmpty(), prefs[DENIED].orEmpty()).with(packageName, approval).let {
            prefs[APPROVED] = it.approved
            prefs[DENIED] = it.denied
        }
    }
}
