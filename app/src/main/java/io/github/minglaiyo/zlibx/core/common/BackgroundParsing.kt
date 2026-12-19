package io.github.minglaiyo.zlibx.core.common

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 数据层的 CPU 工作（JSON / HTML 解析、验证墙求解）统一经这里切到后台线程。
 *
 * ViewModel 在 viewModelScope（主线程）里调仓库；
 * [io.github.minglaiyo.zlibx.core.network.NetworkClient] 只在发请求、读响应体
 * 时切到 IO，返回后会回到调用方线程——解析若直接跟着做，就落在主线程上。
 * 实测（本机 JVM 热态，手机上更慢）：一页 50 本的搜索响应 4.6ms、280KB 的
 * HTML 用 Jsoup 解析 12ms，都超过一帧的预算。
 *
 * 整个函数体都要放后台时（函数体里有 return，经这里做不到），直接写
 * `withContext(Dispatchers.Default) { … }`。
 *
 * 放到后台后，仓库里原本「只会在主线程被访问」的可变状态会被多线程碰到，
 * 这类状态要用线程安全的容器（例：RandomFeedRepository 的页数缓存）。
 */
object BackgroundParsing {

    /** 在 [Dispatchers.Default] 上执行 [block]；异常原样抛出，取消照常向上传。 */
    suspend fun <T> run(block: () -> T): T = withContext(Dispatchers.Default) { block() }

    /**
     * 同 [run]，但把异常包进 [Result]，对应解析处的 `runCatching { parse(…) }`。
     * 与裸 `runCatching` 的区别：协程取消不会被吞成失败结果——解析现在会
     * 挂起，取消可能恰好发生在这里。
     */
    suspend fun <T> runCatching(block: () -> T): Result<T> = try {
        Result.success(run(block))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
