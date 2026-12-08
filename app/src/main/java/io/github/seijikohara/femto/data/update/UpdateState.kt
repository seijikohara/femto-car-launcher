package io.github.seijikohara.femto.data.update

import java.io.File
import java.time.Instant

/** Why the last update action failed, for the UI to phrase. */
internal enum class UpdateFailure {
    /** The feed or the download could not be reached. */
    NETWORK,

    /** The feed asked this client to wait (HTTP 403 / 429). */
    RATE_LIMITED,

    /**
     * The device could not store the update: a full disk or an unwritable
     * directory for the download, or too little space for the platform to
     * install it.
     */
    STORAGE,

    /** The downloaded file does not match the manifest's size or SHA-256. */
    VERIFY,

    /** The platform refused the APK as signed with a different key. */
    INSTALL_CONFLICT,

    /**
     * The device blocks the install: a policy, a verifier, or a system that
     * cannot show the install confirmation (its package installer disabled).
     */
    INSTALL_BLOCKED,

    /**
     * Android's developer verification needed a connection it did not have,
     * so the install did not go ahead; a retry online may pass.
     */
    DEVELOPER_VERIFICATION_OFFLINE,

    /**
     * Android's developer verification blocked the install: the developer
     * could not be verified, or the verifier failed for a reason it did not
     * name.
     */
    DEVELOPER_VERIFICATION_BLOCKED,

    /** Anything else, e.g. the platform could not take the file at all. */
    OTHER,
}

/** The updater's lifecycle, as the Settings section and the dock badge render it. */
internal sealed interface UpdateState {
    /** This build never checks: a local build, or a flavor without a feed. */
    data object Disabled : UpdateState

    /**
     * No result in this process yet. [lastAttemptAt] is the last recorded
     * check attempt — failed and uninformative ones included — or null if none.
     */
    data class Idle(
        val lastAttemptAt: Instant?,
    ) : UpdateState

    data object Checking : UpdateState

    data object UpToDate : UpdateState

    data class Available(
        val manifest: UpdateManifest,
    ) : UpdateState

    /** [fraction] runs 0..1 over the manifest's APK size. */
    data class Downloading(
        val manifest: UpdateManifest,
        val fraction: Float,
    ) : UpdateState

    /**
     * [file] matched the manifest's size and SHA-256 when it was downloaded.
     * The hash is checked again right before the hand-off, so only a matching
     * file is ever installed. [declined] says the user cancelled the last
     * install confirmation for it (or the platform abandoned its session):
     * Settings then offers to show the install dialog again, as it does for a
     * confirmation closed without an answer, so either way of closing the
     * dialog leaves the same one-tap way back.
     */
    data class Ready(
        val manifest: UpdateManifest,
        val file: File,
        val declined: Boolean = false,
    ) : UpdateState

    /**
     * Handed to the platform, which may be waiting for the user to confirm.
     * [sessionId] is the platform's install session once the file is staged
     * in one. [confirmation] is the platform's request for the user's
     * confirmation once it has arrived; [UpdateRepository.install] shows it
     * again, because a confirmation dismissed with Home sends no verdict, or
     * for the first time, when it arrived while the vehicle moved.
     */
    data class Installing(
        val manifest: UpdateManifest,
        val sessionId: Int? = null,
        val confirmation: InstallConfirmation? = null,
    ) : UpdateState

    /**
     * [manifest] is set when the failure concerns a known offer, which
     * [UpdateRepository.download] can retry; null means only a new check helps.
     * [staged] says the offer's verified download is still staged (an install
     * the platform refused keeps it), so a retry needs no transfer and
     * [UpdateRepository.discard] can delete it.
     */
    data class Failed(
        val reason: UpdateFailure,
        val manifest: UpdateManifest?,
        val staged: Boolean = false,
    ) : UpdateState
}

/**
 * Whether a check may start from this state ([UpdateRepository.checkNow]
 * ignores every other one). Internal so the Settings check row is tappable
 * exactly when a tap would do something.
 */
internal fun UpdateState.isResting(): Boolean =
    this is UpdateState.Idle ||
        this == UpdateState.UpToDate ||
        this is UpdateState.Available ||
        this is UpdateState.Failed

/**
 * The newer build this state names that is not installed yet: offered,
 * downloading, verified, handed to the installer, or failed while the offer is
 * still known; null otherwise. The dock's badge, the Updates entry's dot in
 * the Settings category list and the section's "Available version" row all
 * read this one rule, so they cannot disagree, and none blinks off between
 * steps.
 */
internal fun UpdateState.offeredManifestOrNull(): UpdateManifest? =
    when (this) {
        is UpdateState.Available -> manifest
        is UpdateState.Downloading -> manifest
        is UpdateState.Ready -> manifest
        is UpdateState.Installing -> manifest
        is UpdateState.Failed -> manifest
        UpdateState.Disabled, is UpdateState.Idle, UpdateState.Checking, UpdateState.UpToDate -> null
    }

/**
 * The build whose verified download is staged and waits for the user: one
 * ready to install, or one an install failure kept. Null otherwise, a
 * download under way and one in the installer's hands included. What
 * [UpdateRepository.discard] deletes, and when Settings offers to.
 */
internal fun UpdateState.discardableOrNull(): UpdateManifest? =
    when (this) {
        is UpdateState.Ready -> manifest
        is UpdateState.Failed -> manifest?.takeIf { staged }
        else -> null
    }

/**
 * The offered build waiting for the user's next step: available, verified, or
 * failed while still known. Null otherwise: a download under way, or an
 * install in the installer's hands, has a step of its own to finish first.
 * What [UpdateRepository.skip] skips, and when Settings offers to.
 */
internal fun UpdateState.skippableOrNull(): UpdateManifest? =
    when (this) {
        is UpdateState.Available -> manifest
        is UpdateState.Ready -> manifest
        is UpdateState.Failed -> manifest
        else -> null
    }

/**
 * Whether this state names a newer build that is not installed yet
 * ([offeredManifestOrNull]) and that the user has not skipped
 * ([UpdateSettings.skipped]): the dock's dot and the Updates entry's dot in the
 * Settings category list.
 */
internal fun UpdateState.offersUpdate(settings: UpdateSettings): Boolean =
    offeredManifestOrNull()?.let { !settings.skipped(it.versionCode) } == true
