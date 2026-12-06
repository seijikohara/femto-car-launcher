package io.github.seijikohara.femto.data.common

import kotlinx.serialization.json.Json

/**
 * The format of every JSON the app decodes into its own types, from a server or from its own files: a field it does
 * not know is skipped, never an error. A server's answer (a forecast, an update manifest of the same schema) may gain
 * fields this build does not know, and a file a later build wrote (a saved place, a route snapshot of the same
 * version) must still read after a downgrade. A format that differs derives from this one and names only its
 * difference.
 */
internal val LenientJson: Json = Json { ignoreUnknownKeys = true }
