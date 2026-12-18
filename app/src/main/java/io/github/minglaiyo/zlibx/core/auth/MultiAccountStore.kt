package io.github.minglaiyo.zlibx.core.auth

import kotlinx.coroutines.flow.Flow

/**
 * 多账号存储的可选扩展能力。
 *
 * main 分支的 [SessionStore] 只保存**当前**会话；`feat/multi-account`
 * 分支额外保存账号列表（用于一键切换）。备份层通过这个接口探测能力：
 * 实现了就导出/恢复全部账号，没实现就退化为单账号——两个分支共用
 * 同一份备份代码，不需要各维护一套。
 */
interface MultiAccountStore {

    /** 本机保存的全部账号（含当前，顺序即账号页的展示顺序）。 */
    val savedAccounts: Flow<List<SessionSnapshot>>

    /** 整表覆盖保存账号列表。 */
    suspend fun saveSavedAccounts(accounts: List<SessionSnapshot>)
}
