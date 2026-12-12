package com.swordfish.lemuroid.app.shared.game.vita

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VitaLaunchContractTest {
    @Test
    fun constructsOnlyValidInstalledTitleBindings() {
        val uri = requireNotNull(VitaLaunchContract.installedTitleUri("PCSE00001"))
        assertEquals("PCSE00001", VitaLaunchContract.titleId("vita", uri))
        listOf("", "../title", "a/b", "a?b", "a#b", "a%2Fb", "a".repeat(65)).forEach {
            assertNull(VitaLaunchContract.installedTitleUri(it))
        }
    }

    @Test
    fun acceptsOnlyBoundInstalledTitle() {
        assertEquals("PCSE00001", VitaLaunchContract.titleId("vita", "cartdeck-vita://title/PCSE00001"))
        assertNull(VitaLaunchContract.titleId("psp", "cartdeck-vita://title/PCSE00001"))
        assertNull(VitaLaunchContract.titleId("vita", "content://provider/PCSE00001.vpk"))
        assertNull(VitaLaunchContract.titleId("vita", "cartdeck-vita://title/../PCSE00001"))
        assertNull(VitaLaunchContract.titleId("vita", "cartdeck-vita://title/PCSE00001?x=1"))
        assertNull(VitaLaunchContract.titleId("vita", "cartdeck-vita://title/"))
    }
}
