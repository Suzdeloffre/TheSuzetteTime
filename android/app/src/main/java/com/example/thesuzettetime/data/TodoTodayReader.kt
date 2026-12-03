package com.example.thesuzettetime.data

import android.content.Context
import android.net.Uri

data class TodoTask(val id: Long, val title: String, val priority: String, val deadline: String?)

/**
 * Reads ToDoToday tasks through its ContentProvider (read-only, "normal" permission).
 * Tasks are never sent anywhere: they are only read aloud by the phone's own voice.
 */
class TodoTodayReader(private val context: Context) {

    companion object {
        const val URI = "content://com.example.todotoday.provider/tasks"
        const val PERMISSION = "com.example.todotoday.permission.READ_TASKS"
        private val PRIORITY_ORDER = listOf("IMPORTANT_URGENT", "URGENT", "IMPORTANT", "OTHER", "QUICK")

        fun priorityRank(p: String): Int = PRIORITY_ORDER.indexOf(p).let { if (it < 0) PRIORITY_ORDER.size else it }
    }

    /**
     * The first [limit] not completed tasks, whatever their deadline (the user wants her top tasks read
     * even when they are due later): ToDoToday priority, then earliest deadline (none last), then manual order.
     */
    fun readTop(limit: Int = 3): List<TodoTask> {
        val cursor = try {
            context.contentResolver.query(Uri.parse(URI), null, null, null, null)
        } catch (e: SecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null // ToDoToday not installed
        } ?: return emptyList()
        cursor.use { c ->
            val iId = c.getColumnIndex("id")
            val iTitle = c.getColumnIndex("title")
            val iDone = c.getColumnIndex("isCompleted")
            val iPrio = c.getColumnIndex("priority")
            val iDeadline = c.getColumnIndex("deadline")
            val iSort = c.getColumnIndex("sortIndex")
            if (iTitle < 0) return emptyList()
            val out = ArrayList<Pair<TodoTask, Int>>()
            while (c.moveToNext()) {
                if (iDone >= 0 && c.getInt(iDone) != 0) continue
                val task = TodoTask(
                    id = if (iId >= 0) c.getLong(iId) else 0,
                    title = c.getString(iTitle).orEmpty(),
                    priority = if (iPrio >= 0) c.getString(iPrio).orEmpty() else "OTHER",
                    deadline = if (iDeadline >= 0) c.getString(iDeadline)?.takeIf { it.isNotBlank() } else null,
                )
                out += task to (if (iSort >= 0) c.getInt(iSort) else 0)
            }
            return out.sortedWith(
                compareBy<Pair<TodoTask, Int>> { priorityRank(it.first.priority) }
                    .thenBy { it.first.deadline ?: "9999" }
                    .thenBy { it.second }
            ).map { it.first }.take(limit)
        }
    }
}
