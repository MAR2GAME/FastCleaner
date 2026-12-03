package com.fastcleaner.storagemanager.utils

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import kotlin.collections.any

internal object JunkFileDeleter {
    private val noFollowLinks = arrayOf(LinkOption.NOFOLLOW_LINKS)

    fun delete(candidate: File): Boolean = try {
        val candidatePath = candidate.toPath()
        if (Files.notExists(candidatePath, *noFollowLinks)) {
            true
        } else if (!Files.exists(candidatePath, *noFollowLinks)) {
            false
        } else if (Files.isSymbolicLink(candidatePath)) {
            deleteWithin(candidate, canonicalLocationWithoutFollowingLink(candidate))
        } else {
            deleteWithin(candidate, candidate.canonicalFile.toPath().normalize())
        }
    } catch (_: Exception) {
        false
    }

    private fun deleteWithin(entry: File, canonicalRoot: Path): Boolean {
        val entryPath = entry.toPath()
        if (Files.notExists(entryPath, *noFollowLinks)) return true
        if (!Files.exists(entryPath, *noFollowLinks)) return false

        if (Files.isSymbolicLink(entryPath)) {
            val linkLocation = canonicalLocationWithoutFollowingLink(entry)
            if (!linkLocation.isWithin(canonicalRoot)) return false
            Files.deleteIfExists(entryPath)
            return Files.notExists(entryPath, *noFollowLinks)
        }

        val canonicalEntry = entry.canonicalFile.toPath().normalize()
        if (!canonicalEntry.isWithin(canonicalRoot)) return false

        if (Files.isDirectory(entryPath, *noFollowLinks)) {
            val children = entry.listFiles() ?: return false
            if (children.any { !deleteWithin(it, canonicalRoot) }) return false
        }

        Files.deleteIfExists(entryPath)
        return Files.notExists(entryPath, *noFollowLinks)
    }

    private fun canonicalLocationWithoutFollowingLink(link: File): Path {
        val absoluteLink = link.absoluteFile
        val canonicalParent = absoluteLink.parentFile?.canonicalFile?.toPath()
            ?: absoluteLink.toPath().root
            ?: throw kotlin.IllegalArgumentException("Candidate has no parent path")
        return canonicalParent.resolve(absoluteLink.name).normalize()
    }

    private fun Path.isWithin(root: Path): Boolean = this == root || startsWith(root)
}
