package io.github.seijikohara.femto.data.music

/**
 * Remembers one value per package, a failed resolution (null) included: the session flow asks again on every playback
 * tick, and an app whose value cannot be resolved must not cost a PackageManager lookup each time.
 *
 * [forget] drops the remembered values, after which each package resolves again on its next read; the owner calls it
 * when a package is added, updated or removed (an update can make a failed icon decodable or give an app its name).
 *
 * Access is synchronized because the callers resolve on more than one thread (a collector restart can land on a
 * different pool thread mid-resolution, and the package-change signal arrives on Main). A plain map under a monitor is
 * used instead of ConcurrentHashMap because a failure is stored as null, which ConcurrentHashMap forbids. The monitor
 * spans [resolve], so two concurrent first lookups of the same package resolve once.
 */
internal class PackageMemo<T : Any>(
    private val resolve: (packageName: String) -> T?,
) {
    private val values = mutableMapOf<String, T?>()

    /** Return whether [packageName] has been resolved, successfully or not. */
    operator fun contains(packageName: String): Boolean = synchronized(values) { packageName in values }

    /** Return the value of [packageName], resolving it on the first call only; null when the resolution failed. */
    fun valueOrNull(packageName: String): T? =
        synchronized(values) {
            if (packageName in values) values[packageName] else resolve(packageName).also { values[packageName] = it }
        }

    /** Drop every remembered value, so each package resolves again on its next read. */
    fun forget() = synchronized(values) { values.clear() }
}
