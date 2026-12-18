package io.github.minglaiyo.zlibx.feature.lines

import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import io.github.minglaiyo.zlibx.core.network.BaseUrls
import io.github.minglaiyo.zlibx.core.network.LineSpeedTest
import io.github.minglaiyo.zlibx.core.network.LineTestResult
import io.github.minglaiyo.zlibx.feature.search.data.MirrorProvider
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 线路页逻辑：自动测速并按速度排序、点按切换固定、恢复自动切最快、
 * 自定义线路增删校验，以及删除当前线路后的回退。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LinesViewModelTest {

    private class FakeBaseUrlRepository(initial: String) : BaseUrlRepository {
        val base = MutableStateFlow(initial)
        val pinnedState = MutableStateFlow(false)
        val custom = MutableStateFlow<List<String>>(emptyList())
        override val baseUrl: Flow<String> = base
        override val pinned: Flow<Boolean> = pinnedState
        override val customLines: Flow<List<String>> = custom
        override suspend fun setBaseUrl(url: String) {
            base.value = url
        }

        override suspend fun pinBaseUrl(url: String) {
            base.value = url
            pinnedState.value = true
        }

        override suspend fun unpin() {
            pinnedState.value = false
        }

        override suspend fun addCustomLine(url: String) {
            if (url !in custom.value) custom.value = custom.value + url
        }

        override suspend fun removeCustomLine(url: String) {
            custom.value = custom.value - url
        }
    }

    private class FakeLineSpeedTest : LineSpeedTest {
        val tested = mutableListOf<List<String>>()
        var resultFor: (String) -> LineTestResult = { url ->
            LineTestResult(url, elapsedMillis = 100, httpCode = 200)
        }

        override fun test(urls: List<String>): Flow<LineTestResult> = flow {
            tested += urls
            urls.forEach { emit(resultFor(it)) }
        }
    }

    private object EmptyMirrorProvider : MirrorProvider {
        override suspend fun mirrors(source: SearchSource): List<String> = emptyList()
    }

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        repo: FakeBaseUrlRepository,
        tester: FakeLineSpeedTest,
    ): LinesViewModel = LinesViewModel(repo, EmptyMirrorProvider, tester)

    @Test
    fun `initial test auto sorts available lines by speed and sinks failures`() = runTest(dispatcher) {
        val repo = FakeBaseUrlRepository("https://bookroom.lifestyle")
        val tester = FakeLineSpeedTest().apply {
            resultFor = { url ->
                when (url) {
                    "https://z-library.sk" -> LineTestResult(url, 42, 200)
                    "https://1lib.sk" -> LineTestResult(url, 900, 503)
                    "https://article.sk" -> LineTestResult(url, 500, null)
                    else -> LineTestResult(url, 120, 200)
                }
            }
        }
        val viewModel = createViewModel(repo, tester)

        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.testing)
        assertEquals(BaseUrls.ZLIBRARY_MIRRORS.size, state.totalCount)
        assertTrue(tester.tested.single().contains("https://bookroom.lifestyle"))

        // 最快可用线路自动排在最前。
        assertEquals("https://z-library.sk", state.items.first().url)
        assertEquals(42L, state.items.first().elapsedMillis)
        // 可用线路整体按耗时升序。
        val available = state.items.filter { it.status == LineStatus.AVAILABLE }
        assertEquals(
            available.map { it.elapsedMillis ?: 0L },
            available.map { it.elapsedMillis ?: 0L }.sorted(),
        )
        // 失败与无响应的线路沉底。
        assertTrue(state.items.takeLast(2).all { it.status == LineStatus.FAILED })
        // 当前线路在列表里有「当前」标记。
        assertEquals("https://bookroom.lifestyle", state.items.first { it.isCurrent }.url)
    }

    @Test
    fun `switchTo pins the selected line as current`() = runTest(dispatcher) {
        val repo = FakeBaseUrlRepository("https://bookroom.lifestyle")
        val viewModel = createViewModel(repo, FakeLineSpeedTest())
        advanceUntilIdle()

        viewModel.switchTo("https://z-lib.sk")
        advanceUntilIdle()

        assertEquals("https://z-lib.sk", repo.base.value)
        assertTrue(repo.pinnedState.value)
        val state = viewModel.state.value
        assertTrue(state.pinned)
        assertEquals("https://z-lib.sk", state.currentUrl)
        assertEquals("https://z-lib.sk", state.items.first { it.isCurrent }.url)
    }

    @Test
    fun `useAuto unpins and switches to the fastest available line`() = runTest(dispatcher) {
        val repo = FakeBaseUrlRepository("https://bookroom.lifestyle")
        val tester = FakeLineSpeedTest().apply {
            resultFor = { url ->
                if (url == "https://z-library.sk") {
                    LineTestResult(url, 30, 200)
                } else {
                    LineTestResult(url, 150, 200)
                }
            }
        }
        val viewModel = createViewModel(repo, tester)
        advanceUntilIdle()
        viewModel.switchTo("https://1lib.sk")
        advanceUntilIdle()
        assertTrue(repo.pinnedState.value)

        viewModel.useAuto()
        advanceUntilIdle()

        assertFalse(repo.pinnedState.value)
        assertEquals("https://z-library.sk", repo.base.value)
        val state = viewModel.state.value
        assertFalse(state.pinned)
        assertTrue(state.items.first().isCurrent)
    }

    @Test
    fun `addCustomLine validates adds and auto sorts the new line`() = runTest(dispatcher) {
        val repo = FakeBaseUrlRepository("https://bookroom.lifestyle")
        val tester = FakeLineSpeedTest().apply {
            resultFor = { url ->
                if (url == "https://my-mirror.example") {
                    LineTestResult(url, 10, 200)
                } else {
                    LineTestResult(url, 100, 200)
                }
            }
        }
        val viewModel = createViewModel(repo, tester)
        advanceUntilIdle()

        viewModel.onCustomInputChange("  my-mirror.example ")
        viewModel.addCustomLine()
        advanceUntilIdle()

        assertEquals(listOf("https://my-mirror.example"), repo.custom.value)
        val state = viewModel.state.value
        assertTrue(state.customLines.contains("https://my-mirror.example"))
        assertEquals("https://my-mirror.example", state.items.first().url)
        assertTrue(state.items.first().custom)
        assertEquals(10L, state.items.first().elapsedMillis)
        assertEquals("", state.customInput)
        assertFalse(state.inputInvalid)
        assertEquals(BaseUrls.ZLIBRARY_MIRRORS.size + 1, state.totalCount)
    }

    @Test
    fun `invalid custom input shows error and keeps the text`() = runTest(dispatcher) {
        val repo = FakeBaseUrlRepository("https://bookroom.lifestyle")
        val viewModel = createViewModel(repo, FakeLineSpeedTest())
        advanceUntilIdle()

        viewModel.onCustomInputChange("http://insecure.example")
        viewModel.addCustomLine()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.inputInvalid)
        assertEquals("http://insecure.example", viewModel.state.value.customInput)
        assertTrue(repo.custom.value.isEmpty())
    }

    @Test
    fun `removing the current custom line falls back to auto and the fastest other line`() =
        runTest(dispatcher) {
            val repo = FakeBaseUrlRepository("https://bookroom.lifestyle")
            val tester = FakeLineSpeedTest().apply {
                resultFor = { url ->
                    when (url) {
                        "https://my-mirror.example" -> LineTestResult(url, 10, 200)
                        "https://z-lib.sk" -> LineTestResult(url, 60, 200)
                        else -> LineTestResult(url, 120, 200)
                    }
                }
            }
            val viewModel = createViewModel(repo, tester)
            advanceUntilIdle()
            viewModel.onCustomInputChange("my-mirror.example")
            viewModel.addCustomLine()
            advanceUntilIdle()
            viewModel.switchTo("https://my-mirror.example")
            advanceUntilIdle()
            assertEquals("https://my-mirror.example", repo.base.value)
            assertTrue(repo.pinnedState.value)

            viewModel.removeCustomLine("https://my-mirror.example")
            advanceUntilIdle()

            assertTrue(repo.custom.value.isEmpty())
            assertEquals("https://z-lib.sk", repo.base.value)
            assertFalse(repo.pinnedState.value)
            val state = viewModel.state.value
            assertTrue(state.items.none { it.url == "https://my-mirror.example" })
            assertEquals("https://z-lib.sk", state.items.first().url)
            assertTrue(state.items.first().isCurrent)
        }

    @Test
    fun `sortLineItems keeps testing rows between available and failed`() {
        val items = listOf(
            LineItem("https://failed", "failed", false, false, LineStatus.FAILED, 12, 503),
            LineItem("https://testing", "testing", false, false, LineStatus.TESTING),
            LineItem("https://slow", "slow", false, false, LineStatus.AVAILABLE, 200, 200),
            LineItem("https://fast", "fast", false, true, LineStatus.AVAILABLE, 50, 200),
        )

        assertEquals(
            listOf("https://fast", "https://slow", "https://testing", "https://failed"),
            sortLineItems(items).map { it.url },
        )
    }
}
