package io.github.seijikohara.femto.data.dock

import org.junit.Test
import kotlin.test.assertEquals

class ToggledKeepingOneVisibleTest {
    @Test
    fun `shows a hidden id again`() =
        assertEquals(
            setOf(DockNavId.MUSIC),
            setOf(DockNavId.PHONE, DockNavId.MUSIC).toggledKeepingOneVisible(DockNavId.PHONE),
        )

    @Test
    fun `hides a shown id while another stays visible`() =
        assertEquals(
            setOf(DockNavId.MUSIC, DockNavId.PHONE),
            setOf(DockNavId.MUSIC).toggledKeepingOneVisible(DockNavId.PHONE),
        )

    @Test
    fun `refuses to hide the last visible id and returns the set unchanged`() {
        val allButSettings =
            setOf(
                DockNavId.PHONE,
                DockNavId.APPS,
                DockNavId.MUSIC,
                DockNavId.NAVIGATION,
                DockNavId.BROWSER,
                DockNavId.ASSISTANT,
            )

        assertEquals(allButSettings, allButSettings.toggledKeepingOneVisible(DockNavId.SETTINGS))
    }
}
