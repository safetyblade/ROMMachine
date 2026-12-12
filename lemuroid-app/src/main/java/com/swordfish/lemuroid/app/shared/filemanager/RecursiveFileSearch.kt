package com.swordfish.lemuroid.app.shared.filemanager

/** Provider-bounded recursive name search. Results never imply content compatibility. */
object RecursiveFileSearch {
    data class Result(
        val matches: List<FileNode>,
        val visited: Int,
        val incomplete: Boolean,
    )

    fun search(
        store: FileStore,
        locationId: String,
        startPath: String,
        query: String,
        filter: FileFilter,
        cancelled: () -> Boolean = { false },
    ): Result {
        require(query.isNotBlank())
        val queue = ArrayDeque<Pair<String, Int>>()
        val visitedPaths = mutableSetOf<String>()
        val matches = mutableListOf<FileNode>()
        var visited = 0
        var incomplete = false
        queue.add(startPath to 0)
        while (queue.isNotEmpty()) {
            if (cancelled() || visited >= 10000 || matches.size >= 500) {
                incomplete = true
                break
            }
            val (path, depth) = queue.removeFirst()
            if (!visitedPaths.add(path)) continue
            val children = runCatching { store.list(locationId, path) }.getOrNull()
            if (children == null) {
                incomplete = true
                continue
            }
            for (child in children) {
                if (cancelled() || visited >= 10000 || matches.size >= 500) {
                    incomplete = true
                    break
                }
                visited++
                if (child.locationId != locationId || child.parentPath() != path || child.path == path) {
                    incomplete = true
                    continue
                }
                if (FileManagerScreenCore.matches(child, query, filter)) matches += child
                if (child.isDirectory) {
                    if (depth < 32 && queue.size < 10000) {
                        queue.add(child.path to depth + 1)
                    } else {
                        incomplete = true
                    }
                }
            }
        }
        return Result(FileManagerScreenCore.sortEntries(matches, FileSort.NAME), visited, incomplete)
    }
}
