package com.swordfish.lemuroid.app.shared.filemanager

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class SafFileStoreBoundaryTest {
    @Test
    fun workspaceCannotEscapeOrDeleteItsRegisteredRoot() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val workspace = File(context.filesDir.canonicalFile, "test-file-manager").apply { mkdirs() }
        val privateFile = File(workspace.parentFile, "private.dat").apply { writeText("protected") }
        val store = SafFileStore(context)
        store.registerAppPrivate("workspace", "Workspace", workspace)

        assertNull(store.openInput("workspace", "../private.dat"))
        assertNull(store.openOutput("workspace", "../private.dat"))
        assertFalse(store.createDirectory("workspace", "../escaped"))
        assertFalse(store.delete("workspace", ""))
        assertFalse(store.delete("workspace", "../private.dat"))
        assertTrue(store.createDirectory("workspace", "saves"))
        assertFalse(store.rename("workspace", "saves", "../escaped"))
        assertEquals("protected", privateFile.readText())
        assertTrue(workspace.isDirectory)
        assertTrue(File(workspace, "saves").isDirectory)
    }
}
