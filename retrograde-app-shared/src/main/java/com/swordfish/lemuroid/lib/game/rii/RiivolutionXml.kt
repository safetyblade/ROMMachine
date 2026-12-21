package com.swordfish.lemuroid.lib.game.rii

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

private fun Element.children(tag: String? = null) =
    buildList {
        var node = firstChild
        while (node != null) {
            if (node is Element && (tag == null || node.tagName == tag)) add(node)
            node = node.nextSibling
        }
    }

private fun Element.attr(key: String) = getAttribute(key).orEmpty()

private fun Element.singleChild(tag: String): Element? {
    val matches = children(tag)
    require(matches.size <= 1) { "Duplicate $tag element" }
    return matches.firstOrNull()
}

class RiivolutionXml private constructor(
    val file: File,
    private val disc: WiiDisc,
    val root: File,
    private val xml: Element,
    val hash: String,
) {
    companion object {
        // Only a successfully parsed non-wiidisc document is metadata. Never swallow a parser error.
        internal fun read(
            file: File,
            disc: WiiDisc,
            packageRoot: File,
        ): RiivolutionXml? {
            require(file.isFile && file.length() in 1..2_097_152) { "Missing or oversized XML" }
            val bytes = file.readBytes()
            val text = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
            // Force UTF-8 character input so an encoding declaration cannot bypass the DTD check.
            require("<!DOCTYPE" !in text && '\u0000' !in text && text.count { it == '<' } <= 40000) { "Unsafe XML" }
            val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            parser.setEntityResolver { _, _ -> error("External XML entities are disabled") }
            val xml = parser.parse(InputSource(text.reader())).documentElement
            if (xml.tagName != "wiidisc") return null
            require(xml.attr("version") == "1") {
                "Expected wiidisc version 1, found ${xml.attr("version").ifEmpty { "no version" }}"
            }
            val hash =
                java.security.MessageDigest.getInstance(
                    "SHA-256",
                ).digest(bytes).joinToString("") { "%02x".format(it) }
            val folder =
                generateSequence(file.parentFile) { it.parentFile }
                    .takeWhile { it != packageRoot }.firstOrNull { it.name.equals("riivolution", true) }
            return RiivolutionXml(file, disc, folder?.parentFile ?: file.parentFile!!, xml, hash)
        }
    }

    val incompatibility: String? =
        xml.singleChild("id")?.let { id ->
            val regions = id.children("region").map { it.attr("type") }
            when {
                !disc.id.startsWith(id.attr("game")) -> "requires game ${id.attr("game")}"
                id.hasAttribute("developer") && id.attr("developer") != disc.id.takeLast(2) ->
                    "requires developer ${id.attr("developer")}"
                id.hasAttribute("disc") && id.attr("disc").toIntOrNull() != disc.number ->
                    "requires disc ${id.attr("disc")}"
                id.hasAttribute("version") && id.attr("version").toIntOrNull() != disc.revision ->
                    "requires revision ${id.attr("version")}"
                regions.isNotEmpty() && disc.id[3].toString() !in regions -> "requires region ${regions.joinToString()}"
                else -> null
            }
        }
    val compatible: Boolean get() = incompatibility == null

    class Option(val section: String, internal val node: Element) {
        val name = node.attr("name")
        val id = node.attr("id")
        val choices = listOf("Disabled") + node.children("choice").map { it.attr("name") }
        val default = node.attr("default").ifEmpty { "0" }.toIntOrNull() ?: -1
    }

    val options by lazy {
        val group = requireNotNull(xml.singleChild("options")) { "Missing options in ${file.name}" }
        require(group.children("macros").isEmpty()) { "Macro options are unsupported" }
        val result =
            group.children("section").flatMap { section ->
                section.children("option").map { Option(section.attr("name"), it) }
            }
        require(
            result.size in 1..256 &&
                result.all {
                    it.name.isNotBlank() || it.id.isNotBlank()
                },
        ) { "Missing or invalid options" }
        require(
            result.distinctBy { it.section to it.name.ifEmpty { it.id } }.size == result.size &&
                result.filter { it.id.isNotEmpty() }.distinctBy { it.section to it.id }.size ==
                result.count { it.id.isNotEmpty() },
        ) {
            "Ambiguous option names or IDs"
        }
        require(result.all { it.default in it.choices.indices }) { "Invalid default patch choice" }
        result
    }

    private val patches by lazy {
        val nodes = xml.children("patch")
        nodes.associateBy { it.attr("id") }.also {
            require(it.size == nodes.size && "" !in it) { "Missing or duplicate patch ID" }
        }
    }

    fun validate(selected: List<Int>): Int {
        require(compatible && selected.size == options.size) { "Incompatible disc or changed XML options" }
        var applied = 0
        options.zip(selected).forEach { (option, index) ->
            require(index in option.choices.indices) { "Invalid choice for ${option.name}" }
            if (index != 0) {
                val choice = option.node.children("choice")[index - 1]
                for (ref in choice.children("patch")) {
                    val patch = requireNotNull(patches[ref.attr("id")]) { "Unknown patch ${ref.attr("id")}" }
                    val params =
                        listOf(option.node, choice, ref).flatMap { it.children("param") }
                            .associate { it.attr("name") to it.attr("value") } +
                            mapOf(
                                "__gameid" to disc.id.take(3),
                                "__region" to disc.id[3].toString(),
                                "__maker" to disc.id.takeLast(2),
                            )

                    fun expand(value: String) =
                        Regex("""\{\$([\w.-]+)\}""").replace(value) {
                            requireNotNull(params[it.groupValues[1]]) { "Missing parameter ${it.value}" }
                        }
                    val base = resolve(file.parentFile!!, expand(patch.attr("root").ifEmpty { xml.attr("root") }))
                    for (item in patch.children()) {
                        require(applied < 20000) { "Too many patch operations" }
                        val kind = item.tagName
                        val path = expand(item.attr(if (kind == "memory") "valuefile" else "external"))
                        when (kind) {
                            "memory" ->
                                if (path.isEmpty()) {
                                    require(
                                        item.attr("value").matches(Regex("(0[xX])?([a-fA-F0-9]{2})+")),
                                    ) { "Invalid memory patch" }
                                } else {
                                    val source = resolve(base, path)
                                    checkFile(source)
                                    require(source.length() <= 32L shl 20) { "Memory patch exceeds 32 MiB" }
                                }
                            "file", "folder", "dolphin_sys_file", "dolphin_sys_folder" -> {
                                require(
                                    path.isNotBlank() && item.attr("disc").isNotBlank(),
                                ) { "Missing disc or external path" }
                                val source = resolve(base, path)
                                if (kind.endsWith("folder")) {
                                    require(
                                        source.isDirectory && source.walkTopDown().any { it.isFile },
                                    ) { "Missing or empty folder $path" }
                                } else {
                                    checkFile(source)
                                }
                            }
                            "savegame" -> error("Save redirection is unsupported. Use isolated Wii NAND.")
                            else -> error("Unsupported patch element $kind")
                        }
                        applied++
                    }
                }
            }
        }
        return applied
    }

    private fun checkFile(source: File) {
        require(source.isFile && source.length() > 0) { "Missing or empty file ${source.name}" }
    }

    private fun resolve(
        base: File,
        path: String,
    ): File {
        require(path.none { it in "\\:{}" || it.isISOControl() } && ".." !in path.split('/')) { "Unsafe patch path" }
        val source = File(if (path.startsWith('/')) root else base, path.trim('/')).normalize()
        val target = source.canonicalFile
        require(source == target) { "Unexpected link in package" }
        require(target == root || target.path.startsWith(root.path + "/")) { "Resource outside package" }
        return target
    }

    fun descriptor(selected: List<Int>) =
        buildJsonObject {
            put("xml", file.absolutePath)
            put("root", root.absolutePath)
            put(
                "options",
                kotlinx.serialization.json.JsonArray(
                    options.zip(selected).map { (option, index) ->
                        buildJsonObject {
                            put("section-name", option.section)
                            put("option-id", option.id)
                            put("option-name", option.name)
                            put("choice", index)
                        }
                    },
                ),
            )
        }
}
