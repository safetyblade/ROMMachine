package com.swordfish.lemuroid.lib.library.pc

import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.security.MessageDigest

/**
 * PC-W1: explicit Wine executables only. This is not a DOS auto-scan classifier.
 * All inputs are app-managed, and the native runner is a packaged executable.
 */
object PcWineExecution {
    private const val MAX_EXECUTABLE_HEADER_OFFSET = 1024 * 1024

    enum class Architecture { X86, X64 }

    enum class ExecutableFormat(
        val label: String,
        val supportedByWinePe32: Boolean,
    ) {
        PE32("Windows 32-bit (PE32)", true),
        PE64("Windows 64-bit (PE64)", false),
        PE_ARM64("Windows ARM64", false),
        NE_16BIT("Windows 16-bit (NE)", false),
        DOS_MZ("DOS Executable (MZ)", false),
        UNKNOWN("Not a supported executable", false),
    }

    fun classifyExecutable(file: File): ExecutableFormat =
        runCatching {
            file.inputStream().use { classifyExecutable(it) }
        }.getOrDefault(ExecutableFormat.UNKNOWN)

    fun classifyExecutable(input: InputStream): ExecutableFormat {
        val stream = DataInputStream(input.buffered())
        val dosHeader = ByteArray(64)
        try {
            stream.readFully(dosHeader)
        } catch (_: EOFException) {
            return ExecutableFormat.UNKNOWN
        }
        if (dosHeader[0].toInt() != 0x4d || dosHeader[1].toInt() != 0x5a) return ExecutableFormat.UNKNOWN
        val peOffset =
            (dosHeader[60].toInt() and 0xff) or
                ((dosHeader[61].toInt() and 0xff) shl 8) or
                ((dosHeader[62].toInt() and 0xff) shl 16) or
                ((dosHeader[63].toInt() and 0xff) shl 24)
        if (peOffset in 0 until dosHeader.size) return ExecutableFormat.DOS_MZ
        // Bound work on malformed offsets from non-seekable Android storage streams.
        if (peOffset !in dosHeader.size..MAX_EXECUTABLE_HEADER_OFFSET) return ExecutableFormat.UNKNOWN
        val header = ByteArray(6)
        try {
            var remaining = peOffset - dosHeader.size
            while (remaining > 0) {
                val skipped = stream.skipBytes(remaining)
                if (skipped == 0) {
                    stream.readByte()
                    remaining--
                } else {
                    remaining -= skipped
                }
            }
            stream.readFully(header)
        } catch (_: EOFException) {
            return ExecutableFormat.UNKNOWN
        }
        val b0 = header[0].toInt() and 0xff
        val b1 = header[1].toInt() and 0xff
        val b2 = header[2].toInt() and 0xff
        val b3 = header[3].toInt() and 0xff
        if (b0 == 0x50 && b1 == 0x45 && b2 == 0x00 && b3 == 0x00) {
            val machine = (header[4].toInt() and 0xff) or ((header[5].toInt() and 0xff) shl 8)
            return when (machine) {
                0x014c -> ExecutableFormat.PE32
                0x8664 -> ExecutableFormat.PE64
                0xaa64 -> ExecutableFormat.PE_ARM64
                else -> ExecutableFormat.UNKNOWN
            }
        }
        if (b0 == 0x4e && b1 == 0x45) return ExecutableFormat.NE_16BIT
        return ExecutableFormat.DOS_MZ
    }

    fun inspectExecutable(file: File): Architecture {
        RandomAccessFile(file, "r").use { input ->
            require(input.length() >= 64 && input.readUnsignedShort() == 0x4d5a) { "Not a Windows executable" }
            input.seek(60)
            val offset = Integer.reverseBytes(input.readInt()).toLong() and 0xffffffffL
            require(offset in 64..(input.length() - 24)) { "Invalid PE header" }
            input.seek(offset)
            require(input.readInt() == 0x50450000) { "Invalid PE signature" }
            return when (java.lang.Short.reverseBytes(input.readShort()).toInt() and 0xffff) {
                0x014c -> Architecture.X86
                0x8664 -> Architecture.X64
                else -> error("Unsupported Windows executable architecture")
            }
        }
    }

    data class Command(
        val arguments: List<String>,
        val environment: Map<String, String>,
        val workingDirectory: File,
    )

    /**
     * The immutable package receipt must be supplied by the verified native
     * producer. An arbitrary user ZIP or downloaded Winlator APK is not a runtime.
     */
    class Runtime(
        private val nativeLibraryDirectory: File,
        private val rootfs: File,
        private val receipt: Map<String, String>,
    ) {
        private fun verified(
            file: File,
            root: File,
            key: String,
        ): File {
            val canonical = file.canonicalFile
            check(canonical.toPath().startsWith(root.canonicalFile.toPath()) && canonical.isFile)
            val expected = checkNotNull(receipt[key]) { "Unverified Wine component: $key" }
            check(expected.matches(Regex("[a-f0-9]{64}")) && sha256(canonical) == expected) {
                "Wine component verification failed: $key"
            }
            return canonical
        }

        fun command(
            workspace: PcWorkspace,
            executable: File,
            display: String,
            sharedMemorySocket: File,
        ): Command {
            require(display.matches(Regex(":[0-9]{1,3}")))
            val runner =
                verified(File(nativeLibraryDirectory, "libcartdeck_box64.so"), nativeLibraryDirectory, "box64")
            check(runner.canExecute()) { "Packaged CPU translator is not executable" }
            val wine = verified(File(rootfs, "opt/wine/bin/wine"), rootfs, "wine")
            val architecture = inspectExecutable(executable)
            if (architecture == Architecture.X86) {
                check(receipt["wow64"] == "verified") { "32-bit Wine WoW64 is not verified" }
            }
            val runtime = workspace.runtime.canonicalFile
            val content = File(runtime, "content").canonicalFile
            val program = executable.canonicalFile
            require(program.toPath().startsWith(content.toPath())) { "Executable is outside the PC workspace" }
            val socket = sharedMemorySocket.canonicalFile
            check(socket.toPath().startsWith(runtime.toPath()) && socket.exists()) { "Display host is not ready" }

            fun directory(name: String): File =
                File(runtime, name).apply { check(isDirectory || mkdirs()) }.canonicalFile.also {
                    check(it.toPath().startsWith(runtime.toPath()))
                }

            val prefix = directory("wineprefix")
            val home = directory("home")
            val tmp = directory("tmp")
            return Command(
                listOf(runner.path, wine.path, program.path),
                mapOf(
                    "HOME" to home.path,
                    "TMPDIR" to tmp.path,
                    "WINEPREFIX" to prefix.path,
                    "DISPLAY" to display,
                    "ANDROID_SYSVSHM_SERVER" to socket.path,
                    "PATH" to File(rootfs, "opt/wine/bin").path + ":" + File(rootfs, "usr/bin").path,
                    "LD_LIBRARY_PATH" to File(rootfs, "lib").path,
                    "BOX64_LD_LIBRARY_PATH" to File(rootfs, "lib/x86_64-linux-gnu").path,
                    "BOX64_DYNAREC" to "1",
                    "WINEDEBUG" to "-all",
                ),
                checkNotNull(program.parentFile),
            )
        }
    }

    /** No interpolation into a shell command; paths and executable are distinct argv entries. */
    fun start(
        command: Command,
        log: File,
    ): Process {
        check(log.parentFile?.isDirectory == true)
        check(!Files.isSymbolicLink(log.toPath()))
        return ProcessBuilder(command.arguments)
            .directory(command.workingDirectory)
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.to(log))
            .apply {
                environment().clear()
                environment().putAll(command.environment)
            }
            .start()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
