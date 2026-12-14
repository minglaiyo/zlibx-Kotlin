package io.github.minglaiyo.zlibx.feature.history.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 浏览历史存储行为测试：置顶去重、上限 200 淘汰最旧、清空
 * （对照 Flutter 版 view_history_storage.dart）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ViewHistoryStoreTest {

    @get:Rule
    val tmpFolder: TemporaryFolder = TemporaryFolder.builder().assureDeletion().build()

    private val scope = TestScope()

    private val dataStore = PreferenceDataStoreFactory.create(
        produceFile = { tmpFolder.newFile("test.preferences_pb") },
        scope = scope,
    )

    private val store = ViewHistoryStore(dataStore)

    private fun book(id: String, title: String) = BookDetail(
        id = id,
        title = title,
        hash = "hash$id",
        author = "作者$id",
        extension = "epub",
        year = 2020,
    )

    @After
    fun tearDown() {
        scope.coroutineContext.cancelChildren()
    }

    @Test
    fun `add puts the book on top with viewedAt`() = scope.runTest {
        store.add(book("1", "A"))
        store.add(book("2", "B"))

        val list = store.entries.first()
        assertEquals(2, list.size)
        assertEquals("2", list[0].id)
        assertEquals("B", list[0].title)
        assertEquals("hash2", list[0].hash)
        assertTrue(list[0].viewedAt > 0)
    }

    @Test
    fun `reopening the same book dedups and moves it to top`() = scope.runTest {
        store.add(book("1", "A"))
        store.add(book("2", "B"))
        store.add(book("1", "A"))

        val list = store.entries.first()
        assertEquals(listOf("1", "2"), list.map { it.id })
    }

    @Test
    fun `oldest entries are evicted beyond 200`() = scope.runTest {
        for (i in 1..202) {
            store.add(book(i.toString(), "Book $i"))
        }
        val list = store.entries.first()
        assertEquals(ViewHistoryStore.MAX_ENTRIES, list.size)
        // 最新的在最前，最旧的 1/2 被淘汰。
        assertEquals("202", list.first().id)
        assertEquals("3", list.last().id)
    }

    @Test
    fun `clear removes everything`() = scope.runTest {
        store.add(book("1", "A"))
        store.clear()
        val list = store.entries.first()
        assertTrue(list.isEmpty())
    }
}
