package com.swordfish.lemuroid.lib.game.rii

import java.io.File

/** One pass over all selected XMLs. Empty overlays never count as playable content. */
internal class RiivolutionValidation {
    private val failures = linkedSetOf<String>()
    private val skipped = linkedSetOf<String>()
    private var operations = 0
    private var applied = 0

    fun failure(message: String) {
        failures += message
    }

    fun operation(
        context: String,
        validate: () -> String?,
    ) {
        require(++operations <= 20000) { "Too many patch operations" }
        try {
            val reason = validate()
            if (reason == null) applied++ else skipped += "Skipped · $context · $reason"
        } catch (error: IllegalArgumentException) {
            failure("$context · ${error.message}")
        } catch (error: java.io.IOException) {
            failure("$context · Cannot read patch resource. Check the package.")
        }
    }

    fun finish(): Int {
        if (failures.isEmpty() && applied == 0) {
            failure("Enable at least one choice that applies a patch")
        }
        require(failures.isEmpty()) {
            (failures + skipped).joinToString("\n")
        }
        return applied
    }
}

/** Mirrors Dolphin FileDataLoaderHostFS. Never search another SD root to satisfy a missing path. */
internal class RiivolutionResources(private val root: File) {
    private val listings = mutableMapOf<File, Map<String, List<String>>>()

    // Only used for diagnostics. Never redirect a patch to a same-named folder elsewhere.
    private val folders by lazy {
        root.walkTopDown().onEnter { it.canonicalFile == it }
            .filter { it.isDirectory && it != root }
            .groupBy { it.name.lowercase() }
    }

    private fun display(file: File) = "/" + file.relativeTo(root).path

    fun resolve(
        base: File,
        path: String,
    ): File {
        require(path.none { it in "\\:{}" || it.isISOControl() }) { "Unsafe patch path $path" }
        val start = if (path.startsWith('/')) root else base
        var current = start
        for (part in path.split('/')) {
            when {
                part.isEmpty() || part == "." -> continue
                part == ".." -> {
                    require(current != start) { "Unsafe patch path $path" }
                    current = current.parentFile!!
                    continue
                }
                part.all { it == '.' } -> throw IllegalArgumentException("Unsafe patch path $path")
            }
            require(!current.exists() || current.isDirectory) {
                "Invalid directory path $path · ${display(current)} is a file"
            }
            val exact = File(current, part)
            current =
                if (exact.exists() || !current.isDirectory) {
                    exact
                } else {
                    val names =
                        listings.getOrPut(current) {
                            requireNotNull(current.list()) { "Unreadable folder ${display(current)}" }
                                .groupBy { it.lowercase() }
                        }
                    val matches = names[part.lowercase()].orEmpty()
                    require(matches.size <= 1) { "Ambiguous capitalization for ${display(exact)}" }
                    File(current, matches.firstOrNull() ?: part)
                }
            require(current.canonicalFile == current) { "Unexpected link in package at ${display(current)}" }
        }
        return current
    }

    fun file(
        base: File,
        path: String,
    ): File {
        val source = resolve(base, path)
        require(source.exists()) { "Missing file ${display(source)}" }
        require(source.isFile) { "Expected file at ${display(source)}, found a folder" }
        require(source.length() > 0 && source.canRead()) { "Empty or unreadable file ${display(source)}" }
        return source
    }

    // ApplyFolderPatchToFST enumerates children, optionally descending into subfolders.
    fun folder(
        base: File,
        path: String,
        recursive: Boolean,
    ): String? {
        val source = resolve(base, path)
        val location = display(source)
        if (!source.exists()) {
            val candidate = folders[source.name.lowercase()]?.singleOrNull()
            if (candidate != null) {
                throw IllegalArgumentException(
                    "Check XML root for $path · resolved to $location, found ${display(candidate)} elsewhere",
                )
            }
            throw IllegalArgumentException("Missing folder $location (external $path)")
        }
        require(source.isDirectory) { "Expected folder at $location, found a file" }
        val walk =
            source.walkTopDown().onEnter {
                require(it.canonicalFile == it) { "Unexpected link in folder $location" }
                true
            }.onFail { dir, _ -> throw IllegalArgumentException("Unreadable folder ${display(dir)}") }
        val entries = if (recursive) walk else walk.maxDepth(1)
        if (entries.any { it.isFile }) return null
        return if (recursive || source.list()?.isEmpty() == true) {
            "Empty folder $location adds no replacements"
        } else {
            "No direct files in $location (recursive disabled)"
        }
    }
}
