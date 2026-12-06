package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.ReceivedPlace

/** The point the received-place tables read out of shares and `geo:` URIs. */
internal val TokyoTower = PlaceTarget.Point(35.6586, 139.7454)

/** The sample point the destination, hand-off and saved-place tests use. */
internal val TokyoStation = PlaceTarget.Point(35.681236, 139.767125)

/** Build a received place that names its destination by [text] alone. */
internal fun foundQuery(text: String): ReceivedPlace.Found = ReceivedPlace.Found(PlaceTarget.Query(text))

/** Build a received place at [target], under the name [label] the sender gave it, if any. */
internal fun foundAt(
    target: PlaceTarget,
    label: String = "",
): ReceivedPlace.Found = ReceivedPlace.Found(target, label)
