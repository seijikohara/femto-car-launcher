package io.github.seijikohara.femto.testfixtures

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File

// Gradle runs the :app JVM test tasks with app/ as the working directory;
// style.test.ts runs the page's functions over the same file.
private val CasesFile = File("../webmap/src/marker-anchor-cases.json")

/**
 * Guards [SelfMarkerAnchor] against drifting from its SSOT, `webmap/src/style.ts`:
 * both sides check the cases of `webmap/src/marker-anchor-cases.json`, so a
 * formula change on the page fails here until the fixture follows.
 */
@RunWith(Parameterized::class)
class SelfMarkerAnchorTest(
    private val name: String,
    private val actual: () -> Float,
    private val expected: Float,
) {
    @Test
    fun matches_the_shared_marker_case() = assertEquals(name, expected, actual(), TOLERANCE)

    companion object {
        private const val TOLERANCE = 1e-6f

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> =
            Json.parseToJsonElement(CasesFile.readText()).jsonObject.let { cases ->
                cases.getValue("drop").jsonArray.map { case ->
                    arrayOf(
                        case.field("name").content,
                        {
                            SelfMarkerAnchor.drop(
                                markerPos = case.field("markerPos").int,
                                bottomSafeFraction = case.field("bottomSafe").float,
                            )
                        },
                        case.field("drop").float,
                    )
                } +
                    cases.getValue("xShift").jsonArray.map { case ->
                        arrayOf(
                            case.field("name").content,
                            {
                                SelfMarkerAnchor.xShift(
                                    leftSafeFraction = case.field("leftSafe").float,
                                    rightSafeFraction = case.field("rightSafe").float,
                                )
                            },
                            case.field("xShift").float,
                        )
                    }
            }

        private fun JsonElement.field(key: String): JsonPrimitive = jsonObject.getValue(key).jsonPrimitive
    }
}
