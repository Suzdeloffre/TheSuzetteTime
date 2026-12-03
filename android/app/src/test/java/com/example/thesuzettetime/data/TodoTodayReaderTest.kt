package com.example.thesuzettetime.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Stands in for ToDoToday's provider, with the same columns. */
class FakeTodoProvider : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor {
        val c = MatrixCursor(arrayOf("id", "title", "isCompleted", "priority", "deadline", "categoryId", "sortIndex", "createdAt"))
        c.addRow(arrayOf(1, "Autre tâche", 0, "OTHER", "", 1, 0, 0))
        c.addRow(arrayOf(2, "Déjà faite", 1, "URGENT", "", 1, 0, 0))
        c.addRow(arrayOf(3, "Important et urgent en retard", 0, "IMPORTANT_URGENT", "2026-12-01", 1, 0, 0))
        c.addRow(arrayOf(4, "Dans une semaine", 0, "URGENT", "2026-12-09", 1, 0, 0))
        c.addRow(arrayOf(5, "Urgent du jour", 0, "URGENT", "2026-12-02", 1, 0, 0))
        c.addRow(arrayOf(6, "Rapide", 0, "QUICK", "", 1, 0, 0))
        return c
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, v: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TodoTodayReaderTest {
    @Test fun readsTopThreeActiveTasksWhateverTheDeadline() { // A-43
        Robolectric.setupContentProvider(FakeTodoProvider::class.java, "com.example.todotoday.provider")
        val tasks = TodoTodayReader(ApplicationProvider.getApplicationContext<Context>()).readTop(3)
        // The task due in a week is kept: the deadline does not filter, it only orders within a priority.
        assertEquals(
            listOf("Important et urgent en retard", "Urgent du jour", "Dans une semaine"),
            tasks.map { it.title },
        )
    }

    @Test fun tasksAreSpokenWithTheirDeadline() { // A-43
        val today = LocalDate.of(2026, 12, 2)
        val text = com.example.thesuzettetime.radio.LocalSpeechText.tasks(
            listOf(
                TodoTask(1, "Rendre le dossier", "IMPORTANT_URGENT", "2026-12-01"),
                TodoTask(2, "Appeler la banque", "URGENT", "2026-12-02"),
                TodoTask(3, "Réserver le train", "URGENT", "2026-12-09"),
            ),
            today,
        )
        assertEquals(
            "Voici vos trois tâches les plus importantes. Rendre le dossier, échéance dépassée. " +
                "Appeler la banque, à faire aujourd'hui. Réserver le train, échéance le 9 décembre.",
            text,
        )
    }

    @Test fun withoutToDoTodayReturnsEmptyList() { // A-43
        val tasks = TodoTodayReader(ApplicationProvider.getApplicationContext<Context>()).readTop()
        assertEquals(emptyList<TodoTask>(), tasks)
    }
}
