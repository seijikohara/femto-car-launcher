package io.github.seijikohara.femto.data.map.offline

import io.github.seijikohara.femto.testfixtures.shippedAssetFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Drift guard between the shipped Shortbread size snapshot, the script that writes it
 * (`scripts/update-shortbread-regions.mjs`), and the Kotlin side that reads it.
 *
 * Neither drift fails loudly. A snapshot the reader cannot parse becomes "no sizes", and the region picker then offers
 * no region at all. A host or a suffix changed in the script alone records the files at places the app never asks, so
 * the app probes its own places and finds the regions gone. An output path changed in the script alone leaves the
 * shipped snapshot stale.
 */
class ShortbreadSnapshotContractTest {
    // Gradle runs unit tests with the module directory as the working directory.
    private val script = File("../scripts/update-shortbread-regions.mjs").readText()

    @Test fun `the shipped snapshot parses and lists regions`() {
        val sizes = shippedAssetFile(SIZE_SNAPSHOT_ASSET).inputStream().use(::shortbreadSizesOrNull)
        assertFalse("$SIZE_SNAPSHOT_ASSET lists no region", sizes.isNullOrEmpty())
    }

    @Test fun `the script asks the host the app asks`() {
        assertEquals(REGION_HOST_PREFIX, scriptConstant("HOST_PREFIX"))
    }

    @Test fun `the script finds a region's extract by the app's suffix`() {
        assertEquals(EXTRACT_SUFFIX, scriptConstant("PBF_SUFFIX"))
    }

    @Test fun `the script names a region's file with the app's suffix`() {
        assertEquals(SHORTBREAD_SUFFIX, scriptConstant("SHORTBREAD_SUFFIX"))
    }

    @Test fun `the script writes the snapshot the app reads`() {
        val output = DEFAULT_OUTPUT.capture(script)
        assertTrue("the script writes $output", output.endsWith("assets/$SIZE_SNAPSHOT_ASSET"))
    }

    // A string `const` of the script.
    private fun scriptConstant(name: String): String = Regex("""\nconst $name = "([^"]*)";""").capture(script)

    private fun Regex.capture(text: String): String =
        checkNotNull(find(text)) { "no match for $pattern" }.groupValues[1]

    private companion object {
        val DEFAULT_OUTPUT =
            Regex("""const DEFAULT_OUTPUT = fileURLToPath\(\s*new URL\("([^"]+)", import\.meta\.url\)""")
    }
}
