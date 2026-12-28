package dev.crimsonfs.addons.storage

import dev.crimsonfs.addons.inspectors.Checksums
import java.io.File

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val files: List<File>,
) {
    val reclaimableBytes: Long get() = sizeBytes * (files.size - 1).coerceAtLeast(0)
}

/**
 * Pure-JVM exact duplicate finder:
 * 1. Groups files by exact byte size first (skips hashing unique sizes!).
 * 2. Computes streamed SHA-256 only for size collisions.
 */
object DuplicateFinder {
    fun scan(root: File, isCancelled: () -> Boolean = { false }): List<DuplicateGroup> {
        val bySize = HashMap<Long, MutableList<File>>()
        for (f in root.walkTopDown()) {
            if (isCancelled()) return emptyList()
            if (!f.isFile || f.length() == 0L) continue
            bySize.getOrPut(f.length()) { mutableListOf() }.add(f)
        }

        val groups = mutableListOf<DuplicateGroup>()
        for ((size, candidates) in bySize) {
            if (candidates.size < 2) continue
            if (isCancelled()) return emptyList()
            val byHash = HashMap<String, MutableList<File>>()
            for (c in candidates) {
                if (isCancelled()) return emptyList()
                val hash = runCatching { Checksums.sha256Only(c) }.getOrNull() ?: continue
                byHash.getOrPut(hash) { mutableListOf() }.add(c)
            }
            for ((hash, dupes) in byHash) {
                if (dupes.size >= 2) {
                    groups += DuplicateGroup(hash, size, dupes.sortedBy { it.absolutePath })
                }
            }
        }
        return groups.sortedByDescending { it.reclaimableBytes }
    }
}
