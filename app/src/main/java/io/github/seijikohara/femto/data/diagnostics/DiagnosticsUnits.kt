package io.github.seijikohara.femto.data.diagnostics

// Binary on purpose: the Performance and Storage sections print memory and
// disk figures as "MB" but divide by 1024 * 1024. The Map section keeps its own
// decimal megabyte (1_000_000 bytes) for saved-region sizes; the two must not
// be merged.
internal const val BYTES_PER_MEBIBYTE = 1024L * 1024L
