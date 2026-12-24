package com.unkeys.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class HistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val modelName: String = "",
    val inferenceMs: Long = 0L,
    val pinned: Boolean = false,
)

/**
 * Local-only dictation history stored inside noBackupFilesDir (never synced to cloud backups).
 * Caps size at [MAX_ENTRIES] newest items.
 */
class HistoryStore(context: Context) {
    private val file = File(context.noBackupFilesDir, "history.json")
    private val lock = Any()

    private val _entries = MutableStateFlow<List<HistoryEntry>>(readFromDisk())
    val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    suspend fun add(text: String, modelName: String, inferenceMs: Long) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val fresh = HistoryEntry(
                    text = clean,
                    timestampMs = System.currentTimeMillis(),
                    modelName = modelName,
                    inferenceMs = inferenceMs,
                    pinned = false,
                )
                val pinned = _entries.value.filter { it.pinned }
                val unpinned = buildList {
                    add(fresh)
                    addAll(_entries.value.filterNot { it.pinned })
                }.take(MAX_ENTRIES)
                val updated = pinned + unpinned
                writeToDisk(updated)
                _entries.value = updated
            }
        }
    }

    suspend fun togglePin(id: String) {
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val target = _entries.value.firstOrNull { it.id == id } ?: return@synchronized
                val toggled = target.copy(pinned = !target.pinned)
                val rest = _entries.value.filterNot { it.id == id }
                val pinned = buildList {
                    if (toggled.pinned) add(toggled)
                    addAll(rest.filter { it.pinned })
                }
                val unpinned = buildList {
                    if (!toggled.pinned) add(toggled)
                    addAll(rest.filterNot { it.pinned })
                }.sortedByDescending { it.timestampMs }.take(MAX_ENTRIES)
                val updated = pinned + unpinned
                writeToDisk(updated)
                _entries.value = updated
            }
        }
    }

    suspend fun delete(id: String) {
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val updated = _entries.value.filterNot { it.id == id }
                writeToDisk(updated)
                _entries.value = updated
            }
        }
    }

    suspend fun clear() {
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val keptPinned = _entries.value.filter { it.pinned }
                if (keptPinned.isEmpty()) {
                    if (file.exists()) file.delete()
                } else {
                    writeToDisk(keptPinned)
                }
                _entries.value = keptPinned
            }
        }
    }

    private fun readFromDisk(): List<HistoryEntry> {
        if (!file.isFile) return emptyList()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val text = obj.optString("text")
                    if (text.isBlank()) continue
                    add(
                        HistoryEntry(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            text = text,
                            timestampMs = obj.optLong("timestampMs", 0L),
                            modelName = obj.optString("modelName", ""),
                            inferenceMs = obj.optLong("inferenceMs", 0L),
                            pinned = obj.optBoolean("pinned", false),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeToDisk(items: List<HistoryEntry>) {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("text", item.text)
                    .put("timestampMs", item.timestampMs)
                    .put("modelName", item.modelName)
                    .put("inferenceMs", item.inferenceMs)
                    .put("pinned", item.pinned),
            )
        }
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(arr.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    companion object {
        private const val MAX_ENTRIES = 200
    }
}
