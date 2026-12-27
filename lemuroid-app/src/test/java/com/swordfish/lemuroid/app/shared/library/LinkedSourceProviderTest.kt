package com.swordfish.lemuroid.app.shared.library

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.app.mobile.feature.cartvault.restoreFolderAccess
import com.swordfish.lemuroid.lib.storage.AndroidGameSourceDeleteProbe
import com.swordfish.lemuroid.lib.storage.AndroidGameSourceDeleter
import com.swordfish.lemuroid.lib.storage.SourceRemoval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowContentResolver

// Supply the document authority normally registered by Android at installation.
@Implements(DocumentsContract::class)
class TestDocumentAuthority {
    companion object {
        @JvmStatic
        @Implementation
        fun isDocumentUri(
            context: Context,
            uri: Uri,
        ) = uri.authority == "fixture.documents" && context.packageName.isNotBlank()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, shadows = [TestDocumentAuthority::class])
class LinkedSourceProviderTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val tree = DocumentsContract.buildTreeDocumentUri("fixture.documents", "original")
    private val uri = DocumentsContract.buildDocumentUriUsingTree(tree, "opaque:9")
    private var writable = true
    private val context =
        object : ContextWrapper(app) {
            override fun checkUriPermission(
                uri: Uri,
                pid: Int,
                uid: Int,
                modeFlags: Int,
            ): Int = if (writable) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
        }

    private val provider = Fixture()

    private fun install(): AndroidGameSourceDeleter {
        val info = android.content.pm.ProviderInfo().apply { authority = "fixture.documents" }
        provider.attachInfo(app, info)
        ShadowContentResolver.registerProviderInternal("fixture.documents", provider)
        return AndroidGameSourceDeleter(context)
    }

    @Test fun acknowledgedDeleteWithNullLeafQueryRequiresCompleteParentProof() {
        val source = install()
        assertTrue(AndroidGameSourceDeleteProbe(context).canDelete(uri))
        assertEquals(SourceRemoval.VERIFIED, source.remove(uri))
        assertEquals(1, provider.deletes)
        assertEquals(2, provider.listings)
        assertEquals(null, app.contentResolver.query(uri, null, null, null, null))
    }

    @Test fun staleChildOrDisconnectedFolderCannotVerifyRemoval() {
        val source = install()
        provider.retain = true
        assertEquals(SourceRemoval.PRESENT, source.remove(uri))
        provider.deletes = 0
        provider.retain = false
        provider.disconnect = true
        assertEquals(SourceRemoval.UNKNOWN, source.remove(uri))
    }

    @Test fun regrantCannotRedirectAnExistingSourceToAnotherTree() {
        val other = DocumentsContract.buildTreeDocumentUri("fixture.documents", "other")
        val error = runCatching { restoreFolderAccess(context, uri, other) }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertTrue(error?.message.orEmpty().contains("same library folder"))
    }

    @Test fun deniedPermissionAndIdentityMismatchNeverCallDelete() {
        val source = install()
        writable = false
        assertFalse(source.delete(uri))
        writable = true
        provider.wrongId = true
        assertFalse(source.delete(uri))
        assertEquals(0, provider.deletes)
    }

    private class Fixture : ContentProvider() {
        var deletes = 0
        var listings = 0
        var retain = false
        var disconnect = false
        var wrongId = false

        override fun onCreate() = true

        override fun call(
            method: String,
            arg: String?,
            extras: Bundle?,
        ): Bundle? {
            if (method != "android:deleteDocument") return null
            deletes++
            return Bundle()
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? {
            if (uri.lastPathSegment == "children") {
                listings++
                if (disconnect && deletes > 0) return null
                return MatrixCursor(arrayOf(Document.COLUMN_DOCUMENT_ID)).apply {
                    addRow(arrayOf("opaque:other"))
                    if (deletes == 0 || retain) addRow(arrayOf("opaque:9"))
                }
            }
            if (deletes > 0 && !retain) return null
            val keys = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_FLAGS, Document.COLUMN_MIME_TYPE)
            return MatrixCursor(keys).apply {
                val id = if (wrongId) "opaque:other" else "opaque:9"
                addRow(arrayOf(id, Document.FLAG_SUPPORTS_DELETE, "application/octet-stream"))
            }
        }

        override fun getType(uri: Uri) = "application/octet-stream"

        override fun insert(
            uri: Uri,
            values: ContentValues?,
        ): Uri? = null

        override fun delete(
            uri: Uri,
            selection: String?,
            selectionArgs: Array<out String>?,
        ) = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ) = 0
    }
}
