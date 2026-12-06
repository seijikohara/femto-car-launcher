package io.github.seijikohara.femto.data.places

import io.github.seijikohara.femto.testfixtures.TokyoStation
import io.github.seijikohara.femto.testfixtures.TokyoTower
import io.github.seijikohara.femto.testfixtures.foundAt
import io.github.seijikohara.femto.testfixtures.foundQuery
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.test.assertEquals

/**
 * Decision table for [readGeoUri]: every `geo:` form of RFC 5870 and Android's
 * common intents, the launcher's own hand-off read back ([geoHandoffUri]), and
 * the malformed input a home screen must survive without a crash.
 */
@RunWith(Parameterized::class)
internal class ReadGeoUriTest(
    private val case: String,
    private val uri: String,
    private val expected: ReceivedPlace,
) {
    @Test
    fun `reads the place a geo URI carries`() {
        assertEquals(expected, readGeoUri(uri), case)
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> =
            listOf(
                arrayOf("bare position", "geo:35.6586,139.7454", foundAt(TokyoTower)),
                arrayOf("position with zoom", "geo:35.6586,139.7454?z=15", foundAt(TokyoTower)),
                arrayOf("position with uncertainty", "geo:35.6586,139.7454;u=35", foundAt(TokyoTower)),
                arrayOf("position with altitude", "geo:35.6586,139.7454,40", foundAt(TokyoTower)),
                arrayOf("upper-case scheme", "GEO:35.6586,139.7454", foundAt(TokyoTower)),
                arrayOf("integer position", "geo:35,139", foundAt(PlaceTarget.Point(35.0, 139.0))),
                arrayOf("null island with a coordinate q", "geo:0,0?q=35.6586,139.7454", foundAt(TokyoTower)),
                arrayOf(
                    "null island with a labelled q",
                    "geo:0,0?q=35.6586,139.7454(Tokyo%20Tower)",
                    foundAt(TokyoTower, "Tokyo Tower"),
                ),
                arrayOf(
                    "plus as a space in the label",
                    "geo:0,0?q=35.6586,139.7454(Tokyo+Tower)",
                    foundAt(TokyoTower, "Tokyo Tower"),
                ),
                arrayOf("encoded comma in q", "geo:0,0?q=35.6586%2C139.7454", foundAt(TokyoTower)),
                arrayOf(
                    "position with a text q",
                    "geo:35.6586,139.7454?q=Tokyo+Tower",
                    foundAt(TokyoTower, "Tokyo Tower"),
                ),
                arrayOf(
                    "null island with a text q",
                    "geo:0,0?q=1st%20%26%20Pike%2C%20Seattle",
                    foundQuery("1st & Pike, Seattle"),
                ),
                arrayOf("q after another parameter", "geo:0,0?z=10&q=Central+Station", foundQuery("Central Station")),
                arrayOf("text q decodes UTF-8", "geo:0,0?q=%E6%9D%B1%E4%BA%AC%E9%A7%85", foundQuery("東京駅")),
                arrayOf("malformed percent kept literally", "geo:0,0?q=100%25%zz%4", foundQuery("100%%zz%4")),
                arrayOf("invalid UTF-8 survives", "geo:0,0?q=Caf%C3", foundQuery("Caf�")),
                arrayOf("decoded control characters are dropped", "geo:0,0?q=Gate%003%0A%1B", foundQuery("Gate 3")),
                arrayOf("null island alone", "geo:0,0", ReceivedPlace.Unreadable),
                arrayOf("null island with a blank q", "geo:0,0?q=+", ReceivedPlace.Unreadable),
                arrayOf("latitude out of range", "geo:91.0,10.0", ReceivedPlace.Unreadable),
                arrayOf("longitude out of range in q", "geo:0,0?q=10.0,181.0(Nowhere)", ReceivedPlace.Unreadable),
                arrayOf("out-of-range q keeps the path position", "geo:35.6586,139.7454?q=95,10", foundAt(TokyoTower)),
                arrayOf("exponent is no coordinate", "geo:1e1,2", ReceivedPlace.Unreadable),
                arrayOf("NaN is no coordinate", "geo:NaN,0", ReceivedPlace.Unreadable),
                arrayOf("garbage after the scheme", "geo:;;,,??&&==((", ReceivedPlace.Unreadable),
                arrayOf("empty", "", ReceivedPlace.Unreadable),
                arrayOf("another scheme", "https://example.com/?q=35.6586,139.7454", ReceivedPlace.Unreadable),
                arrayOf(
                    "round trip of a labelled point",
                    geoHandoffUri(TokyoStation, label = "Home (new) #2 & more"),
                    foundAt(TokyoStation, "Home (new) #2 & more"),
                ),
                arrayOf(
                    "round trip of an unlabelled point",
                    geoHandoffUri(PlaceTarget.Point(-33.856784, 151.215297)),
                    foundAt(PlaceTarget.Point(-33.856784, 151.215297)),
                ),
                arrayOf(
                    "round trip of a query",
                    geoHandoffUri(PlaceTarget.Query("Gate #3? (east) 東京駅 + 1st & Pike")),
                    foundQuery("Gate #3? (east) 東京駅 + 1st & Pike"),
                ),
            )
    }
}
