package io.github.seijikohara.femto

import android.Manifest
import org.junit.Test
import kotlin.test.assertEquals

class GrantedSetWatchTest {
    private val granted = mutableSetOf<String>()
    private var changes = 0
    private val watch =
        GrantedSetWatch(
            permissions = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.READ_CALENDAR),
            isGranted = { it in granted },
            onChange = { changes++ },
        )

    // A grant made in the system Settings app while the launcher was away.
    @Test
    fun `a changed granted set refreshes once`() {
        watch.check()
        granted += Manifest.permission.ACCESS_FINE_LOCATION
        watch.check()
        watch.check()

        assertEquals(1, changes)
    }

    @Test
    fun `an unchanged granted set refreshes nothing`() {
        granted += Manifest.permission.READ_CALENDAR
        watch.check()
        watch.check()

        assertEquals(0, changes)
    }

    // The same number of grants, but not the same grants.
    @Test
    fun `a grant and a revocation together still refresh`() {
        granted += Manifest.permission.READ_CALENDAR
        watch.check()
        granted -= Manifest.permission.READ_CALENDAR
        granted += Manifest.permission.ACCESS_FINE_LOCATION
        watch.check()

        assertEquals(1, changes)
    }
}
