package com.unkeys.data

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ClipItem(
    val text: String,
    val pinned: Boolean = false,
)

/**
 * Local-only clipboard history for the keyboard clipboard panel.
 * Stores up to [MAX_UNPINNED_ITEMS] recent plain-text clips plus unlimited pinned items
 * inside noBackupFilesDir. Emits [onChanged] in real time whenever clips change.
 */
class ClipboardHistoryStore(private val context: Context) {
    private val file = File(context.noBackupFilesDir, "clipboard.json")
    private val lock = Any()
    private val items = ArrayList<ClipItem>(MAX_UNPINNED_ITEMS + 8)
    private var listenerRegistered = false
    @Volatile
    var enabled: Boolean = true
    var onChanged: (() -> Unit)? = null

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        captureCurrentClip()
    }

    init {
        loadFromDisk()
    }

    fun startListening() {
        if (!enabled || listenerRegistered) return
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        try {
            cm.addPrimaryClipChangedListener(clipListener)
            listenerRegistered = true
        } catch (_: Exception) {
        }
    }

    fun stopListening() {
        if (!listenerRegistered) return
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        try {
            cm.removePrimaryClipChangedListener(clipListener)
            listenerRegistered = false
        } catch (_: Exception) {
        }
    }

    fun captureCurrentClip() {
        if (!enabled) return
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = try {
            cm.primaryClip
        } catch (_: Exception) {
            null
        } ?: return
        if (isSensitiveClip(clip.description)) return
        if (clip.itemCount <= 0) return
        val text = clip.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        if (text.isEmpty() || text.length > MAX_CLIP_LENGTH) return
        add(text)
    }

    private fun isSensitiveClip(description: ClipDescription?): Boolean {
        val extras: PersistableBundle = description?.extras ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false)
        } else {
            extras.getBoolean("android.content.extra.IS_SENSITIVE", false)
        }
    }

    fun getAll(): List<ClipItem> {
        if (enabled) captureCurrentClip()
        synchronized(lock) {
            // Pinned items stay first, followed by newest unpinned clips
            val pinned = items.filter { it.pinned }
            val unpinned = items.filterNot { it.pinned }
            return pinned + unpinned
        }
    }

    fun add(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        var changed = false
        synchronized(lock) {
            val existing = items.firstOrNull { it.text == clean }
            if (existing != null && existing.pinned) {
                // Keep pinned item untouched in place
                return
            }
            val firstUnpinned = items.firstOrNull { !it.pinned }
            if (firstUnpinned?.text != clean) {
                items.removeAll { it.text == clean }
                items.add(0, ClipItem(clean, pinned = false))
                trimUnpinnedLocked()
                saveToDisk()
                changed = true
            }
        }
        if (changed) onChanged?.invoke()
    }

    fun togglePin(text: String) {
        var changed = false
        synchronized(lock) {
            val idx = items.indexOfFirst { it.text == text }
            if (idx >= 0) {
                val cur = items[idx]
                items.removeAt(idx)
                items.add(0, cur.copy(pinned = !cur.pinned))
                trimUnpinnedLocked()
                saveToDisk()
                changed = true
            }
        }
        if (changed) onChanged?.invoke()
    }

    fun remove(text: String) {
        val changed = synchronized(lock) {
            val removed = items.removeAll { it.text == text }
            if (removed) saveToDisk()
            removed
        }
        if (changed) onChanged?.invoke()
    }

    fun clearUnpinned() {
        synchronized(lock) {
            items.removeAll { !it.pinned }
            saveToDisk()
        }
        onChanged?.invoke()
    }

    private fun trimUnpinnedLocked() {
        var unpinnedCount = 0
        val iter = items.iterator()
        while (iter.hasNext()) {
            val item = iter.next()
            if (!item.pinned) {
                unpinnedCount++
                if (unpinnedCount > MAX_UNPINNED_ITEMS) {
                    iter.remove()
                }
            }
        }
    }

    private fun loadFromDisk() {
        if (!file.isFile) return
        try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            synchronized(lock) {
                items.clear()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i)
                    if (obj != null) {
                        val t = obj.optString("text")
                        if (t.isNotBlank()) {
                            items.add(ClipItem(t, obj.optBoolean("pinned", false)))
                        }
                    } else {
                        // Backward compatibility with legacy plain-string array
                        val s = arr.optString(i)
                        if (s.isNotBlank()) items.add(ClipItem(s, pinned = false))
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun saveToDisk() {
        try {
            val arr = JSONArray()
            for (item in items) {
                arr.put(JSONObject().put("text", item.text).put("pinned", item.pinned))
            }
            file.writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val MAX_UNPINNED_ITEMS = 20
        private const val MAX_CLIP_LENGTH = 2000
    }
}
