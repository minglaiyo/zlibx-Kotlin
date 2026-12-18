package io.github.minglaiyo.zlibx.core.datastore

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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRepositoryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `defaults match the product baseline`() = runTest {
        val repository = DataStoreSettingsRepository(createDataStore())

        assertEquals(
            AppSettings(
                themeMode = ThemeMode.SYSTEM,
                dynamicColor = true,
                wifiOnlyDownloads = true,
            ),
            repository.settings.first(),
        )
    }

    @Test
    fun `writes are visible to readers`() = runTest {
        val repository = DataStoreSettingsRepository(createDataStore())

        repository.setThemeMode(ThemeMode.DARK)
        repository.setDynamicColor(false)
        repository.setWifiOnlyDownloads(false)

        val settings = repository.settings.first()
        assertEquals(ThemeMode.DARK, settings.themeMode)
        assertFalse(settings.dynamicColor)
        assertFalse(settings.wifiOnlyDownloads)
    }

    @Test
    fun `transition style defaults to slide and persists selected style`() = runTest {
        val repository = DataStoreSettingsRepository(createDataStore())
        assertEquals(PageTransitionStyle.SLIDE, repository.settings.first().transitionStyle)

        repository.setTransitionStyle(PageTransitionStyle.INSTANT)

        assertEquals(PageTransitionStyle.INSTANT, repository.settings.first().transitionStyle)
        assertEquals(PageTransitionStyle.ZOOM, PageTransitionStyle.fromKey("zoom"))
        assertEquals(PageTransitionStyle.SLIDE, PageTransitionStyle.fromKey("unknown"))
    }

    @Test
    fun `switching back to system is persisted as a key not an ordinal`() = runTest {
        val repository = DataStoreSettingsRepository(createDataStore())

        repository.setThemeMode(ThemeMode.LIGHT)
        repository.setThemeMode(ThemeMode.SYSTEM)

        assertEquals(ThemeMode.SYSTEM, repository.settings.first().themeMode)
        assertTrue(ThemeMode.fromKey("light") == ThemeMode.LIGHT)
    }

    private fun TestScope.createDataStore(): DataStore<Preferences> {
        val file = File(temporaryFolder.root, "settings-${System.nanoTime()}.preferences_pb")
        return PreferenceDataStoreFactory.create(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job()),
            produceFile = { file },
        )
    }
}
