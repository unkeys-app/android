package com.unkeys.data

import org.json.JSONArray
import org.json.JSONObject

enum class ImeKeyType {
    MIC,
    MENU,
    MODEL,
    LANGUAGE,
    CLIPBOARD,
    HISTORY,
    SETTINGS,
    SWITCH,
    SPACE,
    BACKSPACE,
    ENTER,
    UNDO,
    COMMA,
    PERIOD,
    QUESTION,
    EXCLAMATION,
    COLON,
    SEMICOLON,
    HYPHEN,
    QUOTE;

    val defaultColSpan: Int
        get() = when (this) {
            MIC -> 3
            SPACE -> 3
            else -> 1
        }

    val defaultRowSpan: Int
        get() = when (this) {
            MIC -> 4
            else -> 1
        }

    val commitText: String?
        get() = when (this) {
            SPACE -> " "
            COMMA -> ","
            PERIOD -> "."
            QUESTION -> "?"
            EXCLAMATION -> "!"
            COLON -> ":"
            SEMICOLON -> ";"
            HYPHEN -> "-"
            QUOTE -> "\""
            else -> null
        }
}

data class ImeKeyItem(
    val type: ImeKeyType,
    val col: Int,
    val row: Int,
    val colSpan: Int = type.defaultColSpan,
    val rowSpan: Int = type.defaultRowSpan,
)

data class ImeLayoutData(
    val cols: Int = ImeLayoutConfig.DEFAULT_COLS,
    val rows: Int = ImeLayoutConfig.DEFAULT_ROWS,
    val heightDp: Int = ImeLayoutConfig.DEFAULT_HEIGHT_DP,
    val items: List<ImeKeyItem> = ImeLayoutConfig.defaultItems(),
)

/**
 * Editable variable-size grid layout for the voice input panel.
 * Supports arbitrary button widths/heights, edge-handle resizing, drag-to-swap,
 * adding/removing any button (including Menu and its sub-actions), and configurable panel height.
 */
object ImeLayoutConfig {
    const val MIN_COLS = 3
    const val MAX_COLS = 8
    const val DEFAULT_COLS = 7

    const val MIN_ROWS = 2
    const val MAX_ROWS = 6
    const val DEFAULT_ROWS = 5

    const val MIN_HEIGHT_DP = 160
    const val MAX_HEIGHT_DP = 400
    const val DEFAULT_HEIGHT_DP = 240

    fun defaultItems(): List<ImeKeyItem> = listOf(
        ImeKeyItem(ImeKeyType.MENU, col = 0, row = 0, colSpan = 1, rowSpan = 1),
        ImeKeyItem(ImeKeyType.PERIOD, col = 6, row = 0, colSpan = 1, rowSpan = 1),
        ImeKeyItem(ImeKeyType.MIC, col = 2, row = 0, colSpan = 3, rowSpan = 4),
        ImeKeyItem(ImeKeyType.COMMA, col = 6, row = 1, colSpan = 1, rowSpan = 1),
        ImeKeyItem(ImeKeyType.LANGUAGE, col = 0, row = 2, colSpan = 1, rowSpan = 1),
        ImeKeyItem(ImeKeyType.QUOTE, col = 0, row = 3, colSpan = 1, rowSpan = 1),
        ImeKeyItem(ImeKeyType.ENTER, col = 6, row = 3, colSpan = 1, rowSpan = 1),
        ImeKeyItem(ImeKeyType.SWITCH, col = 0, row = 4, colSpan = 1, rowSpan = 1),
        ImeKeyItem(ImeKeyType.SPACE, col = 1, row = 4, colSpan = 5, rowSpan = 1),
        ImeKeyItem(ImeKeyType.BACKSPACE, col = 6, row = 4, colSpan = 1, rowSpan = 1),
    )

    fun defaultLayout(): ImeLayoutData = ImeLayoutData(
        cols = DEFAULT_COLS,
        rows = DEFAULT_ROWS,
        heightDp = DEFAULT_HEIGHT_DP,
        items = defaultItems(),
    )

    fun overlaps(a: ImeKeyItem, b: ImeKeyItem): Boolean {
        return a.col < b.col + b.colSpan &&
            a.col + a.colSpan > b.col &&
            a.row < b.row + b.rowSpan &&
            a.row + a.rowSpan > b.row
    }

    fun isWithinBounds(item: ImeKeyItem, cols: Int, rows: Int): Boolean {
        return item.col >= 0 &&
            item.row >= 0 &&
            item.colSpan >= 1 &&
            item.rowSpan >= 1 &&
            item.col + item.colSpan <= cols &&
            item.row + item.rowSpan <= rows
    }

    fun canPlace(
        items: List<ImeKeyItem>,
        candidate: ImeKeyItem,
        cols: Int,
        rows: Int,
        ignoreTypes: Set<ImeKeyType> = emptySet(),
    ): Boolean {
        if (!isWithinBounds(candidate, cols, rows)) return false
        return items.none { it.type !in ignoreTypes && overlaps(it, candidate) }
    }

    fun findFreeSpot(
        layout: ImeLayoutData,
        colSpan: Int,
        rowSpan: Int,
    ): Pair<Int, Int>? {
        val w = colSpan.coerceAtMost(layout.cols)
        val h = rowSpan.coerceAtMost(layout.rows)
        val rowOrder = buildList {
            if (layout.rows >= 3) add(2)
            for (r in 0 until layout.rows) if (r !in this) add(r)
        }
        for (r in rowOrder) {
            if (r + h > layout.rows) continue
            for (c in 0..(layout.cols - w)) {
                val probe = ImeKeyItem(ImeKeyType.COMMA, c, r, w, h)
                if (layout.items.none { overlaps(it, probe) }) return c to r
            }
        }
        return null
    }

    /**
     * Attempts to place [type] at ([targetCol], [targetRow]).
     * - If the target area is empty, simply moves [type] there.
     * - If it overlaps **exactly one** other button [other], tries to swap them cleanly.
     */
    fun moveOrSwap(
        layout: ImeLayoutData,
        type: ImeKeyType,
        targetCol: Int,
        targetRow: Int,
    ): Pair<ImeLayoutData, Boolean>? {
        val current = layout.items.firstOrNull { it.type == type } ?: return null
        val col = targetCol.coerceIn(0, (layout.cols - current.colSpan).coerceAtLeast(0))
        val row = targetRow.coerceIn(0, (layout.rows - current.rowSpan).coerceAtLeast(0))
        val moved = current.copy(col = col, row = row)

        if (!isWithinBounds(moved, layout.cols, layout.rows)) return null
        if (moved == current) return layout to false

        val colliding = layout.items.filter { it.type != type && overlaps(it, moved) }
        if (colliding.isEmpty()) {
            val next = layout.items.map { if (it.type == type) moved else it }
            return layout.copy(items = next) to false
        }

        // Try clean 2-button swap
        if (colliding.size == 1) {
            val other = colliding.first()
            val otherCandidate = other.copy(
                col = current.col.coerceIn(0, (layout.cols - other.colSpan).coerceAtLeast(0)),
                row = current.row.coerceIn(0, (layout.rows - other.rowSpan).coerceAtLeast(0)),
            )
            // Exact origin swap or adjusted swap where neither collides with a 3rd item or each other
            val ignoreBoth = setOf(type, other.type)
            val movedFits = canPlace(layout.items, moved, layout.cols, layout.rows, ignoreBoth)
            val otherFits = canPlace(layout.items, otherCandidate, layout.cols, layout.rows, ignoreBoth)
            if (movedFits && otherFits && !overlaps(moved, otherCandidate)) {
                val next = layout.items.map {
                    when (it.type) {
                        type -> moved
                        other.type -> otherCandidate
                        else -> it
                    }
                }
                return layout.copy(items = next) to true
            }
        }
        return null
    }

    fun resizeItem(
        layout: ImeLayoutData,
        type: ImeKeyType,
        newColSpan: Int? = null,
        newRowSpan: Int? = null,
    ): ImeLayoutData? {
        val current = layout.items.firstOrNull { it.type == type } ?: return null
        val targetW = (newColSpan ?: current.colSpan).coerceIn(1, layout.cols)
        val targetH = (newRowSpan ?: current.rowSpan).coerceIn(1, layout.rows)
        if (targetW == current.colSpan && targetH == current.rowSpan) return layout

        val preferredCol = current.col.coerceIn(0, layout.cols - targetW)
        val preferredRow = current.row.coerceIn(0, layout.rows - targetH)

        val colCandidates = buildList {
            add(preferredCol)
            for (c in preferredCol - 1 downTo 0) add(c)
            for (c in preferredCol + 1..(layout.cols - targetW)) add(c)
        }.distinct()
        val rowCandidates = buildList {
            add(preferredRow)
            for (r in preferredRow - 1 downTo 0) add(r)
            for (r in preferredRow + 1..(layout.rows - targetH)) add(r)
        }.distinct()

        for (r in rowCandidates) {
            for (c in colCandidates) {
                val updated = current.copy(col = c, row = r, colSpan = targetW, rowSpan = targetH)
                if (canPlace(layout.items, updated, layout.cols, layout.rows, setOf(type))) {
                    return layout.copy(items = layout.items.map { if (it.type == type) updated else it })
                }
            }
        }
        return null
    }

    fun setItemBounds(
        layout: ImeLayoutData,
        type: ImeKeyType,
        candidate: ImeKeyItem,
    ): ImeLayoutData? {
        if (!canPlace(layout.items, candidate, layout.cols, layout.rows, setOf(type))) return null
        return layout.copy(items = layout.items.map { if (it.type == type) candidate else it })
    }

    /**
     * Updates grid column/row counts while gracefully keeping/clamping existing items inside the new bounds.
     * Items that genuinely cannot fit anymore are returned to the unplaced palette.
     */
    fun resizeGrid(
        layout: ImeLayoutData,
        newCols: Int,
        newRows: Int,
    ): ImeLayoutData {
        val cols = newCols.coerceIn(MIN_COLS, MAX_COLS)
        val rows = newRows.coerceIn(MIN_ROWS, MAX_ROWS)
        val kept = mutableListOf<ImeKeyItem>()
        for (item in layout.items) {
            val w = item.colSpan.coerceAtMost(cols)
            val h = item.rowSpan.coerceAtMost(rows)
            val c = item.col.coerceIn(0, cols - w)
            val r = item.row.coerceIn(0, rows - h)
            val fitted = item.copy(col = c, row = r, colSpan = w, rowSpan = h)
            if (canPlace(kept, fitted, cols, rows)) {
                kept.add(fitted)
            } else {
                // Try shrinking to 1x1 or relocating inside the new grid
                val probeLayout = ImeLayoutData(cols, rows, layout.heightDp, kept)
                val spot = findFreeSpot(probeLayout, w, h)
                if (spot != null) {
                    kept.add(fitted.copy(col = spot.first, row = spot.second))
                } else {
                    val spotSmall = findFreeSpot(probeLayout, 1, 1)
                    if (spotSmall != null) {
                        kept.add(ImeKeyItem(item.type, spotSmall.first, spotSmall.second, 1, 1))
                    }
                }
            }
        }
        return layout.copy(cols = cols, rows = rows, items = kept)
    }

    fun encode(layout: ImeLayoutData): String {
        val arr = JSONArray()
        for (item in layout.items) {
            arr.put(
                JSONObject()
                    .put("type", item.type.name)
                    .put("col", item.col)
                    .put("row", item.row)
                    .put("colSpan", item.colSpan)
                    .put("rowSpan", item.rowSpan),
            )
        }
        return JSONObject()
            .put("cols", layout.cols)
            .put("rows", layout.rows)
            .put("heightDp", layout.heightDp)
            .put("items", arr)
            .toString()
    }

    fun decode(json: String): ImeLayoutData {
        if (json.isBlank()) return defaultLayout()
        return try {
            val trimmed = json.trim()
            val (cols, rows, heightDp, arr) = if (trimmed.startsWith("[")) {
                Quad(DEFAULT_COLS, DEFAULT_ROWS, DEFAULT_HEIGHT_DP, JSONArray(trimmed))
            } else {
                val obj = JSONObject(trimmed)
                Quad(
                    obj.optInt("cols", DEFAULT_COLS).coerceIn(MIN_COLS, MAX_COLS),
                    obj.optInt("rows", DEFAULT_ROWS).coerceIn(MIN_ROWS, MAX_ROWS),
                    obj.optInt("heightDp", DEFAULT_HEIGHT_DP).coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP),
                    obj.optJSONArray("items") ?: JSONArray(),
                )
            }
            val parsed = mutableListOf<ImeKeyItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val type = ImeKeyType.entries.firstOrNull { it.name == obj.optString("type") } ?: continue
                if (parsed.any { it.type == type }) continue
                val item = ImeKeyItem(
                    type = type,
                    col = obj.optInt("col", 0),
                    row = obj.optInt("row", 0),
                    colSpan = obj.optInt("colSpan", type.defaultColSpan).coerceIn(1, cols),
                    rowSpan = obj.optInt("rowSpan", type.defaultRowSpan).coerceIn(1, rows),
                )
                if (canPlace(parsed, item, cols, rows)) {
                    parsed.add(item)
                }
            }
            if (parsed.isEmpty()) defaultLayout() else ImeLayoutData(cols, rows, heightDp, parsed)
        } catch (_: Exception) {
            defaultLayout()
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
