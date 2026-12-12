package com.swordfish.lemuroid.app.shared.game.vita

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VitaLaunchContractTest {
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
