package com.personal.linevault.data.metadata

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class VaultMetadataSnapshot(
    val favorites: Set<String> = emptySet(),
    val notes: Map<String, String> = emptyMap(),
    val importedFromLine: Map<String, Long> = emptyMap(),
    val customFolders: List<String> = emptyList()
)

class VaultMetadataStore(context: Context) {

    private val storeFile = File(context.filesDir, "vault_metadata.json")
    private val lock = Any()

    @Volatile
    private var snapshot: VaultMetadataSnapshot = loadFromDisk()

    fun getSnapshot(): VaultMetadataSnapshot = snapshot

    fun toggleFavorite(path: String): VaultMetadataSnapshot = synchronized(lock) {
        val nextFavs = snapshot.favorites.toMutableSet()
        if (!nextFavs.add(path)) {
            nextFavs.remove(path)
        }
        snapshot = snapshot.copy(favorites = nextFavs)
        saveToDisk(snapshot)
        snapshot
    }

    fun setNote(path: String, note: String): VaultMetadataSnapshot = synchronized(lock) {
        val nextNotes = snapshot.notes.toMutableMap()
        val trimmed = note.trim()
        if (trimmed.isEmpty()) {
            nextNotes.remove(path)
        } else {
            nextNotes[path] = trimmed
        }
        snapshot = snapshot.copy(notes = nextNotes)
        saveToDisk(snapshot)
        snapshot
    }

    fun markImportedFromLine(path: String, timestamp: Long = System.currentTimeMillis()): VaultMetadataSnapshot =
        synchronized(lock) {
            val nextImported = snapshot.importedFromLine.toMutableMap()
            nextImported[path] = timestamp
            snapshot = snapshot.copy(importedFromLine = nextImported)
            saveToDisk(snapshot)
            snapshot
        }

    fun renamePath(oldPath: String, newPath: String): VaultMetadataSnapshot = synchronized(lock) {
        val nextFavs = snapshot.favorites.toMutableSet()
        if (nextFavs.remove(oldPath)) nextFavs.add(newPath)

        val nextNotes = snapshot.notes.toMutableMap()
        nextNotes.remove(oldPath)?.let { nextNotes[newPath] = it }

        val nextImported = snapshot.importedFromLine.toMutableMap()
        nextImported.remove(oldPath)?.let { nextImported[newPath] = it }

        snapshot = snapshot.copy(
            favorites = nextFavs,
            notes = nextNotes,
            importedFromLine = nextImported
        )
        saveToDisk(snapshot)
        snapshot
    }

    fun removePath(path: String): VaultMetadataSnapshot = removePaths(listOf(path))

    fun removePaths(paths: Collection<String>): VaultMetadataSnapshot = synchronized(lock) {
        if (paths.isEmpty()) return@synchronized snapshot
        val pathSet = paths.toSet()
        val nextFavs = snapshot.favorites.toMutableSet().apply { removeAll(pathSet) }
        val nextNotes = snapshot.notes.toMutableMap().apply { keys.removeAll(pathSet) }
        val nextImported = snapshot.importedFromLine.toMutableMap().apply { keys.removeAll(pathSet) }
        snapshot = snapshot.copy(
            favorites = nextFavs,
            notes = nextNotes,
            importedFromLine = nextImported
        )
        saveToDisk(snapshot)
        snapshot
    }

    fun addCustomFolder(folderPath: String): VaultMetadataSnapshot = synchronized(lock) {
        val normalized = File(folderPath).let { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }
        if (normalized in snapshot.customFolders) return@synchronized snapshot
        snapshot = snapshot.copy(customFolders = snapshot.customFolders + normalized)
        saveToDisk(snapshot)
        snapshot
    }

    fun removeCustomFolder(folderPath: String): VaultMetadataSnapshot = synchronized(lock) {
        snapshot = snapshot.copy(customFolders = snapshot.customFolders.filterNot { it == folderPath })
        saveToDisk(snapshot)
        snapshot
    }

    private fun loadFromDisk(): VaultMetadataSnapshot {
        if (!storeFile.exists()) return VaultMetadataSnapshot()
        return runCatching {
            val json = JSONObject(storeFile.readText())
            val favs = buildSet {
                val arr = json.optJSONArray("favorites") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    add(arr.optString(i))
                }
            }
            val notes = buildMap {
                val obj = json.optJSONObject("notes") ?: JSONObject()
                obj.keys().forEach { key ->
                    put(key, obj.optString(key))
                }
            }
            val imported = buildMap {
                val obj = json.optJSONObject("importedFromLine") ?: JSONObject()
                obj.keys().forEach { key ->
                    put(key, obj.optLong(key))
                }
            }
            val custom = buildList {
                val arr = json.optJSONArray("customFolders") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i)
                    if (value.isNotBlank()) add(value)
                }
            }
            VaultMetadataSnapshot(
                favorites = favs,
                notes = notes,
                importedFromLine = imported,
                customFolders = custom
            )
        }.getOrDefault(VaultMetadataSnapshot())
    }

    private fun saveToDisk(data: VaultMetadataSnapshot) {
        val json = JSONObject().apply {
            put("favorites", JSONArray(data.favorites.toList()))
            put("notes", JSONObject(data.notes))
            put("importedFromLine", JSONObject(data.importedFromLine))
            put("customFolders", JSONArray(data.customFolders))
        }
        val tmp = File(storeFile.parentFile, "vault_metadata.json.tmp")
        tmp.writeText(json.toString(2))
        tmp.renameTo(storeFile)
    }
}
