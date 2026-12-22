package com.swordfish.lemuroid.app.wii

import com.swordfish.lemuroid.lib.game.rii.Riivolution
import com.swordfish.lemuroid.lib.game.rii.WiiDisc
import com.swordfish.lemuroid.lib.library.db.entity.Game
import org.junit.Assume.assumeNotNull
import org.junit.Test
import java.io.File

/** Opt-in, offline preflight for an owner-supplied ZIP. Never edits the game or ZIP. */
class RiivolutionPreflightTest {
    @Test fun prepareSelectedPackage() {
        val work = System.getenv("CARTDECK_RII_PREFLIGHT")
        assumeNotNull(work)
        val root = File(requireNotNull(work)).canonicalFile
        val iso = File(root, "proof.iso")
        val disc = iso.inputStream().use(WiiDisc::read)
        val base = Game(1, iso.name, iso.toURI().toString(), "QA", "wii", null, null, 0)
        val stage = File(root, "stage")
        val snapshot = File(root, "package.zip").inputStream().use { Riivolution.extract(it, stage) }
        snapshot.verify()
        val configs = Riivolution.scan(stage, disc)
        val options = configs.flatMap { it.options }
        val choices = File(root, "choices.txt")
        val selection =
            if (choices.exists()) {
                choices.readText().trim().split(Regex("\\s+")).map { it.toInt() }
            } else {
                options.map { it.default }
            }
        File(root, "options.txt").printWriter().use { out ->
            out.println(disc)
            configs.forEach { xml ->
                out.println(xml.file.relativeTo(stage))
                xml.options.forEach { out.println("${it.section} / ${it.name} (${it.default}) ${it.choices}") }
            }
        }
        require(selection.size == options.size) { "Check the option count in options.txt" }
        val indices = selection.iterator()
        val selected = configs.map { xml -> xml.options.map { indices.next() } }
        val warnings = Riivolution.configure(stage, base, disc, selected)
        File(root, "warnings.txt").writeText(warnings.joinToString("\n"))
        check(Riivolution.prepare(stage, iso).isFile)
    }
}
