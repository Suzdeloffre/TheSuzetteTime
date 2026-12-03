package com.example.thesuzettetime.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.UriMatcher
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import com.example.thesuzettetime.edition.DemoEdition
import com.example.thesuzettetime.edition.EditionStore
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.runBlocking
import java.time.LocalDate

/** State of the edition of the day, as seen by Retrofutur (F24). */
data class EditionStatus(val state: String, val date: String, val articleCount: Int) {
    companion object {
        const val ABSENT = "absente"
        const val UNREAD = "non_lue"
        const val READ = "lue"

        /** Computed from the cache (or the demo edition when no server is configured). */
        fun compute(context: Context, today: LocalDate = LocalDate.now()): EditionStatus {
            val date = today.toString()
            val store = EditionStore.create(context)
            val serverConfigured = runBlocking { context.settingsRepository().current().serverUrl.isNotBlank() }
            val edition = if (serverConfigured) store.read(date) else runCatching { DemoEdition.load(context) }.getOrNull()
            if (edition == null) return EditionStatus(ABSENT, date, 0)
            return EditionStatus(if (store.isRead(date)) READ else UNREAD, date, edition.articles.size)
        }
    }
}

/**
 * Read-only ContentProvider telling whether the edition of the day is absent, unread or read.
 * Exported behind the "normal" permission READ_EDITION, which Retrofutur requests in its manifest.
 */
class EditionProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        if (matcher.match(uri) != EDITION) return null
        val ctx = context ?: return null
        val status = EditionStatus.compute(ctx)
        val cursor = MatrixCursor(arrayOf(COL_STATE, COL_DATE, COL_ARTICLE_COUNT))
        cursor.addRow(arrayOf<Any>(status.state, status.date, status.articleCount))
        cursor.setNotificationUri(ctx.contentResolver, CONTENT_URI)
        return cursor
    }

    override fun getType(uri: Uri): String? = if (matcher.match(uri) == EDITION) "vnd.android.cursor.item/vnd.$AUTHORITY.edition" else null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException("Lecture seule")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException("Lecture seule")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException("Lecture seule")

    companion object {
        const val AUTHORITY = "com.example.thesuzettetime.provider"
        const val PERMISSION = "com.example.thesuzettetime.permission.READ_EDITION"
        val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY/edition")
        const val COL_STATE = "state"
        const val COL_DATE = "date"
        const val COL_ARTICLE_COUNT = "article_count"
        private const val EDITION = 1
        private val matcher = UriMatcher(UriMatcher.NO_MATCH).apply { addURI(AUTHORITY, "edition", EDITION) }

        /** Tells readers (Retrofutur) that the state changed. */
        fun notifyChanged(context: Context) = context.contentResolver.notifyChange(CONTENT_URI, null)
    }
}
