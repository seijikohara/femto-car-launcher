package io.github.seijikohara.femto.data.common

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class LocaleChangesTest {
    private val application: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `the locale is read at once and again only when a configuration change brings another`() =
        runTest {
            var locale = Locale.ENGLISH

            application.localeFlow { locale }.test {
                assertEquals(Locale.ENGLISH, awaitItem())

                // A change of something else, such as the orientation.
                application.onConfigurationChanged(application.resources.configuration)
                expectNoEvents()

                locale = Locale.JAPANESE
                application.onConfigurationChanged(application.resources.configuration)

                assertEquals(Locale.JAPANESE, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }
}
