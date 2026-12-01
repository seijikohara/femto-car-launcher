package io.github.seijikohara.femto.testfixtures

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.xmlpull.v1.XmlPullParser

/**
 * The excluded `(domain, path)` pairs under each section element of the
 * backup rules resource [xmlRes] (`cloud-backup` or `device-transfer`), read
 * through the app's resources as the platform reads them.
 */
internal fun excludedBackupPaths(xmlRes: Int): Map<String, Set<Pair<String, String>>> {
    val parser = ApplicationProvider.getApplicationContext<Context>().resources.getXml(xmlRes)
    val excluded = mutableMapOf<String, MutableSet<Pair<String, String>>>()
    var section = ""
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
        if (parser.eventType != XmlPullParser.START_TAG) continue
        if (parser.name == "exclude") {
            excluded.getOrPut(section) { mutableSetOf() } +=
                parser.getAttributeValue(null, "domain") to parser.getAttributeValue(null, "path")
        } else {
            section = parser.name
        }
    }
    return excluded
}
