package app.baybook.data.update

import android.app.Application
import android.app.DownloadManager
import android.content.Context
import androidx.core.content.edit
import androidx.core.net.toUri
import app.baybook.BuildConfig
import app.baybook.data.find
import app.baybook.data.model.DownloadState
import app.baybook.domain.model.Release
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What the shelf and settings are told, from what GitHub last answered. No network: the answer is a minute old. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class UpdateStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("update", Context.MODE_PRIVATE)
    private val downloads = context.getSystemService(DownloadManager::class.java)
    private val installed = Release.of(BuildConfig.VERSION_NAME)!!
    private val major = "v${installed.major}.${installed.minor + 1}.0"
    private val fix = "v${installed.major}.${installed.minor}.${installed.patch + 1}"

    private fun answered(tag: String) = prefs.edit {
        putString("tag", tag)
        putLong("checked_at", System.currentTimeMillis())
    }

    private fun store() = UpdateStore(context)

    /** [UpdateStore.check] works in the background. */
    private fun UpdateStore.checked(until: (AppUpdate?) -> Boolean): AppUpdate? {
        check()
        val deadline = System.currentTimeMillis() + 5_000
        while (!until(state.value) && System.currentTimeMillis() < deadline) Thread.sleep(10)
        return state.value
    }

    @Test
    fun `a big release is announced until it is waved away, and settings keeps it`() {
        answered(major)
        val store = store()
        assertTrue(store.checked { it != null }!!.onShelf)
        store.dismiss()
        assertNotNull(store.state.value)
        assertFalse(store.state.value!!.onShelf)
        // Its later fixes stay away too; the next big one does not.
        answered(major.dropLast(1) + "1")
        assertFalse(store().checked { it != null }!!.onShelf)
        answered("v${installed.major + 1}.0.0")
        assertTrue(store().checked { it != null }!!.onShelf)
    }

    @Test
    fun `a small fix is only in settings`() {
        answered(fix)
        val update = store().checked { it != null }!!
        assertFalse(update.onShelf)
        assertEquals(DownloadState.Missing, update.download)
    }

    @Test
    fun `once installed there is nothing to say and the package is thrown away`() {
        val id = downloads.enqueue(DownloadManager.Request("https://example.com/app.apk".toUri()))
        prefs.edit { putLong("download", id) }
        answered("v${BuildConfig.VERSION_NAME.substringBefore(' ')}")
        val store = store()
        store.check()
        val deadline = System.currentTimeMillis() + 5_000
        while (prefs.contains("download") && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertNull(store.state.value)
        assertFalse(prefs.contains("download"))
        assertNull(downloads.find(id))
    }
}
