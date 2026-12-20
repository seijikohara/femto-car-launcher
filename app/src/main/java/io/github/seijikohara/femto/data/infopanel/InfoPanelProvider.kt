package io.github.seijikohara.femto.data.infopanel

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle

/**
 * The info panel's entry point for other apps: `ContentResolver.call(Uri.parse("content://<authority>"), method,
 * null, extras)` with the methods of [InfoPanelContract]. Only `call` is served; there are no tables.
 *
 * The provider is exported without a permission on purpose. The caller's identity is [getCallingPackage], which the
 * platform derives from the binder call's uid and the caller cannot forge, and the driver's approval of that package
 * is the authorization; a permission the launcher defines would add nothing but an install-order trap (an app
 * installed before the launcher never receives a normal permission the launcher declares later).
 */
internal class InfoPanelProvider : ContentProvider() {
    private val graph: InfoPanelGraph by lazy { InfoPanelGraph.get(checkNotNull(context)) }

    override fun onCreate(): Boolean = true

    override fun call(
        method: String,
        arg: String?,
        extras: Bundle?,
    ): Bundle {
        val caller = callingPackage ?: return result(PublishResult.Invalid("no calling package"))
        val channel = extras?.getString(InfoPanelContract.EXTRA_CHANNEL) ?: SourceId.DEFAULT_CHANNEL
        return when (method) {
            InfoPanelContract.METHOD_PUBLISH -> {
                extras
                    ?.getString(InfoPanelContract.EXTRA_PAYLOAD)
                    ?.let { graph.store.publish(caller, it) }
                    ?: PublishResult.Invalid("missing ${InfoPanelContract.EXTRA_PAYLOAD}")
            }

            InfoPanelContract.METHOD_REMOVE -> {
                graph.store.remove(
                    caller,
                    channel,
                    extras?.getStringArray(InfoPanelContract.EXTRA_KEYS).orEmpty().toSet(),
                )
            }

            InfoPanelContract.METHOD_CLEAR -> {
                graph.store.clear(caller, extras?.getString(InfoPanelContract.EXTRA_CHANNEL))
            }

            InfoPanelContract.METHOD_INFO -> {
                null
            }

            else -> {
                PublishResult.Invalid("unknown method $method")
            }
        }.let { outcome ->
            (outcome?.let(::result) ?: Bundle()).apply {
                putInt(InfoPanelContract.RESULT_API_VERSION, INFO_PAYLOAD_VERSION)
                putString(InfoPanelContract.RESULT_APPROVAL, graph.approvalOf(caller).name.lowercase())
                if (outcome == null) putString(InfoPanelContract.RESULT_STATUS, STATUS_OK)
            }
        }
    }

    private fun result(outcome: PublishResult): Bundle =
        Bundle().apply {
            when (outcome) {
                PublishResult.Ok -> {
                    putString(InfoPanelContract.RESULT_STATUS, STATUS_OK)
                }

                PublishResult.PendingApproval -> {
                    putString(InfoPanelContract.RESULT_STATUS, "pending_approval")
                }

                PublishResult.Denied -> {
                    putString(InfoPanelContract.RESULT_STATUS, "denied")
                }

                PublishResult.TooManySources -> {
                    putString(InfoPanelContract.RESULT_STATUS, "too_many_sources")
                }

                is PublishResult.RateLimited -> {
                    putString(InfoPanelContract.RESULT_STATUS, "rate_limited")
                    putLong(InfoPanelContract.RESULT_RETRY_AFTER_MS, outcome.retryAfterMs)
                }

                is PublishResult.Invalid -> {
                    putString(InfoPanelContract.RESULT_STATUS, "invalid")
                    putString(InfoPanelContract.RESULT_ERROR, outcome.message)
                }
            }
        }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}

private const val STATUS_OK = "ok"
