package io.github.minglaiyo.zlibx.feature.search.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 历史与屏蔽关键词的 DataStore 持久化测试。写模式照搬
 * SettingsRepositoryTest 的临时文件 DataStore。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchPreferencesTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun TestScope.createDataStore(): DataStore<Preferences> {
        val file = File(temporaryFolder.root, "settings-${System.nanoTime()}.preferences_pb")
        return PreferenceDataStoreFactory.create(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job()),
            produceFile = { file },
        )
    }

    private fun TestScope.createPreferences(): DataStoreSearchPreferences =
        DataStoreSearchPreferences(createDataStore())

    @Test
    fun `remembered searches persist newest first with dedup`() = runTest {
        val prefs = createPreferences()

        prefs.rememberSearch("三体")
        prefs.rememberSearch("哈利")
        prefs.rememberSearch("三体")

        assertEquals(listOf("三体", "哈利"), prefs.recentSearches.first())
    }

    @Test
    fun `history is capped at 12`() = runTest {
        val prefs = createPreferences()

        for (i in 1..13) prefs.rememberSearch("q$i")

        val history = prefs.recentSearches.first()
        assertEquals(12, history.size)
        assertEquals("q13", history.first())
        assertEquals("q2", history.last())
    }

    @Test
    fun `remove and clear work`() = runTest {
        val prefs = createPreferences()

        prefs.rememberSearch("a")
        prefs.rememberSearch("b")
        prefs.removeSearch("a")
        assertEquals(listOf("b"), prefs.recentSearches.first())

        prefs.clearSearches()
        assertEquals(emptyList<String>(), prefs.recentSearches.first())
    }

    @Test
    fun `blocked keywords add trims and ignores duplicates and empties`() = runTest {
        val prefs = createPreferences()

        prefs.addBlockedKeyword("  spam ")
        prefs.addBlockedKeyword("spam")
        prefs.addBlockedKeyword("   ")
        prefs.addBlockedKeyword("ad")

        assertEquals(listOf("spam", "ad"), prefs.blockedKeywords.first())
    }

    @Test
    fun `blocked keywords remove is exact`() = runTest {
        val prefs = createPreferences()

        prefs.addBlockedKeyword("spam")
        prefs.addBlockedKeyword("ad")
        prefs.removeBlockedKeyword("Spam")

        assertEquals(listOf("spam", "ad"), prefs.blockedKeywords.first())

        prefs.removeBlockedKeyword("spam")
        assertEquals(listOf("ad"), prefs.blockedKeywords.first())
    }

    @Test
    fun `corrupted stored json reads as empty`() = runTest {
        val dataStore = createDataStore()
        val prefs = DataStoreSearchPreferences(dataStore)
        dataStore.edit { it[stringPreferencesKey("recent_searches")] = "{bad json" }
        dataStore.edit { it[stringPreferencesKey("blocked_keywords")] = "[1,2" }

        assertEquals(emptyList<String>(), prefs.recentSearches.first())
        assertEquals(emptyList<String>(), prefs.blockedKeywords.first())
    }
}
