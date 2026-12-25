package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.ContentValues
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class CartpatchAndroidTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver

    // RFC 3284: one ADD instruction per window. Only synthetic header and fill bytes.
    private fun OutputStream.number(
        value: Int,
        last: Boolean = true,
    ) {
        if (value >= 128) number(value ushr 7, false)
        write((value and 127) or if (last) 0 else 128)
    }

    private fun OutputStream.delta(windows: Int) {
        write(byteArrayOf(-42, -61, -60, 0, 0))
        val data = ByteArray(MB.toInt()) { 65 }
        repeat(windows) {
            write(0)
            number(data.size + 13)
            number(data.size)
            write(0)
            number(data.size)
            number(4)
            number(0)
            java.nio.ByteBuffer.wrap(data).putInt(0x80371240.toInt())
            write(data)
            write(1)
            number(data.size)
        }
    }

    @Test fun providerRemovalCancellationAndNativeRetry() =
        runBlocking {
            val id = UUID.randomUUID().toString()

            fun document(extension: String) =
                checkNotNull(
                    resolver.insert(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, "$id.$extension")
                            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                        },
                    ),
                )

            fun database() = Room.databaseBuilder(context, RetrogradeDatabase::class.java, id).build()
            val source = document("z64")
            val delta = document("zip")
            val session = PatchSession(context)
            var db = database()
            try {
                checkNotNull(resolver.openOutputStream(source)).use {
                    it.write(byteArrayOf(-128, 55, 18, 64))
                    it.write(ByteArray(MB.toInt() - 4))
                    val zeros = ByteArray(MB.toInt())
                    repeat(15) { _ -> it.write(zeros) }
                }
                ZipOutputStream(checkNotNull(resolver.openOutputStream(delta)).buffered()).use { zip ->
                    for (variant in listOf("standard", "PAL60")) {
                        zip.putNextEntry(ZipEntry("package/patches/$variant.xdelta"))
                        zip.delta(if (variant == "standard") 33 else 1)
                        zip.closeEntry()
                    }
                }
                val base = session.stageBase(source, "test.z64") {}
                val items = session.stagePackage(delta, "bundle.zip") { _, _ -> }
                check(items.size == 2 && base.size == 16 * MB)
                val choice = items.first()
                check(choice.target == 33 * MB)
                for (uri in listOf(source, delta)) {
                    check(resolver.delete(uri, null, null) == 1)
                    check(runCatching { resolver.openInputStream(uri)?.use { it.read() } }.getOrNull() == null)
                }
                val editions = Editions(context, db)
                editions.recover()

                suspend fun install(cancel: Boolean) =
                    editions.publish(
                        source, delta, "z64", "n64", "Synthetic", null, null, session,
                        { stage ->
                            if (cancel && stage.endsWith(" · 1 MiB") && stage.startsWith("Applying")) {
                                throw CancellationException()
                            }
                        },
                        choice, base,
                    )
                check(runCatching { install(true) }.exceptionOrNull() is CancellationException)
                check(!File(editions.root, "incoming").exists())
                check(db.gameDao().selectByCartridgeId(editionId("n64", base.sha256, choice.hash)) == null)
                val game = install(false)
                session.close()
                db.close()
                db = database()
                val reopened = Editions(context, db)
                reopened.recover()
                check(db.gameDao().selectByCartridgeId(game.cartridgeId) == game)
                val out = reopened.file(game)
                check(out.length() == 33 * MB)
                check(out.inputStream().use { it.digestTo(null) {} } == File(out.parent, "receipt").readLines().last())
                check(out.parentFile!!.deleteRecursively())
            } finally {
                session.close()
                db.close()
                context.deleteDatabase(id)
                listOf(source, delta).forEach { resolver.delete(it, null, null) }
            }
        }
}
