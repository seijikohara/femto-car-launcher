@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.testfixtures

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Install [dispatcher] as `Dispatchers.Main` for each test and restore the real one afterwards.
 *
 * The default is a [StandardTestDispatcher], which queues work until the test advances it. A class whose
 * view model must run eagerly passes an `UnconfinedTestDispatcher`; a class that drives `runTest(dispatcher)`
 * passes the same instance it hands to `runTest`, so the test and `Dispatchers.Main` share one scheduler.
 */
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
