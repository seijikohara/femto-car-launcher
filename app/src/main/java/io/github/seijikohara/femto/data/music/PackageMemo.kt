package io.github.seijikohara.femto.data.music

/**
 * Remembers one value per package, a failed resolution (null) included: the session flow asks again on every playback
 * tick, and an app whose value cannot be resolved must not cost a PackageManager lookup each time.
 *
 * Two things drop the remembered values, after which each package resolves again on its next read: [forget], which the
 * owner calls when a package is added, updated or removed (an update can make a failed icon decodable or give an app
 * its name), and a change of [validity], which the memo checks on every read (the label memo passes the device locale
 * list, as an app's name follows the device language). A memo whose values hold under any condition keeps the default.
 *
 * Access is synchronized because the callers resolve on more than one thread (a collector restart can land on a
 * different pool thread mid-resolution, and the package-change signal arrives on Main). A plain map under a monitor is
 * used instead of ConcurrentHashMap because a failure is stored as null, which ConcurrentHashMap forbids. The monitor
 * spans [resolve], so two concurrent first lookups of the same package resolve once.
 */
internal class PackageMemo<T : Any>(
    private val validity: () -> Any? = { null },
    private val resolve: (packageName: String) -> T?,
) {
    private val values = mutableMapOf<String, T?>()

    // The validity the values were resolved under. Guarded by the monitor on values.
    private var filledUnder: Any? = null

    /** Return whether [packageName] has been resolved, successfully or not, under the current validity. */
    operator fun contains(packageName: String): Boolean = synchronized(values) { packageName in validValues() }

    /** Return the value of [packageName], resolving it on the first call only; null when the resolution failed. */
    fun valueOrNull(packageName: String): T? =
        synchronized(values) {
            validValues().let { valid ->
                if (packageName in valid) valid[packageName] else resolve(packageName).also { valid[packageName] = it }
            }
        }

    /** Drop every remembered value, so each package resolves again on its next read. */
    fun forget() = synchronized(values) { values.clear() }

    // Callers hold the monitor on values.
    private fun validValues(): MutableMap<String, T?> =
        validity().let { current ->
            values.also {
                if (current != filledUnder) {
                    it.clear()
                    filledUnder = current
                }
            }
        }
}
