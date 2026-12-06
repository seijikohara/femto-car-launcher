package io.github.seijikohara.femto.testfixtures

import okhttp3.mockwebserver.MockWebServer
import java.net.InetSocketAddress

/**
 * Return the URL of [path] on this server with the IP address it listens on as the host, where [MockWebServer.url]
 * names it `localhost`.
 *
 * The server listens on one address, the IPv4 loopback, at a port the system picks. OkHttp's fast fallback resolves
 * `localhost` and dials the IPv6 loopback first, and another process (an emulator, say) can hold the same port number
 * there: the call then reaches that process and fails with a read timeout. An IP-literal host skips the lookup, so a
 * call only ever reaches this server.
 */
internal fun MockWebServer.loopbackUrl(path: String): String =
    url(path)
        .newBuilder()
        // The proxy address is the socket address the server bound, not a proxy setting.
        .host((toProxyAddress().address() as InetSocketAddress).address.hostAddress)
        .build()
        .toString()
