package io.github.seijikohara.femto.data.music

/**
 * Remembers one value per package for the life of the memo, a failed resolution (null) included: the session flow
 * asks again on every playback tick, and an app whose value cannot be resolved must not cost a PackageManager lookup
 * each time. A package update is not noticed, so a value stays as first resolved until the memo is rebuilt.
 *
 * Access is synchronized because the callers resolve on more than one thread (a collector restart can land on a
 * different pool thread mid-resolution). A plain map under a monitor is used instead of ConcurrentHashMap because a
 * failure is stored as null, which ConcurrentHashMap forbids. The monitor spans [resolve], so two concurrent first
 * lookups of the same package resolve once.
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
}
