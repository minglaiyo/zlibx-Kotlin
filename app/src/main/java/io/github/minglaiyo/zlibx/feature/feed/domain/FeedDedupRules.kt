package io.github.minglaiyo.zlibx.feature.feed.domain

import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import java.text.Normalizer
import java.util.Locale

/**
 * 信息流去重规则（热门 / 最新上架 / 随机推送 / 首页推荐共用）。
 *
 * 站点把同一本书的每个格式、版本存成独立条目（id 不同），列表里成组
 * 出现——2026-12-18 实测「最新上架」一页 50 本有 3 组同书（同一书名 +
 * 作者，mobi/pdf 两条 id 相邻），「热门」快照 100 本有 2 组。只按 id
 * 去重挡不住这些，所以判定「同一本书」用 [workKey]：书名与作者归一化
 * 后都相同。
 *
 * - 归一化：NFKC、忽略大小写、丢掉标点与空白。「Thinking, Fast and
 *   Slow」与「thinking fast and slow」、「卷 Ⅱ」与「卷 II」是同一本；
 *   「War & Peace」与「War and Peace」不是（& 不会当成 and）。
 * - 书名或作者不同就都保留：宁可在流里多留一条，不把不同的书合成一本
 *   （副标题不同、译者不同导致的漏网是有意的）。
 * - 保留先出现的那条（热门靠前 = 更热门，最新靠前 = 更新）；id 相同
 *   的重复条目同样只留第一条。
 */
object FeedDedupRules {

    fun workKey(book: SearchBook): String =
        normalize(book.title) + "\u0000" + normalize(book.author)

    /** 一批内去重（首屏 / 刷新 / 单批抽样）：保持原顺序，只留首次出现。 */
    fun dedupe(books: List<SearchBook>): List<SearchBook> = unseen(emptyList(), books)

    /**
     * 上滑加载用：从 [incoming] 里挑出 [shown]（已展示的书）里没有的，
     * 保持顺序；[incoming] 内部的重复也一并去掉。
     */
    fun unseen(shown: List<SearchBook>, incoming: List<SearchBook>): List<SearchBook> {
        val seen = HashSet<String>()
        for (book in shown) remember(seen, book)
        val fresh = ArrayList<SearchBook>()
        for (book in incoming) {
            if (remember(seen, book)) fresh += book
        }
        return fresh
    }

    /**
     * 登记 [book]，它之前没出现过才返回 true。两个键都先登记再判断：
     * id 是新的但这本书已展示过（另一个格式的条目）时，这个 id 也要
     * 记下——否则同一条目换个位置就能再进来。
     */
    private fun remember(seen: MutableSet<String>, book: SearchBook): Boolean {
        val newId = seen.add(book.id)
        val newWork = seen.add(workKey(book))
        return newId && newWork
    }

    private fun normalize(text: String?): String =
        Normalizer.normalize(text.orEmpty(), Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .filter { it.isLetterOrDigit() }
}
