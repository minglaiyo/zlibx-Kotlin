package io.github.minglaiyo.zlibx.feature.backup.data

import io.github.minglaiyo.zlibx.core.auth.SessionSnapshot

/**
 * 账号列表在「导出」方向的纯规则：过滤无效账号、按 userId 去重、
 * 把当前登录账号放到首位。
 *
 * 拆成纯函数是为了能在 JVM 单测里覆盖多账号分支——这部分逻辑
 * 在两个分支（单/多账号）共用，出错代价是恢复后账号顺序或当前
 * 账号错位，值得单独测。
 */
object AccountBackupRules {

    fun mergeForExport(
        saved: List<SessionSnapshot>,
        current: SessionSnapshot?,
    ): List<SessionSnapshot> {
        val seen = mutableSetOf<String>()
        val result = mutableListOf<SessionSnapshot>()

        current?.takeIf { it.isValid }?.let {
            seen += it.userId
            result += it
        }
        for (account in saved) {
            if (!account.isValid || !seen.add(account.userId)) continue
            result += account
        }
        return result
    }
}
