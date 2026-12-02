package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.common.atomicTempSibling
import java.io.File

/**
 * Make the next atomic write of this file fail: a non-empty directory takes the place of its temp file, so the
 * write cannot open it and the cleanup after the failure cannot delete it. The path stays taken, as a write cut
 * short by a power loss would leave its temp file.
 */
internal fun File.blockAtomicWrite() {
    atomicTempSibling().apply { mkdirs() }.resolve("blocker").writeText("")
}
