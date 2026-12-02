package io.github.seijikohara.femto.data.geocoding

import android.location.Address
import android.location.Geocoder
import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** What the platform [Geocoder] answered to one request. */
internal sealed interface GeocodeAnswer {
    data class Addresses(
        val list: List<Address>,
    ) : GeocodeAnswer

    /** The geocoder reported an error instead of an answer. */
    data object Error : GeocodeAnswer
}

/**
 * Suspend until the platform [Geocoder] answers the request that [start] issues with the given listener. The
 * listener form is the only non-deprecated one from API 33, and both [PlatformReverseGeocoder] and
 * [PlatformPlaceLocator] bridge it here. An error is logged under [tag] as "[label] error: <message>"; a throw
 * from [start] propagates to the caller, whose catch decides the fallback.
 */
internal suspend fun awaitGeocode(
    tag: String,
    label: String,
    start: (Geocoder.GeocodeListener) -> Unit,
): GeocodeAnswer =
    suspendCancellableCoroutine { continuation ->
        start(
            object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<Address>) {
                    continuation.resume(GeocodeAnswer.Addresses(addresses))
                }

                override fun onError(errorMessage: String?) {
                    Log.w(tag, "$label error: $errorMessage")
                    continuation.resume(GeocodeAnswer.Error)
                }
            },
        )
    }
