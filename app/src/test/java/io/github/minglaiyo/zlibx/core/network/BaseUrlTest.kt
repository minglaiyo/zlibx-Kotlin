package io.github.minglaiyo.zlibx.core.network

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class BaseUrlTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    // ---- normalize ----

    @Test
    fun `default is the Flutter baseline mirror`() {
        assertEquals("https://bookroom.lifestyle", BaseUrls.DEFAULT)
    }

    @Test
    fun `normalize accepts a plain https url`() {
        assertEquals("https://z-library.sk", BaseUrls.normalize("https://z-library.sk"))
    }

    @Test
    fun `normalize strips trailing slash path and query`() {
        assertEquals(
            "https://z-library.sk",
            BaseUrls.normalize("https://z-library.sk/eapi/?q=1"),
        )
    }

    @Test
    fun `normalize lowercases scheme and host`() {
        assertEquals("https://z-library.sk", BaseUrls.normalize("HTTPS://Z-LIBRARY.SK/"))
    }

    @Test
    fun `normalize keeps a non-default port`() {
        assertEquals("https://example.com:8443", BaseUrls.normalize("https://example.com:8443"))
    }

    @Test
    fun `normalize drops the default https port`() {
        assertEquals("https://example.com", BaseUrls.normalize("https://example.com:443"))
    }

    @Test
    fun `normalize rejects http`() {
        assertNull(BaseUrls.normalize("http://z-library.sk"))
    }

    @Test
    fun `normalize rejects a bare host without scheme`() {
        assertNull(BaseUrls.normalize("z-library.sk"))
    }

    @Test
    fun `normalize rejects userinfo`() {
        assertNull(BaseUrls.normalize("https://user:pass@z-library.sk"))
    }

    @Test
    fun `normalize rejects empty and garbage input`() {
        assertNull(BaseUrls.normalize(""))
        assertNull(BaseUrls.normalize("   "))
        assertNull(BaseUrls.normalize("not a url"))
        assertNull(BaseUrls.normalize("https://"))
    }

    // ---- DataStore repository ----

    @Test
    fun `repository defaults to the baseline mirror`() = runTest {
        val repository = DataStoreBaseUrlRepository(createDataStore())

        assertEquals(BaseUrls.DEFAULT, repository.baseUrl.first())
    }

    @Test
    fun `setBaseUrl persists the normalized value`() = runTest {
        val repository = DataStoreBaseUrlRepository(createDataStore())

        repository.setBaseUrl("https://Z-LIBRARY.SK/")

        assertEquals("https://z-library.sk", repository.baseUrl.first())
    }

    @Test
    fun `setBaseUrl rejects http and garbage`() = runTest {
        val repository = DataStoreBaseUrlRepository(createDataStore())

        var rejections = 0
        try {
            repository.setBaseUrl("http://z-library.sk")
        } catch (e: IllegalArgumentException) {
            rejections++
        }
        try {
            repository.setBaseUrl("not a url")
        } catch (e: IllegalArgumentException) {
            rejections++
        }
        assertEquals(2, rejections)
        // 非法写入后仍是默认值。
        assertEquals(BaseUrls.DEFAULT, repository.baseUrl.first())
    }

    @Test
    fun `baseUrl survives a new repository instance on the same store`() = runTest {
        val dataStore = createDataStore()

        DataStoreBaseUrlRepository(dataStore).setBaseUrl("https://z-lib.fm")

        assertEquals("https://z-lib.fm", DataStoreBaseUrlRepository(dataStore).baseUrl.first())
    }

    // ---- normalizeInput / hostOf ----

    @Test
    fun `normalizeInput accepts a bare domain and keeps a custom port`() {
        assertEquals("https://my-mirror.example", BaseUrls.normalizeInput("  my-mirror.example  "))
        assertEquals("https://example.com:8443", BaseUrls.normalizeInput("example.com:8443"))
        assertEquals("https://my-mirror.example", BaseUrls.normalizeInput("https://My-Mirror.example/path?q=1"))
    }

    @Test
    fun `normalizeInput rejects non https userinfo and garbage`() {
        assertNull(BaseUrls.normalizeInput("http://my-mirror.example"))
        assertNull(BaseUrls.normalizeInput("https://user:pass@my-mirror.example"))
        assertNull(BaseUrls.normalizeInput("not a url"))
        assertNull(BaseUrls.normalizeInput("https://"))
        assertNull(BaseUrls.normalizeInput("   "))
    }

    @Test
    fun `hostOf extracts the host without scheme path or port`() {
        assertEquals("z-library.sk", BaseUrls.hostOf("https://z-library.sk/eapi/x"))
        assertEquals("example.com", BaseUrls.hostOf("https://example.com:8443"))
        assertEquals("raw", BaseUrls.hostOf("raw"))
    }

    // ---- custom lines ----

    @Test
    fun `custom lines default to empty`() = runTest {
        val repository = DataStoreBaseUrlRepository(createDataStore())

        assertEquals(emptyList<String>(), repository.customLines.first())
    }

    @Test
    fun `custom lines persist across instances with dedupe and removal`() = runTest {
        val dataStore = createDataStore()
        val repository = DataStoreBaseUrlRepository(dataStore)

        repository.addCustomLine("My-Mirror.example")
        repository.addCustomLine("https://my-mirror.example/")
        repository.addCustomLine("https://second.example:8443/path")

        assertEquals(
            listOf("https://my-mirror.example", "https://second.example:8443"),
            DataStoreBaseUrlRepository(dataStore).customLines.first(),
        )

        repository.removeCustomLine("https://my-mirror.example/")
        assertEquals(
            listOf("https://second.example:8443"),
            repository.customLines.first(),
        )
    }

    @Test
    fun `addCustomLine rejects non https input and keeps the list unchanged`() = runTest {
        val repository = DataStoreBaseUrlRepository(createDataStore())

        var rejections = 0
        try {
            repository.addCustomLine("http://insecure.example")
        } catch (_: IllegalArgumentException) {
            rejections++
        }
        try {
            repository.addCustomLine("not a url")
        } catch (_: IllegalArgumentException) {
            rejections++
        }
        assertEquals(2, rejections)
        assertEquals(emptyList<String>(), repository.customLines.first())
    }

    private fun TestScope.createDataStore(): DataStore<Preferences> {
        val file = File(temporaryFolder.root, "base-url-${System.nanoTime()}.preferences_pb")
        return PreferenceDataStoreFactory.create(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job()),
            produceFile = { file },
        )
    }
}
