package io.github.seijikohara.femto.data.geocoding

internal data class ShortAddress(
    val locality: String,
    val region: String?,
    val line: String = "",
) {
    /**
     * Return the full formatted street address for the location overlay
     * (e.g. "東京都新宿区西新宿１丁目１−３"). Falls back to the compact
     * "locality, region" pair when the geocoder gives no address line, each name passed through [part]: the screen
     * isolates each name there so a right-to-left layout keeps the separator between them.
     */
    fun displayString(part: (String) -> String = { it }): String =
        line.ifBlank { listOfNotNull(locality, region).joinToString(", ", transform = part) }
}
