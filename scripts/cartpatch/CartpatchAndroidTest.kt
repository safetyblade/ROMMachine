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

    @Test fun upsAcrossBuffersOnArt() {
        val folder = File(context.cacheDir, UUID.randomUUID().toString())
        check(folder.mkdir())
        try {
            val base = File(folder, "base")
            val patch = File(folder, "delta")
            val result = File(folder, "edition")
            val original = ByteArray(1 shl 20)
            val target = ByteArray(original.size) { 42 }
            base.writeBytes(original)
            val payload = java.io.ByteArrayOutputStream()

            fun appendCrc(bytes: ByteArray) {
                val crc = java.util.zip.CRC32().apply { update(bytes) }.value
                repeat(4) { payload.write((crc ushr (8 * it)).toInt()) }
            }
            payload.write("UPS1".toByteArray())
            // 1 MiB biased base-128 sizes, then a zero offset and a run to EOF.
            repeat(2) { payload.write(byteArrayOf(0, 127, -66)) }
            payload.write(128)
            payload.write(target)
            payload.write(0)
            appendCrc(original)
            appendCrc(target)
            appendCrc(payload.toByteArray())
            patch.writeBytes(payload.toByteArray())
            val failure = runCatching {
                UpsDecoder.decode(base, patch, result, MB) { stage, done ->
                    if (stage == "Applying UPS" && done >= MB / 2) throw CancellationException()
                }
            }
            check(failure.exceptionOrNull() is CancellationException && !result.exists())
            PatchDecoder().decode(base, patch, result) { true }
            check(result.readBytes().contentEquals(target))
            check(base.readBytes().contentEquals(original))
        } finally {
            folder.deleteRecursively()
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

    // Synthetic 32 KiB raw group, packed as RVZ Zstandard and Bzip2, and a 7z
    // containing an XZ sync-flushed VCDIFF ADD plus an inert .bat decoy.
    @Test fun preparedDiscAndBuilderCodecs() {
        fun bytes(text: String) = android.util.Base64.decode(text, android.util.Base64.DEFAULT)
        val archive = bytes(
            "N3q8ryccAAPp68ip5AAAAAAAAAAiAAAAAAAAAKYE7S4AazDUF/JIhAXaQ4LotrY56Hqa6igAlQwEoYwnZFu9rPC06tcRiFXa" +
            "bKpliZuv3QWPohZIcHAxtHHjLBa9NsfBN1MTi4LiXQuv5LRiQrLFoIc1LYX4kP/afzRqEl0Naf/z6C8AAACBMweuD9PDgP1A" +
            "wJDTQ8Th+ehR1Xf4DWF65oHFcslGOh6i+KPDxM5IN8F4GyoUE7AJlT/GPh7F9bn9MAluXcQ/1shTfPwfU3vB1qd0yE86Bew2" +
            "zm37RTufU9SSW8eokaLTge26NUB34f+XliYumHqZysDoxBR4HJQ///JMpwAXBmQBCYCAAAcLAQABIwMBAQVdAACAAAyAmgoB" +
            "yQ9bxgAA",
        )
        val rvz2 = bytes(
            "UlZaAQEAAAAAAwAAAAAA3KxCEh1Lr+noDMtvAZrUMX+D70ROAAAAAAAAgAAAAAAAAAAB2SL5xkirFP+gkcKEp6/TVtNXvRRA" +
            "AAAAAQAAAAIAAAAAAACAAEdBTEUwMQACAAAAAAAAAAAAAAAAAAAAAAAAAADCM589AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAAAAAEkAAAAMAAAAAEAAAAAAAABVAAAADAAAAAA" +
            "AAAAAEJaaDkxQVkmU1lUVIQLAAABQMB4AAAAwAAgADDABJNMUbQTlHcLuSKcKEgqKkIFgEJaaDkxQVkmU1kVkkq3AAACxUBA" +
            "AAAgBABAACAAIZpoM00CxLHi7kinChICsklW4AAAAAAAAAAAAAAAAEJaaDkxQVkmU1l4X5P6AAEI7iTQAEAAaAIihAAEAACQ" +
            "AAAIIAAxTAAAVURpkaZ6lYAx2UBepQPsSa3J7J0A4LuSKcKEg8L8n9A=",
        )
        val rvz5 = bytes(
            "UlZaAQEAAAAAAwAAAAAA3Lh213xCdz4B14nen/AqlPFsiNcrAAAAAAAAgAAAAAAAAAABsQmBFphPF5NaH/phhT1usTLbgOu0" +
            "AAAAAQAAAAUAAAAAAACAAEdBTEUwMQACAAAAAAAAAAAAAAAAAAAAAAAAAADCM589AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAAAAAEkAAAAGgAAAAEAAAAAAAABPgAAABUAAAAA" +
            "AAAAACi1L/0gGI0AADgAAIAAfwABAwArKUDDAsACKLUv/SAMYQAAAAAAZIAAACEAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACi1L/1gAH+9AABwR0FMRTAxAAIAwjOfPQACANw/2HUC" +
            "jg==",
        )

        val game = android.net.Uri.parse("content://fixture/game")
        val patch = android.net.Uri.parse("content://fixture/patch")
        for (image in listOf(rvz2, rvz5)) {
            PatchSession(context) { (if (it == game) image else archive).inputStream() }.use { session ->
                val base = session.stageBase(game, "opaque") {}
                check(base.prepared == "RVZ" && base.discId == "GALE01" && base.size == 32768L)
                val choice = session.stagePackage(patch, "opaque") { _, _ -> }.single()
                check(choice.entry == "Builder/patch.xdelta" && choice.target == 4096L)
                val (input, delta) = session.inputs(game, patch, base, choice)
                val out = File(input.parentFile, "test-output")
                PatchDecoder().decode(input, delta, out) { true }
                check(out.readBytes().contentEquals(ByteArray(4096) { 65 }))
            }
        }
    }

    @Test fun paddedCisoProvider() {
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "${UUID.randomUUID()}.ciso")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
        }))
        try {
            val data=java.nio.ByteBuffer.allocate(131072).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
                put("CISO".toByteArray()).putInt(65536).put(1)
                position(32768)
                put("GALE01".toByteArray()).put(0).put(2)
                order(java.nio.ByteOrder.BIG_ENDIAN).putInt(32768+28,0xc2339f3d.toInt())
            }.array()
            checkNotNull(resolver.openOutputStream(uri)).use {it.write(data)}
            var size=0L
            val sink=object:OutputStream(){
                override fun write(b:Int)=error("single")
                override fun write(b:ByteArray,off:Int,len:Int) {size+=len}
            }
            checkNotNull(resolver.openInputStream(uri)).use {
                check(DiscPreparation.ciso(java.io.DataInputStream(it.buffered()),sink,{}) {})
            }
            check(size==DiscPreparation.SIZE)
        } finally {
            resolver.delete(uri,null,null)
        }
    }
}
