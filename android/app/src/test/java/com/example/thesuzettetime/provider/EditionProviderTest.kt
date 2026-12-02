package com.example.thesuzettetime.provider

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.thesuzettetime.edition.EditionStore
import com.example.thesuzettetime.sampleEditionText
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EditionProviderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val provider = Robolectric.buildContentProvider(EditionProvider::class.java).create(EditionProvider.AUTHORITY).get()

    @Before fun setUp() {
        File(context.cacheDir, "editions").deleteRecursively()
        context.getSharedPreferences("edition_status", Context.MODE_PRIVATE).edit().clear().commit()
        runBlocking { context.settingsRepository().save(Settings(serverUrl = "http://example.invalid", apiToken = "t")) }
    }

    private fun row(): Triple<String, String, Int> {
        val c = provider.query(EditionProvider.CONTENT_URI, null, null, null, null)!!
        c.use {
            assertEquals(1, it.count)
            it.moveToFirst()
            return Triple(
                it.getString(it.getColumnIndexOrThrow(EditionProvider.COL_STATE)),
                it.getString(it.getColumnIndexOrThrow(EditionProvider.COL_DATE)),
                it.getInt(it.getColumnIndexOrThrow(EditionProvider.COL_ARTICLE_COUNT)),
            )
        }
    }

    @Test fun exposesTodayEditionState() { // A-47
        val today = LocalDate.now().toString()
        assertEquals(Triple("absente", today, 0), row())

        EditionStore.create(context).write(today, sampleEditionText(today))
        val unread = row()
        assertEquals("non_lue", unread.first)
        assertEquals(today, unread.second)
        assertEquals(3, unread.third)

        EditionStore.create(context).markRead(today)
        assertEquals("lue", row().first)
    }

    @Test fun isReadOnly() {
        try { provider.delete(EditionProvider.CONTENT_URI, null, null); fail() } catch (e: UnsupportedOperationException) { }
        try { provider.insert(EditionProvider.CONTENT_URI, null); fail() } catch (e: UnsupportedOperationException) { }
    }

    @Test fun isExportedBehindNormalPermission() {
        val pm = context.packageManager
        val info = pm.resolveContentProvider(EditionProvider.AUTHORITY, 0)!!
        assertEquals(true, info.exported)
        assertEquals(EditionProvider.PERMISSION, info.readPermission)
        assertEquals(android.content.pm.PermissionInfo.PROTECTION_NORMAL, pm.getPermissionInfo(EditionProvider.PERMISSION, 0).protectionLevel)
    }
}
